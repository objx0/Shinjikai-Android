package com.shinjikai.dictionary

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.shinjikai.dictionary.data.AppSettings
import com.shinjikai.dictionary.data.BundledDetailReader
import com.shinjikai.dictionary.data.SearchItem
import com.shinjikai.dictionary.ui.DetailUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DictionaryLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun portraitWithLargeText() = checkLongEntry()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-mdpi")
    fun landscapeWithLargeText() = checkLongEntry()

    @Suppress("DEPRECATION")
    private fun checkLongEntry() {
        val assets = RuntimeEnvironment.getApplication().assets
        val page = BundledDetailReader { assets.open(it) }.details(19240) // かける
        val word = page.word
        val state = DetailUiState(
            details = page,
            selectedItem = SearchItem(word.id, word.kana, word.writings)
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(1f, 2f)
            ) {
                ShinjikaiTheme(AppSettings()) {
                    Surface(Modifier.fillMaxSize()) {
                        DetailScreenBody(
                            Modifier.fillMaxSize().padding(horizontal = 16.dp), true, state, { _, _, _ -> },
                            LocalContext.current, LocalClipboardManager.current, LocalFocusManager.current,
                            {}, {}, { _, _ -> }, {}, {}, DetailActions(false, {}, false, false, {}, {})
                        )
                    }
                }
            }
        }
        val last = word.meanings.lastIndex
        check(last >= 75)
        val list = compose.onNodeWithTag("word_details")
        compose.onNodeWithTag("word_meaning_$last").assertDoesNotExist()
        // The back button and title, headword card and meanings label precede the first definition.
        list.performScrollToIndex(3)
        compose.onNodeWithTag("word_meaning_0").assertIsDisplayed()
        list.performScrollToIndex(3 + last)
        compose.onNodeWithTag("word_meaning_$last").assertIsDisplayed()
        compose.onNodeWithTag("word_meaning_0").assertDoesNotExist()
    }

    @Test fun backReturnsFromOuterTabToSearch() {
        compose.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(1f, 2f)
            ) {
                ShinjikaiTheme(AppSettings()) {
                    PrimaryTabsPager(null, {}, false, {}) { }
                }
            }
        }
        val tabs = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        tabs.assertCountEquals(5)
        tabs[0].performClick()
        tabs[0].assertIsSelected()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        tabs[2].assertIsSelected()
    }
}
