package com.shinjikai.dictionary

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Composable
internal fun LaunchIntro(fast: Boolean, onFinished: () -> Unit) {
    val opacity = remember { Animatable(1f) }
    LaunchedEffect(fast) {
        opacity.animateTo(0f, tween(if (fast) 120 else 300, delayMillis = if (fast) 0 else 280))
        onFinished()
    }
    Surface(
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value },
        color = colorResource(R.color.launch_background)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.app_name_kanji),
                fontSize = 42.sp,
                lineHeight = 54.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}
