package com.shinjikai.dictionary

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LatinDigits.wrap(newBase))
    }

    private var processTextQuery by mutableStateOf<String?>(null)
    private var externalDeepLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIncomingIntent(intent)
        // Intro only on a fresh launch (not rotation / process restore); short version when opened
        // from a link or the text-selection menu, where the user is waiting for a specific result.
        val playIntro = savedInstanceState == null
        val fastIntro = processTextQuery != null || externalDeepLink != null
        setContent {
            // Not saveable: rotating mid-intro must end it, not start it over.
            var introVisible by remember { mutableStateOf(playIntro) }
            Box(Modifier.fillMaxSize()) {
                ShinjikaiApp(
                    introVisible = introVisible,
                    externalSearchTerm = processTextQuery,
                    externalDeepLink = externalDeepLink,
                    onExternalSearchTermConsumed = { processTextQuery = null },
                    onExternalDeepLinkConsumed = { externalDeepLink = null }
                )
                if (introVisible) {
                    LaunchIntro(fast = fastIntro, onFinished = { introVisible = false })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeIncomingIntent(intent)
    }

    private fun consumeIncomingIntent(intent: Intent?) {
        processTextQuery = extractProcessTextQuery(intent)
        externalDeepLink = extractDeepLink(intent)
        setIntent(
            if (processTextQuery != null || externalDeepLink != null) {
                Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
            } else {
                intent ?: Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
            }
        )
    }

    private fun extractProcessTextQuery(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_PROCESS_TEXT) return null
        return intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            ?.toString()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun extractDeepLink(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        return intent.dataString?.takeIf { it.isNotBlank() }
    }
}
