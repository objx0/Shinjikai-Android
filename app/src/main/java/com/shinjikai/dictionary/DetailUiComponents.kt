package com.shinjikai.dictionary

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.stateDescription
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.gson.JsonElement
import com.shinjikai.dictionary.data.Meaning
import com.shinjikai.dictionary.data.KanjiInfo
import com.shinjikai.dictionary.data.RelatedGroup
import com.shinjikai.dictionary.data.RelatedWordItem
import com.shinjikai.dictionary.data.SentenceExample
import com.shinjikai.dictionary.data.WordDetailsResponse
import com.shinjikai.dictionary.data.additionalExamples
import com.shinjikai.dictionary.data.displayCharacter
import com.shinjikai.dictionary.data.directMeaningExamples
import com.shinjikai.dictionary.data.examplesForMeaning
import com.shinjikai.dictionary.data.extractPictureDescription
import com.shinjikai.dictionary.data.extractPictureReference
import com.shinjikai.dictionary.data.stableContentKey
import com.shinjikai.dictionary.ui.DetailUiState
import java.text.DateFormat
import java.util.Date

private data class CategoryChipModel(val id: Int, val label: String)
private data class MeaningEntry(val definition: String, val note: String)
private data class DetailMeaningEntry(
    val definition: String,
    val note: String,
    val definitionReferences: List<GlossaryReference>,
    val noteReferences: List<GlossaryReference>,
    val japanese: String,
    val source: String,
    val references: List<GlossaryReference>,
    val relatedGroups: List<RelatedGroup>,
    val pictures: List<DetailPicture>,
    val examples: List<SentenceExample>
)
private data class DetailPicture(val url: String, val description: String)
internal data class ExampleHeadword(val wordId: Int?, val terms: List<String>)
private val LocalExampleHeadword = staticCompositionLocalOf<ExampleHeadword?> { null }
internal data class GlossaryReference(val id: Int, val label: String, val start: Int = -1, val end: Int = -1)
internal data class DefinitionContent(val text: String, val references: List<GlossaryReference>)
private data class DefinitionTextSegment(val text: String, val referenceId: Int?)

private const val GLOSSARY_REFERENCE_ANNOTATION_TAG = "glossary_reference"
private const val NO_BREAK_JOINER = "\u2060"
private const val EXAMPLES_PAGE_SIZE = 3
private val MEANING_BULLET_PREFIX_REGEX =
    Regex("(?m)^\\s*[\\uD83D\\uDD39\\u25AA\\u2022\\u25CF\\u25E6]\\s*")
private val MEANING_MULTISPACE_REGEX = Regex("""[ \t]{2,}""")
private val SEARCH_PREVIEW_MULTISPACE_REGEX = Regex("""\s{2,}""")
private val MEANING_EMPTY_BRACES_REGEX = Regex("""\{\s*\}""")
private val MEANING_TRAILING_SPACES_REGEX = Regex("""(?m)^\s+$""")
private val MEANING_CONTROL_MARKS_REGEX = Regex("""[\u200E\u200F\u202A-\u202E\u2066-\u2069]""")
private val MEANING_ARABIC_SEMICOLON_REGEX = Regex("""\s*؛\s*""")
private val MEANING_PAREN_BAR_REGEX = Regex("""\(\|\s*(.*?)\s*\|\)""")
private val MEANING_INLINE_TAG_REGEX =
    Regex("""\[\{\s*([^:{}\[\]]+)\s*:\s*([^{}\[\]]+)\s*\}\]|\{\s*([^:{}\[\]]+)\s*:\s*([^{}\[\]]+)\s*\}""")
private val MEANING_BRACED_LABEL_REGEX = Regex("""\{\s*([^:{}][^:{}]*?)\s*\}""")
private val GLOSSARY_REFERENCE_REGEX = Regex("""\{([^:{}]+):(\d+)\}""")
private val GLOSSARY_REFERENCE_SUFFIXED_ID_REGEX = Regex("""\d+\s*:\s*[A-Za-z]+""")
// Raw-data markup cleanup (see BundledDataMarkupTest, which scans the bundled data).
private val MEANING_CATEGORY_LINE_REGEX = Regex("""(?m)^(\s*تصنيف\s*:)[ \t]*(.*\\.*)$""")
private val MEANING_BACKSLASH_REGEX = Regex("""\s*\\+\s*""")
private val MEANING_ANGLE_GROUP_REGEX = Regex("""<([^<>]*)>""")
private val MEANING_STRAY_ANGLE_REGEX = Regex("""[<>]""")
private val MEANING_DOUBLE_COLON_REGEX = Regex(""":\s*:""")
// Truncated references: "label:123}" at the start, or "{label:123" with no closing brace.
private val MEANING_LEADING_REFERENCE_FRAGMENT_REGEX = Regex("""^([^{}]*?):\d+\}""")
private val MEANING_UNCLOSED_REFERENCE_REGEX = Regex("""\{([^{}:]+):\d+(?![^{]*\})""")
private val MEANING_STRAY_OPEN_BRACE_REGEX = Regex("""\{(?![^{}:]+:\d+\})""")
private val MEANING_STRAY_CLOSE_BRACE_REGEX = Regex("""(?<!\d)\}""")
private val SENTENCE_REFERENCE_REGEX = Regex("""\{\s*([^{}:]+?)\s*:\s*\d+[^{}]*\}""")
private val SENTENCE_NOTE_REGEX = Regex("""\{\s*([^{}]+?)\s*\}""")
private val SENTENCE_TRAILING_SEMICOLON_REGEX = Regex("""\s*؛\s*$""")
private val GLOSSARY_REFERENCE_MEANING_ID_REGEX = Regex("""\d+\s*#\s*\d+(\s*:\s*[A-Za-z]+)?""")
private val WINDOWS_ABSOLUTE_IMAGE_PATH_REGEX = Regex("""^[A-Za-z]:/.*""")
private val LOCAL_ABSOLUTE_IMAGE_PATH_REGEX = Regex("""^/(data|storage|sdcard|mnt)/.*""")

@Composable
fun DetailScreenBody(
    modifier: Modifier = Modifier,
    useOfflineMode: Boolean,
    detailState: DetailUiState,
    onSpeakJapaneseText: (text: String, utteranceId: String, unavailableMessage: String) -> Unit,
    context: Context,
    clipboardManager: ClipboardManager,
    focusManager: androidx.compose.ui.focus.FocusManager,
    onRetry: () -> Unit,
    onLoadExtras: () -> Unit,
    onOpenCategorySearch: (Int, String) -> Unit,
    onOpenGlossaryReference: (Int) -> Unit,
    onOpenRelatedWord: (RelatedWordItem) -> Unit,
    actions: DetailActions
) {
    val item = detailState.selectedItem
    var zoomedPictureUrl by remember { mutableStateOf<String?>(null) }
    val noReadingMessage = stringResource(R.string.detail_no_reading)
    val pronounceLabel = stringResource(R.string.detail_pronounce)
    val japaneseAudioUnavailableMessage = stringResource(R.string.detail_japanese_audio_unavailable)
    val wordCopiedMessage = stringResource(R.string.detail_word_copied)
    if (detailState.loading) {
        LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { DetailBackPill(onClick = actions.onGoBack) }
            item {
                DetailLoadingSkeleton(
                    message = detailState.offlineImportPhase
                        ?.takeIf { detailState.isImportingOfflineData && it.isNotBlank() }
                        ?: stringResource(R.string.settings_loading_inline)
                )
            }
        }
        return
    }

    if (item == null) {
        LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { DetailBackPill(onClick = actions.onGoBack) }
            detailState.error?.let { error ->
                item {
                    DetailStateCard(
                        title = stringResource(R.string.error_details_load),
                        message = error,
                        actionLabel = stringResource(R.string.detail_retry),
                        onAction = onRetry
                    )
                }
            }
            if (detailState.error == null) item { Text(stringResource(R.string.detail_not_selected)) }
        }
        return
    }

    val error = detailState.error

        val details = detailState.details
        val primaryWriting = remember(details) {
            details?.word?.writings?.firstOrNull { it.text.isNotBlank() }
        }
        val detailKana = details?.word?.kana.orEmpty()
        val kanji = primaryWriting?.text
            .orEmpty()
            .ifBlank {
                detailKana.ifBlank {
                    item.primaryWriting.ifBlank { item.kana.ifBlank { "-" } }
                }
            }
        val kana = detailKana.ifBlank { item.kana.ifBlank { "-" } }
        val alternateWritings = remember(details, kanji) {
            details?.word?.writings.orEmpty()
                .map { it.text.trim() }
                .filter { it.isNotBlank() && it != kanji }
                .distinct()
        }
        val exampleHeadword = remember(details, kanji, kana, alternateWritings) {
            val hasKanjiWriting = kanji != kana && kanji != "-"
            ExampleHeadword(
                wordId = details?.word?.id?.takeIf { it > 0 },
                terms = (listOf(kanji) + alternateWritings + if (hasKanjiWriting) emptyList() else listOf(kana))
                    .map { it.trim() }
                    .filter { it.isNotBlank() && it != "-" }
                    .distinct()
                    .sortedByDescending { it.length }
            )
        }
        val notePrefix = stringResource(R.string.detail_note_prefix).trimEnd() + " "
        val meanings = remember(details) {
            details?.word?.meanings.orEmpty().filter { meaning ->
                meaning.arabic.isNotBlank() || meaning.note.isNotBlank() || !meaning.japanese.isNullOrBlank() ||
                    meaning.pictures.isNotEmpty() || !meaning.sentenceIds.isNullOrEmpty() || meaning.related.isNotEmpty()
            }
        }
        val definitionContent = if (meanings.isNotEmpty()) null else remember(
            details?.word?.meanings, notePrefix, useOfflineMode, item.meaningSummary
        ) {
            formatDefinition(
                meanings = details?.word?.meanings,
                notePrefix = notePrefix,
                enableGlossaryLinks = true
            ).takeIf { it.text.isNotBlank() }
                ?: run {
                    if (useOfflineMode) {
                        DefinitionContent(
                            text = item.meaningSummary.ifBlank { "-" },
                            references = emptyList()
                        )
                    } else {
                        val fallbackReferences = mutableListOf<GlossaryReference>()
                        val fallbackText = stripGlossaryReferences(
                            raw = normalizeMeaningText(item.meaningSummary),
                            enableGlossaryLinks = true,
                            references = fallbackReferences
                        ).replace("\n", " ").replace(SEARCH_PREVIEW_MULTISPACE_REGEX, " ").trim()

                        DefinitionContent(
                            text = fallbackText.ifBlank { "-" },
                            references = fallbackReferences
                        )
                    }
                }
        }
        val jlptLevel = details?.word?.jlpt?.takeIf { it in 1..5 } ?: item.jlpt.takeIf { it in 1..5 }
        val commonnessLevel = details?.word?.difficulty?.takeIf { it in 1..5 }
            ?: item.difficulty.takeIf { it in 1..5 }
        val categoryChips = details?.word?.categoryIds.orEmpty()
            .map { id ->
                CategoryChipModel(
                    id = id,
                    label = detailState.categoryNameById[id]
                        ?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.detail_category_fallback, id)
                )
            }
            .distinctBy { it.id }
        val wordPictures = remember(details?.word?.pictures) {
            extractDetailPictures(details?.word?.pictures.orEmpty())
        }
        val relatedItems = remember(details?.similarWords) {
            details?.similarWords.orEmpty().map {
                RelatedWordItem(wordId = it.id, text = it.primaryWriting, kana = it.kana)
            }
                .filter { it.text.isNotBlank() || it.kana.isNotBlank() }
                .distinctBy { "${it.wordId}|${it.meaningNo}|${it.text.trim()}|${it.kana.trim()}" }
        }
        val homophones = remember(details?.homophones) {
            details?.homophones.orEmpty()
                .map { RelatedWordItem(wordId = it.id, text = it.primaryWriting, kana = it.kana) }
                .filter { it.text.isNotBlank() || it.kana.isNotBlank() }
                .distinctBy { it.wordId }
        }
        val kanjiInfo = remember(details?.kanjis) {
            details?.kanjis.orEmpty()
                .filter { it.displayCharacter().isNotBlank() }
        }
        val examples = remember(details) { details?.additionalExamples().orEmpty() }

    LazyColumn(
        modifier = modifier.testTag("word_details"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        error?.let { message ->
            item {
                DetailStateCard(
                    title = stringResource(R.string.error_details_load),
                    message = message,
                    actionLabel = stringResource(R.string.detail_retry),
                    onAction = onRetry
                )
            }
        }

        item(key = "detail-header") {
            val headerMark = remember(kanji, kana) { detailHeaderMark(kanji, kana) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailBackPill(onClick = actions.onGoBack)
                ShinjikaiTabHeader(
                    title = stringResource(R.string.detail_title),
                    subtitle = if (kanji != kana && kana != "-") "$kanji · $kana" else kanji,
                    kanji = headerMark ?: stringResource(R.string.browse_kanji)
                )
            }
        }

        item {
            DetailWordHeaderCard(
            kanji = kanji,
            kana = kana,
            writingParts = primaryWriting?.parts,
            alternateWritings = alternateWritings,
            commonnessLevel = commonnessLevel,
            jlptLevel = jlptLevel,
            categoryChips = categoryChips,
            onCategoryClick = { chip ->
                focusManager.clearFocus()
                onOpenCategorySearch(chip.id, chip.label)
            },
            pronounceLabel = pronounceLabel,
            actions = actions,
            onSpeakKana = {
                val speakText = kana.trim().takeIf { it.isNotEmpty() && it != "-" }
                when {
                    speakText == null -> Toast.makeText(context, noReadingMessage, Toast.LENGTH_SHORT).show()
                    else -> onSpeakJapaneseText(
                        speakText,
                        "word-kana-${item.id}",
                        japaneseAudioUnavailableMessage
                    )
                }
            },
            onKanjiClick = {
                kanji.trim().takeIf { it.isNotEmpty() && it != "-" }?.let {
                    clipboardManager.setText(AnnotatedString(it))
                    Toast.makeText(context, wordCopiedMessage, Toast.LENGTH_SHORT).show()
                }
            }
            )
        }

        if (details != null && meanings.isNotEmpty()) {
            item(key = "meanings-title") { MeaningHeader(meanings.size) }
            itemsIndexed(
                items = meanings,
                key = { index, _ -> "meaning-${details.word.id}-$index" },
                contentType = { _, _ -> "meaning" }
            ) { index, meaning ->
                if (detailState.needsExtras && error == null && !meaning.sentenceIds.isNullOrEmpty()) {
                    LaunchedEffect(details.word.id) { onLoadExtras() }
                }
                val entry = remember(meaning, details.sentenceMap) { formatDetailMeaningEntry(meaning, details) }
                CompositionLocalProvider(LocalExampleHeadword provides exampleHeadword) {
                    MeaningEntryCard(
                        modifier = Modifier.testTag("word_meaning_$index"),
                        entryNumber = (index + 1).takeIf { meanings.size > 1 },
                        entry = entry,
                        notePrefix = notePrefix,
                        onImageClick = { zoomedPictureUrl = it },
                        onGlossaryReferenceClick = {
                            focusManager.clearFocus()
                            onOpenGlossaryReference(it)
                        },
                        onExampleWordClick = {
                            focusManager.clearFocus()
                            onOpenGlossaryReference(it)
                        },
                        onRelatedWordClick = {
                            focusManager.clearFocus()
                            onOpenRelatedWord(it)
                        }
                    )
                }
            }
        } else if (definitionContent != null) {
            item(key = "definition") {
                DefinitionsCard(
                    title = stringResource(R.string.detail_definitions_title),
                    content = definitionContent,
                    onGlossaryReferenceClick = { referenceId ->
                        focusManager.clearFocus()
                        onOpenGlossaryReference(referenceId)
                    }
                )
            }
        }

        // Secondary data is loaded only once the list approaches it or a visible example needs it.
        if (detailState.needsExtras && error == null) {
            item(key = "extras") {
                LaunchedEffect(item.id) { onLoadExtras() }
                androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        if (kanjiInfo.isNotEmpty()) {
            item {
                KanjiInformationSection(
                title = stringResource(R.string.detail_kanji_title),
                items = kanjiInfo
                )
            }
        }

        if (wordPictures.isNotEmpty()) {
            item {
                PicturesSection(
                title = stringResource(R.string.detail_pictures_title),
                pictures = wordPictures,
                onImageClick = { zoomedPictureUrl = it }
                )
            }
        }

        if (relatedItems.isNotEmpty()) {
            item {
                RelatedWordsCard(
                title = stringResource(R.string.detail_similar_words_title),
                items = relatedItems,
                onWordClick = {
                    focusManager.clearFocus()
                    onOpenRelatedWord(it)
                }
                )
            }
        }

        if (homophones.isNotEmpty()) {
            item {
                RelatedWordsCard(
                title = stringResource(R.string.detail_homophones_title),
                items = homophones,
                onWordClick = {
                    focusManager.clearFocus()
                    onOpenRelatedWord(it)
                }
                )
            }
        }

        if (examples.isNotEmpty()) {
            item {
                CompositionLocalProvider(LocalExampleHeadword provides exampleHeadword) {
                ExamplesCard(
                title = stringResource(R.string.detail_additional_examples_title),
                items = examples,
                onWordClick = { wordId ->
                    focusManager.clearFocus()
                    onOpenGlossaryReference(wordId)
                }
                )
                }
            }
        }

    }

    // Keep overlays outside LazyColumn: lazy items that are off-screen are not composed,
    // which previously made image taps appear to do nothing unless the list bottom was visible.
    zoomedPictureUrl?.let { imageUrl ->
        ZoomableImageDialog(
            imageUrl = imageUrl,
            onDismiss = { zoomedPictureUrl = null }
        )
    }
}

@Composable
private fun DetailLoadingSkeleton(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShinjikaiUi.CardShape,
        colors = ShinjikaiUi.cardColors(),
        border = ShinjikaiUi.cardBorder(alpha = 0.24f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DetailStateCard(title: String, message: String, actionLabel: String, onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShinjikaiUi.CardShape,
        colors = ShinjikaiUi.cardColors(),
        border = ShinjikaiUi.cardBorder()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(text = message, style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

internal fun normalizeMeaningText(raw: String): String = raw.trim()
    .replace("$", "")
    .replace(MEANING_CONTROL_MARKS_REGEX, "")
    .replace(MEANING_ARABIC_SEMICOLON_REGEX, " ")
    .replace(MEANING_PAREN_BAR_REGEX, "( $1 )")
    .replace(MEANING_CATEGORY_LINE_REGEX) { match ->
        // "تصنيف: \a\b\" -> "تصنيف: a، b"
        val items = match.groupValues[2].split('\\').map { it.trim() }.filter { it.isNotEmpty() }
        "${match.groupValues[1]} ${items.joinToString("، ")}"
    }
    .replace(MEANING_BACKSLASH_REGEX, " / ")
    .replace("|", "")
    .replace(MEANING_ANGLE_GROUP_REGEX, "($1)")
    .replace(MEANING_STRAY_ANGLE_REGEX, "")
    .replace(MEANING_INLINE_TAG_REGEX) { match ->
        val label = (match.groups[1]?.value ?: match.groups[3]?.value).orEmpty().trim()
        val value = (match.groups[2]?.value ?: match.groups[4]?.value).orEmpty().trim()
        when {
            label.isEmpty() -> match.value
            // Source anchor markers like {74167a2d2015111552447:anchor} carry no text.
            value.equals("anchor", ignoreCase = true) -> ""
            value.all(Char::isDigit) -> "{$label:$value}"
            // Meaning-level cross-references, e.g. {…:5739#4:S}, link to the word id.
            GLOSSARY_REFERENCE_MEANING_ID_REGEX.matches(value) ->
                "{$label:${value.substringBefore('#').trim()}}"
            // Cross-references can carry a type suffix, e.g. {だいじしん:71912:S}.
            GLOSSARY_REFERENCE_SUFFIXED_ID_REGEX.matches(value) ->
                "{$label:${value.substringBefore(':').trim()}}"
            else -> "$label:"
        }
    }
    .replace(MEANING_BRACED_LABEL_REGEX) { match ->
        val label = match.groupValues[1].trim()
        if (label.isEmpty()) "" else "$label:"
    }
    .replace(MEANING_DOUBLE_COLON_REGEX, ":")
    .replace(MEANING_LEADING_REFERENCE_FRAGMENT_REGEX, "$1")
    .replace(MEANING_UNCLOSED_REFERENCE_REGEX, "$1")
    .replace(MEANING_STRAY_OPEN_BRACE_REGEX, "")
    .replace(MEANING_STRAY_CLOSE_BRACE_REGEX, "")
    .replace(MEANING_BULLET_PREFIX_REGEX, "")
    .replace(MEANING_EMPTY_BRACES_REGEX, "")
    .replace(MEANING_TRAILING_SPACES_REGEX, "")
    .replace(MEANING_MULTISPACE_REGEX, " ")
    .trim()

/** Cleans an example sentence's Arabic translation (shown as plain text, no links). */
internal fun normalizeSentenceArabic(raw: String): String = raw.trim()
    .replace("$", "")
    .replace(MEANING_CONTROL_MARKS_REGEX, "")
    .replace(MEANING_PAREN_BAR_REGEX, "($1)")
    .replace("|", "")
    .let(::stripSentenceReferences)
    .replace(SENTENCE_NOTE_REGEX, "($1)")
    .replace(MEANING_STRAY_OPEN_BRACE_REGEX, "")
    .replace(MEANING_STRAY_CLOSE_BRACE_REGEX, "")
    .replace(MEANING_BACKSLASH_REGEX, " / ")
    .replace(SENTENCE_TRAILING_SEMICOLON_REGEX, "")
    .replace(MEANING_MULTISPACE_REGEX, " ")
    .trim()

/** Cleans an example sentence's Japanese text (word links come separately). */
internal fun normalizeSentenceText(raw: String): String = stripSentenceReferences(raw.trim())
    .replace(SENTENCE_NOTE_REGEX, "$1")
    .replace(MEANING_STRAY_OPEN_BRACE_REGEX, "")
    .replace(MEANING_STRAY_CLOSE_BRACE_REGEX, "")
    .trim()

private fun stripSentenceReferences(text: String): String = text
    .replace(SENTENCE_REFERENCE_REGEX, "$1")
    .replace(MEANING_LEADING_REFERENCE_FRAGMENT_REGEX, "$1")
    .replace(MEANING_UNCLOSED_REFERENCE_REGEX, "$1")

private fun normalizeMeaningNote(raw: String): String {
    val cleaned = normalizeMeaningText(raw)
    return cleaned.takeUnless { it.equals("no", true) || it == "-" }.orEmpty()
}

private fun formatDefinition(
    meanings: List<Meaning>?,
    notePrefix: String,
    enableGlossaryLinks: Boolean
): DefinitionContent {
    val entries = formatMeaningEntries(meanings)
    if (entries.isEmpty()) return DefinitionContent(text = "", references = emptyList())

    val references = mutableListOf<GlossaryReference>()
    val text = buildString {
        entries.forEachIndexed { index, entry ->
            if (index > 0) append("\n\n")
            append("- ")
            append(
                stripGlossaryReferences(
                    raw = entry.definition,
                    enableGlossaryLinks = enableGlossaryLinks,
                    references = references,
                    baseOffset = length
                )
            )
            if (entry.note.isNotBlank()) {
                append("\n")
                append(notePrefix)
                append(
                    stripGlossaryReferences(
                        raw = entry.note,
                        enableGlossaryLinks = enableGlossaryLinks,
                        references = references,
                        baseOffset = length
                    )
                )
            }
        }
    }

    return DefinitionContent(text = text, references = references)
}

private fun formatMeaningEntries(meanings: List<Meaning>?): List<MeaningEntry> {
    if (meanings.isNullOrEmpty()) return emptyList()
    return meanings.mapNotNull { meaning ->
        val definition = normalizeMeaningText(meaning.arabic)
        val note = normalizeMeaningNote(meaning.note)
        if (definition.isEmpty() && note.isEmpty()) null else MeaningEntry(definition.ifBlank { "-" }, note)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ClickableDefinitionText(
    text: String,
    references: List<GlossaryReference>,
    style: TextStyle,
    textAlign: TextAlign,
    onReferenceClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    asParagraph: Boolean = false
) {
    val referenceColor = MaterialTheme.colorScheme.primary
    val referenceMarkerColor = referenceColor.copy(alpha = REFERENCE_MARKER_ALPHA)
    val markerHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        val fontSize = if (style.fontSize.isSpecified) style.fontSize else 16.sp
        fontSize.toPx() * REFERENCE_MARKER_HEIGHT_FRACTION
    }
    val markerRadiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { 2.dp.toPx() }
    val defaultColor = if (style.color == Color.Unspecified) {
        MaterialTheme.colorScheme.onSurface
    } else {
        style.color
    }
    val validReferences = references.filter { reference ->
        reference.id > 0 &&
            reference.start >= 0 &&
            reference.end > reference.start &&
            reference.end <= text.length
    }
    if (validReferences.isEmpty()) {
        Text(
            text = text,
            modifier = modifier,
            style = style,
            color = defaultColor,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = overflow
        )
        return
    }

    val annotatedText = remember(text, validReferences, referenceColor) {
        buildAnnotatedString {
            append(text)
            validReferences.forEach { reference ->
                addStyle(
                    style = SpanStyle(color = referenceColor),
                    start = reference.start,
                    end = reference.end
                )
                addStringAnnotation(
                    tag = GLOSSARY_REFERENCE_ANNOTATION_TAG,
                    annotation = reference.id.toString(),
                    start = reference.start,
                    end = reference.end
                )
            }
        }
    }

    if (asParagraph || maxLines != Int.MAX_VALUE) {
        var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
        ClickableText(
            text = annotatedText,
            modifier = modifier.drawBehind {
                val result = layout ?: return@drawBehind
                validReferences.forEach { reference ->
                    drawMarkerStroke(result, reference.start, reference.end, referenceMarkerColor, markerHeightPx, markerRadiusPx)
                }
            },
            style = style.copy(color = defaultColor, textAlign = textAlign),
            maxLines = maxLines,
            overflow = overflow,
            onTextLayout = { layout = it },
            onClick = { offset ->
                annotatedText
                    .getStringAnnotations(GLOSSARY_REFERENCE_ANNOTATION_TAG, offset, offset)
                    .firstOrNull()
                    ?.item
                    ?.toIntOrNull()
                    ?.let(onReferenceClick)
            }
        )
        return
    }

    val lines = remember(text, validReferences) {
        splitDefinitionSegmentsByLine(buildDefinitionTextSegments(text, validReferences))
    }
    val horizontalAlignment = when (textAlign) {
        TextAlign.Right, TextAlign.End -> Alignment.End
        TextAlign.Center -> Alignment.CenterHorizontally
        else -> Alignment.Start
    }
    val horizontalArrangement = when (textAlign) {
        TextAlign.Right, TextAlign.End -> Arrangement.End
        TextAlign.Center -> Arrangement.Center
        else -> Arrangement.Start
    }

    Column(
        modifier = modifier,
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        lines.forEach { line ->
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = horizontalArrangement,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                line.forEach { segment ->
                    if (segment.referenceId != null) {
                        var segmentLayout by remember(segment.text) {
                            mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null)
                        }
                        Text(
                            text = segment.text,
                            modifier = Modifier
                                .clickable { onReferenceClick(segment.referenceId) }
                                .drawBehind {
                                    val result = segmentLayout ?: return@drawBehind
                                    drawMarkerStroke(result, 0, segment.text.length, referenceMarkerColor, markerHeightPx, markerRadiusPx)
                                },
                            style = style.copy(
                                color = referenceColor,
                                textDirection = TextDirection.ContentOrLtr
                            ),
                            color = referenceColor,
                            textAlign = TextAlign.Start,
                            onTextLayout = { segmentLayout = it }
                        )
                    } else {
                        Text(
                            text = segment.text,
                            style = style,
                            color = defaultColor,
                            textAlign = textAlign
                        )
                    }
                }
            }
        }
    }
}

/** Collapsing must hide at least this many lines; a shorter leftover is simply shown. */
private const val MIN_HIDDEN_DEFINITION_LINES = 3

/** Definition text that collapses to [collapsedLines], but only when that hides a worthwhile amount. */
@Composable
private fun CollapsibleDefinitionText(
    text: String,
    references: List<GlossaryReference>,
    collapsedLines: Int,
    onReferenceClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Right,
        textDirection = TextDirection.Rtl,
        fontSize = 17.sp,
        lineHeight = 29.sp
    )
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints(modifier = modifier) {
        val width = constraints.maxWidth
        val collapsible = remember(text, style, width, textMeasurer) {
            val lineCount = textMeasurer.measure(
                text = AnnotatedString(text),
                style = style,
                constraints = Constraints(maxWidth = width)
            ).lineCount
            lineCount >= collapsedLines + MIN_HIDDEN_DEFINITION_LINES
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ClickableDefinitionText(
                text = text,
                references = references,
                style = style,
                textAlign = TextAlign.Right,
                onReferenceClick = onReferenceClick,
                maxLines = if (collapsible && !expanded) collapsedLines else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                // Same line breaks collapsed and expanded, so expanding only adds lines.
                asParagraph = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (collapsible) {
                DetailExpandToggle(expanded = expanded, onClick = { expanded = !expanded })
            }
        }
    }
}

/** Opacity and height (as a fraction of the font size) of the highlighter stroke under linked words. */
private const val REFERENCE_MARKER_ALPHA = 0.16f
private const val REFERENCE_MARKER_HEIGHT_FRACTION = 0.42f

/**
 * Draws a highlighter-style stroke under [start, end) of [layout], one stroke per visual line,
 * sitting on the baseline so it covers the lower part of the glyphs.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMarkerStroke(
    layout: androidx.compose.ui.text.TextLayoutResult,
    start: Int,
    end: Int,
    color: Color,
    markerHeight: Float,
    radius: Float
) {
    val textLength = layout.layoutInput.text.length
    val safeStart = start.coerceIn(0, textLength)
    val safeEnd = end.coerceIn(safeStart, textLength)
    if (safeEnd <= safeStart) return
    val firstLine = layout.getLineForOffset(safeStart)
    val lastLine = layout.getLineForOffset(safeEnd - 1).coerceAtMost(layout.lineCount - 1)
    for (line in firstLine..lastLine) {
        val lineStart = maxOf(safeStart, layout.getLineStart(line))
        val lineEnd = minOf(safeEnd, layout.getLineEnd(line, visibleEnd = true))
        if (lineEnd <= lineStart) continue
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        for (offset in lineStart until lineEnd) {
            val box = layout.getBoundingBox(offset)
            left = minOf(left, box.left)
            right = maxOf(right, box.right)
        }
        if (right <= left) continue
        val baseline = layout.getLineBaseline(line)
        val top = baseline - markerHeight * 0.72f
        drawRoundRect(
            color = color,
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(right - left, markerHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius)
        )
    }
}

private fun buildDefinitionTextSegments(
    text: String,
    references: List<GlossaryReference>
): List<DefinitionTextSegment> {
    val segments = mutableListOf<DefinitionTextSegment>()
    var cursor = 0
    references.sortedWith(compareBy<GlossaryReference> { it.start }.thenBy { it.end })
        .forEach { reference ->
            if (reference.start < cursor || reference.end > text.length) return@forEach
            if (cursor < reference.start) {
                segments += DefinitionTextSegment(text.substring(cursor, reference.start), null)
            }
            segments += DefinitionTextSegment(text.substring(reference.start, reference.end), reference.id)
            cursor = reference.end
        }
    if (cursor < text.length) {
        segments += DefinitionTextSegment(text.substring(cursor), null)
    }
    return segments.filter { it.text.isNotEmpty() }
}

private fun splitDefinitionSegmentsByLine(
    segments: List<DefinitionTextSegment>
): List<List<DefinitionTextSegment>> {
    val lines = mutableListOf<MutableList<DefinitionTextSegment>>(mutableListOf())
    segments.forEach { segment ->
        val parts = segment.text.split('\n')
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                lines += mutableListOf<DefinitionTextSegment>()
            }
            if (part.isNotEmpty()) {
                lines.last() += DefinitionTextSegment(part, segment.referenceId)
            }
        }
    }
    return lines.map { line -> line.toList() }.ifEmpty { listOf(emptyList()) }
}

private fun shiftGlossaryReferences(
    references: List<GlossaryReference>,
    offset: Int
): List<GlossaryReference> {
    if (offset == 0) return references
    return references.map { reference ->
        reference.copy(
            start = if (reference.start >= 0) reference.start + offset else reference.start,
            end = if (reference.end >= 0) reference.end + offset else reference.end
        )
    }
}

private fun formatDetailMeaningEntry(meaning: Meaning, details: WordDetailsResponse): DetailMeaningEntry {
    val definitionReferences = mutableListOf<GlossaryReference>()
    val noteReferences = mutableListOf<GlossaryReference>()
    val definition = stripGlossaryReferences(
        raw = normalizeMeaningText(meaning.arabic),
        enableGlossaryLinks = true,
        references = definitionReferences
    )
    val note = stripGlossaryReferences(
        raw = normalizeMeaningNote(meaning.note),
        enableGlossaryLinks = true,
        references = noteReferences
    )
    val references = definitionReferences + noteReferences
    val japanese = meaning.japanese.orEmpty().trim()
    val source = meaning.source.orEmpty().trim()
    val pictures = extractDetailPictures(meaning.pictures)
    val examples = details.examplesForMeaning(meaning)
    return DetailMeaningEntry(
        definition = definition.ifBlank { "-" },
        note = note,
        definitionReferences = definitionReferences,
        noteReferences = noteReferences,
        japanese = japanese,
        source = source,
        references = references,
        relatedGroups = meaning.related.filter { group ->
            group.items.any { it.text.isNotBlank() || it.kana.isNotBlank() }
        },
        pictures = pictures,
        examples = examples
    )
}

private fun normalizeApiImageUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val normalized = trimmed.replace('\\', '/')
    return when {
        WINDOWS_ABSOLUTE_IMAGE_PATH_REGEX.matches(normalized) -> normalized
        normalized.startsWith("file:/", true) -> normalized
        LOCAL_ABSOLUTE_IMAGE_PATH_REGEX.matches(normalized) -> "file://$normalized"
        else -> null
    }
}

private fun extractDetailPictures(elements: List<JsonElement>): List<DetailPicture> {
    return elements.mapNotNull { element ->
        val url = extractApiPictureUrl(element)
            ?.let(::normalizeApiImageUrl)
            ?: return@mapNotNull null
        DetailPicture(
            url = url,
            description = extractPictureDescription(element).orEmpty()
        )
    }.distinctBy(DetailPicture::url)
}

private fun extractApiPictureUrl(element: JsonElement): String? {
    return extractPictureReference(element)
}

internal fun forceRtlText(text: String): String = "\u202B$text\u202C"

internal fun formatOfflineSearchPreview(raw: String): String {
    val references = mutableListOf<GlossaryReference>()
    return stripGlossaryReferences(
        raw = normalizeMeaningText(raw),
        enableGlossaryLinks = true,
        references = references
    ).replace("\n", " ").replace(SEARCH_PREVIEW_MULTISPACE_REGEX, " ").trim()
}

@Composable
internal fun CategorySearchBanner(label: String, onClear: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShinjikaiUi.CardShape,
        colors = CardDefaults.cardColors(containerColor = ShinjikaiUi.panelColor(alpha = 0.22f)),
        border = ShinjikaiUi.cardBorder(alpha = 0.22f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.detail_category_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            TextButton(onClick = onClear) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DetailWordHeaderCard(
    kanji: String,
    kana: String,
    writingParts: List<com.shinjikai.dictionary.data.WritingPart>?,
    alternateWritings: List<String>,
    commonnessLevel: Int?,
    jlptLevel: Int?,
    categoryChips: List<CategoryChipModel>,
    onCategoryClick: (CategoryChipModel) -> Unit,
    pronounceLabel: String,
    actions: DetailActions,
    onSpeakKana: () -> Unit,
    onKanjiClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val watermark = remember(kanji, kana) { kanjiWatermarkChar(kanji.ifBlank { kana }) }
    DetailSectionSurface {
        Box {
            watermark?.let { KanjiWatermark(mark = it, fontSize = 120.sp) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                HeadwordFuriganaText(
                    text = kanji,
                    reading = kana,
                    parts = writingParts,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onKanjiClick),
                    baseStyle = MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 52.sp,
                        lineHeight = 64.sp
                    ),
                    rubyStyle = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 15.sp,
                        color = colors.onSurfaceVariant
                    ),
                    textAlign = TextAlign.Center,
                    autoFit = true
                )
                if (alternateWritings.isNotEmpty()) {
                    var writingsExpanded by remember(alternateWritings) { mutableStateOf(false) }
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (writingsExpanded) 180f else 0f,
                        label = "otherWritingsArrow"
                    )
                    val toggleLabel = stringResource(R.string.detail_other_writings, alternateWritings.size)
                    Row(
                        modifier = Modifier
                            .clip(ShinjikaiUi.PillShape)
                            .clickable(role = Role.Button, onClickLabel = toggleLabel) {
                                writingsExpanded = !writingsExpanded
                            }
                            .heightIn(min = 40.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .semantics { stateDescription = if (writingsExpanded) "مفتوحة" else "مطوية" },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = toggleLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_detail_expand),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(arrowRotation)
                        )
                    }
                    AnimatedVisibility(
                        visible = writingsExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            alternateWritings.forEach { writing ->
                                DetailWordChip(text = writing)
                            }
                        }
                    }
                }
                if (commonnessLevel != null || jlptLevel != null || categoryChips.isNotEmpty()) {
                    DetailWordMetaRow(
                        commonnessLevel = commonnessLevel,
                        jlptLevel = jlptLevel,
                        categoryChips = categoryChips,
                        onCategoryClick = onCategoryClick
                    )
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val requiredWidth = 148.dp + with(androidx.compose.ui.platform.LocalDensity.current) { 132.sp.toDp() }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        maxItemsInEachRow = if (maxWidth < requiredWidth) 1 else 3,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DetailActionButton(
                            text = pronounceLabel,
                            iconRes = R.drawable.ic_detail_speaker,
                            onClick = onSpeakKana,
                            primary = true,
                            modifier = Modifier.weight(1.2f)
                        )
                        DetailActionButton(
                            text = stringResource(if (actions.isBookmarked) R.string.detail_saved else R.string.detail_save),
                            iconRes = if (actions.isBookmarked) R.drawable.ic_nav_bookmarks_filled else R.drawable.ic_nav_bookmarks,
                            onClick = actions.onToggleBookmark,
                            active = actions.isBookmarked,
                            modifier = Modifier.weight(1f)
                        )
                        DetailActionButton(
                            text = stringResource(if (actions.isAddedToAnki) R.string.detail_anki_added else R.string.detail_anki_short),
                            iconRes = R.drawable.ic_anki,
                            onClick = actions.onAddToAnki,
                            active = actions.isAddedToAnki,
                            enabled = !actions.isAddingToAnki,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/** First kanji of [text] (or its first character) for the faint corner watermark. */
internal fun kanjiWatermarkChar(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed == "-") return null
    var index = 0
    while (index < trimmed.length) {
        val codePoint = trimmed.codePointAt(index)
        if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) {
            return String(Character.toChars(codePoint))
        }
        index += Character.charCount(codePoint)
    }
    return String(Character.toChars(trimmed.codePointAt(0)))
}

/** Big faded kanji in the card's top-left corner, like the Anki card design. Decorative only. */
@Composable
internal fun BoxScope.KanjiWatermark(mark: String, fontSize: TextUnit) {
    Text(
        text = mark,
        modifier = Modifier
            .align(AbsoluteAlignment.TopLeft)
            .offset(x = 8.dp, y = (-fontSize.value * 0.1f).dp)
            .clearAndSetSemantics { },
        style = TextStyle(
            fontFamily = FontFamily.Default,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold
        ),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        maxLines = 1,
        softWrap = false
    )
}

/** Actions owned by the detail route (bookmark state, Anki export, navigation). */
data class DetailActions(
    val isBookmarked: Boolean,
    val onToggleBookmark: () -> Unit,
    val isAddedToAnki: Boolean,
    val isAddingToAnki: Boolean,
    val onAddToAnki: () -> Unit,
    val onGoBack: () -> Unit
)

/** Up to three kanji of the word for the faint header mark; null when the word has none. */
private fun detailHeaderMark(kanji: String, kana: String): String? {
    val kanjiChars = kanji.filter { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
    return when {
        kanjiChars.isNotEmpty() -> kanjiChars.take(3)
        kana.isNotBlank() && kana != "-" && kana.length <= 3 -> kana
        else -> null
    }
}

@Composable
internal fun DetailBackPill(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = ShinjikaiUi.PillShape,
        color = colors.surface,
        contentColor = colors.onSurfaceVariant,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.padding(top = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .padding(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_nav_back),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.nav_back),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun DetailActionButton(
    text: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val container = when {
        primary -> colors.primary
        active -> colors.primaryContainer
        else -> Color.Transparent
    }
    val content = when {
        primary -> colors.onPrimary
        active -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 44.dp),
        shape = ShinjikaiUi.PillShape,
        color = container,
        contentColor = if (enabled) content else content.copy(alpha = 0.38f),
        border = if (primary || active) null else BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Commonness, JLPT level and category chips on one line of the word card.
 * The chips drop to their own line when they don't fit beside the levels.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DetailWordMetaRow(
    commonnessLevel: Int?,
    jlptLevel: Int?,
    categoryChips: List<CategoryChipModel>,
    onCategoryClick: (CategoryChipModel) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (commonnessLevel != null || jlptLevel != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (commonnessLevel != null) {
                    DetailCommonness(level = commonnessLevel)
                }
                if (jlptLevel != null) {
                    Text(
                        text = "JLPT N$jlptLevel",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
        if (categoryChips.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.align(Alignment.CenterVertically),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categoryChips.forEach { chip ->
                    DetailCategoryChip(text = chip.label, onClick = { onCategoryClick(chip) })
                }
            }
        }
    }
}

@Composable
private fun DetailCommonness(level: Int) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(detailCommonnessLevelRes(level))
    val description = stringResource(R.string.commonness_a11y, label, level, 5)
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            maxLines = 1
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(5) { index ->
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(
                            if (index < level) colors.primary else colors.outlineVariant,
                            CircleShape
                        )
                )
            }
        }
    }
}

@StringRes
private fun detailCommonnessLevelRes(level: Int): Int = when (level) {
    5 -> R.string.commonness_level_5
    4 -> R.string.commonness_level_4
    3 -> R.string.commonness_level_3
    2 -> R.string.commonness_level_2
    else -> R.string.commonness_level_1
}

private val DetailSectionShape = RoundedCornerShape(28.dp)
private val DetailTileShape = RoundedCornerShape(22.dp)
private val DetailInnerShape = RoundedCornerShape(18.dp)
private val MeaningTileShape = RoundedCornerShape(22.dp)

@Composable
private fun DetailSectionSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DetailSectionShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content
    )
}

/** Titled bento card used by every detail section. */
@Composable
private fun DetailSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    DetailSectionSurface(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DetailSectionTitle(text = title, trailing = trailing)
            content()
        }
    }
}

@Composable
private fun DetailSectionTitle(
    text: String,
    trailing: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DetailWordChip(
    text: String,
    onClick: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(ShinjikaiUi.PillShape)
            .background(colors.surfaceVariant.copy(alpha = 0.45f))
            .border(1.dp, colors.outlineVariant, ShinjikaiUi.PillShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            color = colors.onSecondaryContainer,
            maxLines = 1
        )
    }
}

@Composable
private fun DetailCategoryChip(
    text: String,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(ShinjikaiUi.PillShape)
            .background(colors.primaryContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(
            painter = painterResource(R.drawable.ic_settings_chevron),
            contentDescription = null,
            tint = colors.onPrimaryContainer,
            modifier = Modifier.size(14.dp)
        )
    }
}

/** Small show more / show less link; sits under the text it expands. */
@Composable
private fun DetailExpandToggle(expanded: Boolean, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "expandToggleArrow"
    )
    Row(
        modifier = Modifier
            // Lines the label up with the text above despite the ripple padding.
            .offset(x = (-10).dp)
            .heightIn(min = 32.dp)
            .clip(ShinjikaiUi.PillShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(if (expanded) R.string.detail_show_less else R.string.detail_show_more),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
        Icon(
            painter = painterResource(R.drawable.ic_detail_expand),
            contentDescription = null,
            tint = color,
            modifier = Modifier
                .size(16.dp)
                .rotate(arrowRotation)
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DefinitionsCard(
    title: String,
    content: DefinitionContent,
    onGlossaryReferenceClick: (Int) -> Unit
) {
    DetailSectionCard(title = title) {
        CollapsibleDefinitionText(
            text = content.text,
            references = content.references,
            collapsedLines = 6,
            onReferenceClick = onGlossaryReferenceClick,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
        )
        if (content.references.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                content.references.distinctBy { "${it.id}|${it.label}" }.forEach { reference ->
                    DetailWordChip(
                        text = reference.label,
                        onClick = { onGlossaryReferenceClick(reference.id) }
                    )
                }
            }
        }
    }
}

internal fun buildDetailAnkiNoteContent(
    useOfflineMode: Boolean,
    detailState: DetailUiState
): com.shinjikai.dictionary.integration.AnkiNoteContent? {
    val item = detailState.selectedItem ?: return null
    val detailKana = detailState.details?.word?.kana.orEmpty()
    val kanji = detailState.details?.word?.writings?.firstOrNull { it.text.isNotBlank() }?.text
        .orEmpty()
        .ifBlank {
            detailKana.ifBlank {
                item.primaryWriting.ifBlank { item.kana.ifBlank { "-" } }
            }
        }
    val kana = detailKana.ifBlank { item.kana.ifBlank { "-" } }
    // Prefer the full meanings from the loaded details (online or offline); the list-row
    // summary can be empty for entries opened from history, categories or random picks.
    val summaryText = normalizeMeaningText(item.meaningSummary).let { text ->
        if (useOfflineMode) {
            text
        } else {
            text.replace("\n", " ").replace(SEARCH_PREVIEW_MULTISPACE_REGEX, " ").trim()
        }
    }
    val definitionContent = formatDefinition(
        meanings = detailState.details?.word?.meanings,
        notePrefix = "",
        enableGlossaryLinks = false
    ).takeIf { it.text.isNotBlank() }
        ?: DefinitionContent(
            text = summaryText,
            references = emptyList()
        )

    return buildAnkiNoteContent(
        kanji = kanji,
        kana = kana,
        meaning = definitionContent.text,
        examples = detailState.details?.let { details ->
            (details.directMeaningExamples() + details.additionalExamples())
                .distinctBy { it.id.takeIf { id -> id > 0 } ?: it.stableContentKey() }
        }.orEmpty()
    )
}

private fun buildAnkiNoteContent(
    kanji: String,
    kana: String,
    meaning: String,
    examples: List<SentenceExample>
): com.shinjikai.dictionary.integration.AnkiNoteContent {
    val cleanedMeaning = meaning.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "-" }
        .joinToString("\n")

    val primaryExample = examples.firstOrNull()
    val example = buildString {
        primaryExample?.let {
            val exampleText = normalizeSentenceText(it.text).ifBlank { it.kana }.trim()
            if (exampleText.isNotBlank()) {
                append(exampleText)
            }
            val exampleArabic = normalizeSentenceArabic(it.arabic)
            if (exampleArabic.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(exampleArabic)
            }
        }
    }.trim()

    return com.shinjikai.dictionary.integration.AnkiNoteContent(
        expression = kanji.ifBlank { kana }.ifBlank { "-" },
        reading = kana.takeIf { it.isNotBlank() && it != "-" && it != kanji }.orEmpty(),
        meaning = cleanedMeaning.ifBlank { "-" },
        example = example,
        speechText = kana.ifBlank { kanji }.ifBlank { "-" }
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MeaningHeader(count: Int) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            stringResource(R.string.detail_definitions_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium
        )
        if (count > 1) {
            Text(
                text = arabicPluralStringResource(R.plurals.detail_meanings_count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Dictionary a meaning was taken from, e.g. 明鏡. */
@Composable
private fun MeaningSourceLabel(source: String, modifier: Modifier = Modifier) {
    Text(
        text = source,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private val KANJI_DIGITS = charArrayOf('〇', '一', '二', '三', '四', '五', '六', '七', '八', '九')

/** 1 → 一, 10 → 十, 13 → 十三, 20 → 二十, 99 → 九十九; anything outside 1..99 stays in Western digits. */
internal fun toKanjiNumeral(number: Int): String {
    if (number !in 1..99) return number.toString()
    val tens = number / 10
    val ones = number % 10
    return buildString {
        if (tens > 1) append(KANJI_DIGITS[tens])
        if (tens > 0) append('十')
        if (ones > 0) append(KANJI_DIGITS[ones])
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MeaningEntryCard(
    modifier: Modifier,
    entryNumber: Int?,
    entry: DetailMeaningEntry,
    notePrefix: String,
    onImageClick: (String) -> Unit,
    onGlossaryReferenceClick: (Int) -> Unit,
    onExampleWordClick: (Int) -> Unit,
    onRelatedWordClick: (RelatedWordItem) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MeaningTileShape,
        color = colors.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (entryNumber != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.detail_meaning_number, entryNumber),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                    if (entry.source.isNotBlank()) {
                        MeaningSourceLabel(source = entry.source)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CollapsibleDefinitionText(
                    text = entry.definition,
                    references = entry.definitionReferences,
                    collapsedLines = 3,
                    onReferenceClick = onGlossaryReferenceClick,
                    modifier = Modifier.weight(1f)
                )
                if (entryNumber == null && entry.source.isNotBlank()) {
                    MeaningSourceLabel(
                        source = entry.source,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .widthIn(max = 88.dp)
                    )
                }
            }
            if (entry.note.isNotBlank()) {
                ClickableDefinitionText(
                    text = "$notePrefix${entry.note}",
                    references = shiftGlossaryReferences(entry.noteReferences, notePrefix.length),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = colors.onSurfaceVariant,
                        textDirection = TextDirection.Rtl,
                        lineHeight = 24.sp
                    ),
                    textAlign = TextAlign.Right,
                    onReferenceClick = onGlossaryReferenceClick,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (entry.japanese.isNotBlank()) {
                val citedJapaneseDefinition = formatJapaneseDefinitionWithSource(
                    japanese = entry.japanese,
                    source = entry.source
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = DetailInnerShape,
                    color = colors.surface
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = stringResource(R.string.detail_japanese_definition),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            textAlign = TextAlign.Right
                        )
                        SelectionContainer {
                            Text(
                                text = citedJapaneseDefinition,
                                modifier = Modifier.fillMaxWidth(),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textDirection = TextDirection.Ltr,
                                    lineHeight = 24.sp
                                ),
                                color = colors.onSurface,
                                textAlign = TextAlign.Left
                            )
                        }
                    }
                }
            }

            entry.relatedGroups.forEach { group ->
                MeaningRelatedGroupSection(
                    group = group,
                    onRelatedWordClick = onRelatedWordClick
                )
            }

            if (entry.pictures.isNotEmpty()) {
                EntryPicturesRow(
                    pictures = entry.pictures,
                    onImageClick = onImageClick
                )
            }

            if (entry.examples.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant)
                DetailSectionTitle(
                    text = stringResource(R.string.detail_meaning_examples_title),
                    trailing = arabicPluralStringResource(R.plurals.detail_examples_count, entry.examples.size)
                )
                ExampleList(
                    items = entry.examples,
                    initiallyVisible = EXAMPLES_PAGE_SIZE,
                    onWordClick = onExampleWordClick
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MeaningRelatedGroupSection(
    group: RelatedGroup,
    onRelatedWordClick: (RelatedWordItem) -> Unit
) {
    val title = group.label.ifBlank { stringResource(R.string.detail_related_words_title) }
    val visibleItems = group.items.filter { it.text.isNotBlank() || it.kana.isNotBlank() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            visibleItems.forEach { relatedWord ->
                DetailWordChip(
                    text = relatedWord.text.ifBlank { relatedWord.kana },
                    onClick = { onRelatedWordClick(relatedWord) }
                )
            }
        }
    }
}

internal fun stripGlossaryReferences(
    raw: String,
    enableGlossaryLinks: Boolean,
    references: MutableList<GlossaryReference>,
    baseOffset: Int = 0
): String {
    if (!enableGlossaryLinks) {
        return raw
    }

    val result = StringBuilder()
    var cursor = 0
    for (match in GLOSSARY_REFERENCE_REGEX.findAll(raw)) {
        val range = match.range
        if (cursor < range.first) {
            result.append(raw.substring(cursor, range.first))
        }
        val label = match.groupValues[1].trim()
        val id = match.groupValues[2].toIntOrNull()
        if (!label.isNullOrEmpty()) {
            val displayLabel = keepGlossaryTermOnOneLine(label)
            val start = result.length
            result.append(displayLabel)
            if (id != null && id > 0) {
                references += GlossaryReference(
                    id = id,
                    label = label,
                    start = baseOffset + start,
                    end = baseOffset + result.length
                )
            }
        }
        cursor = range.last + 1
    }
    if (cursor < raw.length) {
        result.append(raw.substring(cursor))
    }
    return result.toString()
}

private fun keepGlossaryTermOnOneLine(label: String): String {
    if (label.length < 2) return label
    return buildString {
        label.forEachIndexed { index, char ->
            if (index > 0 && shouldJoinGlossaryTermChars(label[index - 1], char)) {
                append(NO_BREAK_JOINER)
            }
            append(char)
        }
    }
}

private fun shouldJoinGlossaryTermChars(previous: Char, current: Char): Boolean {
    return !previous.isWhitespace() && !current.isWhitespace()
}

private fun formatJapaneseDefinitionWithSource(japanese: String, source: String): String {
    // The source is already shown in the meaning header, so strip any trailing
    // citation like 〔明鏡国語辞典〕 / 【…】 / (…) instead of repeating it in the text.
    var text = japanese.trim()
    val trimmedSource = source.trim()
    if (trimmedSource.isNotBlank()) {
        val citation = Regex(
            "[\\s\u3000]*[〔【\\[［(（]\\s*" + Regex.escape(trimmedSource) + "\\s*[〕】\\]］)）][\\s\u3000]*$"
        )
        text = text.replace(citation, "").trimEnd()
        if (text.endsWith(trimmedSource)) {
            text = text.removeSuffix(trimmedSource).trimEnd()
        }
    }
    return text.ifBlank { japanese.trim() }
}

@Composable
private fun EntryPicturesRow(
    pictures: List<DetailPicture>,
    onImageClick: (String) -> Unit
) {
    if (pictures.size == 1) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            PictureCard(
                picture = pictures.first(),
                onClick = { onImageClick(pictures.first().url) }
            )
        }
    } else {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = pictures,
                key = DetailPicture::url,
                contentType = { "detail-picture" }
            ) { picture ->
                PictureCard(picture = picture, onClick = { onImageClick(picture.url) })
            }
        }
    }
}

@Composable
private fun PictureCard(picture: DetailPicture, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = DetailTileShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.width(240.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AsyncImage(
                model = picture.url,
                contentDescription = if (picture.description.isEmpty()) stringResource(R.string.detail_pictures_title) else null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f)
                    .clip(RoundedCornerShape(14.dp))
            )
            if (picture.description.isNotBlank()) {
                Text(
                    text = forceRtlText(picture.description),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Rtl),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Right
                )
            }
        }
    }
}

@Composable
private fun PicturesSection(
    title: String,
    pictures: List<DetailPicture>,
    onImageClick: (String) -> Unit
) {
    DetailSectionCard(title = title, trailing = pictures.size.toString()) {
        EntryPicturesRow(pictures = pictures, onImageClick = onImageClick)
    }
}

/** Strip of kanji tiles; the selected tile's full meaning and readings show below it. */
@Composable
private fun KanjiInformationSection(
    title: String,
    items: List<KanjiInfo>
) {
    DetailSectionCard(title = title) {
        if (items.size == 1) {
            KanjiDetailPanel(item = items.first(), showGlyph = true)
        } else {
            var selectedIndex by rememberSaveable(items) { mutableStateOf(0) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Left-to-right so the tiles follow the order of the kanji in the word.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val gap = 8.dp
                        val labelSize = MaterialTheme.typography.labelMedium.fontSize
                        val tileWidth = with(androidx.compose.ui.platform.LocalDensity.current) {
                            (labelSize.toDp() * 4 + 8.dp).coerceAtLeast(48.dp)
                        }
                        val columns = ((maxWidth + gap) / (tileWidth + gap)).toInt()
                            .coerceIn(1, minOf(items.size, KANJI_STRIP_MAX_COLUMNS))
                        Column(
                            modifier = Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            items.indices.chunked(columns).forEach { rowIndices ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(gap)
                                ) {
                                    rowIndices.forEach { index ->
                                        KanjiStripTile(
                                            item = items[index],
                                            selected = index == selectedIndex,
                                            onClick = { selectedIndex = index },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(columns - rowIndices.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
                KanjiDetailPanel(item = items[selectedIndex.coerceIn(items.indices)])
            }
        }
    }
}

private const val KANJI_STRIP_MAX_COLUMNS = 5
private val KANJI_GLOSS_SEPARATOR_REGEX = Regex("[/،,؛;]")
private val KANJI_READING_SEPARATOR_REGEX = Regex("[・、,，;；\\s]+")
private val KanjiGlyphTileShape = RoundedCornerShape(14.dp)

/** First gloss of a kanji meaning, short enough for a strip tile. */
private fun shortKanjiMeaning(meaning: String): String =
    meaning.split(KANJI_GLOSS_SEPARATOR_REGEX).firstOrNull { it.isNotBlank() }.orEmpty().trim()

private fun splitKanjiReadings(raw: String): List<String> =
    raw.split(KANJI_READING_SEPARATOR_REGEX).map { it.trim() }.filter { it.isNotEmpty() }

private fun kanjiReadingAnnotated(reading: String, okuriganaColor: Color): AnnotatedString =
    buildAnnotatedString {
        val dot = reading.indexOf('.')
        if (dot < 0) {
            append(reading)
        } else {
            append(reading.substring(0, dot))
            withStyle(SpanStyle(color = okuriganaColor)) {
                append(reading.substring(dot + 1))
            }
        }
    }

@Composable
private fun KanjiStripTile(
    item: KanjiInfo,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val gloss = remember(item.meaning) { shortKanjiMeaning(item.meaning) }
    val contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    Column(
        modifier = modifier
            .clip(KanjiGlyphTileShape)
            .background(if (selected) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.55f))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = item.displayCharacter(),
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 36.sp),
            fontWeight = FontWeight.Bold,
            color = contentColor
        )
        // Always laid out, so tiles without a meaning keep the same height.
        Text(
            text = forceRtlText(gloss),
            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun KanjiDetailPanel(item: KanjiInfo, showGlyph: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val onReadings = remember(item.onYomi) { splitKanjiReadings(item.onYomi) }
    val kunReadings = remember(item.kunYomi) { splitKanjiReadings(item.kunYomi) }
    if (!showGlyph && item.meaning.isBlank() && onReadings.isEmpty() && kunReadings.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DetailInnerShape)
            .background(colors.surfaceVariant.copy(alpha = 0.55f))
            .animateContentSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showGlyph) {
            Text(
                text = item.displayCharacter(),
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp),
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (item.meaning.isNotBlank()) {
                Text(
                    text = forceRtlText(item.meaning),
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
            if (onReadings.isNotEmpty()) {
                KanjiReadingLine(stringResource(R.string.detail_on_yomi_label), onReadings)
            }
            if (kunReadings.isNotEmpty()) {
                KanjiReadingLine(stringResource(R.string.detail_kun_yomi_label), kunReadings)
            }
        }
    }
}

@Composable
private fun KanjiReadingLine(label: String, readings: List<String>) {
    val colors = MaterialTheme.colorScheme
    val okuriganaColor = colors.onSurface.copy(alpha = 0.5f)
    val text = remember(readings, okuriganaColor) {
        buildAnnotatedString {
            readings.forEachIndexed { index, reading ->
                if (index > 0) append("・")
                append(kanjiReadingAnnotated(reading, okuriganaColor))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = label,
            modifier = Modifier.alignByBaseline(),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant
        )
        SelectionContainer(modifier = Modifier.weight(1f, fill = false).alignByBaseline()) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface
            )
        }
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun ZoomableImageDialog(
    imageUrl: String,
    onDismiss: () -> Unit
) {
    var scale by remember(imageUrl) { mutableStateOf(1f) }
    var offset by remember(imageUrl) { mutableStateOf(Offset.Zero) }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding(),
            shape = ShinjikaiUi.CardShape,
            color = Color.Black.copy(alpha = 0.92f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onDismiss,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_settings_close), contentDescription = stringResource(R.string.action_cancel))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .clip(ShinjikaiUi.CompactShape),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(imageUrl) {
                                detectTransformGestures { centroid, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    // Keep the gesture focal point anchored and the viewport covered.
                                    val center = Offset(size.width / 2f, size.height / 2f)
                                    val focal = centroid - center
                                    val moved = focal + (offset - focal) * (newScale / scale) + pan
                                    val bounds = center * (newScale - 1f)
                                    offset = Offset(
                                        moved.x.coerceIn(-bounds.x, bounds.x),
                                        moved.y.coerceIn(-bounds.y, bounds.y)
                                    )
                                    scale = newScale
                                }
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
                Text(
                    text = stringResource(R.string.detail_pictures_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.74f),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun RelatedWordsCard(
    title: String,
    items: List<RelatedWordItem>,
    onWordClick: (RelatedWordItem) -> Unit
) {
    val wordFallback = stringResource(R.string.detail_word_fallback)
    DetailSectionCard(title = title) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { item ->
                DetailWordChip(
                    text = item.text.ifBlank { item.kana.ifBlank { wordFallback.format(item.wordId) } },
                    onClick = { onWordClick(item) }
                )
            }
        }
    }
}

@Composable
private fun ExamplesCard(
    title: String,
    items: List<SentenceExample>,
    onWordClick: (Int) -> Unit
) {
    DetailSectionCard(
        title = title,
        trailing = arabicPluralStringResource(R.plurals.detail_examples_count, items.size)
    ) {
        ExampleList(
            items = items,
            initiallyVisible = items.size,
            onWordClick = onWordClick
        )
    }
}

@Composable
private fun ExampleList(
    items: List<SentenceExample>,
    initiallyVisible: Int,
    onWordClick: (Int) -> Unit
) {
    var visibleCount by remember(items, initiallyVisible) {
        mutableStateOf(initiallyVisible.coerceAtMost(items.size))
    }
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    Column(modifier = Modifier.fillMaxWidth()) {
        items.take(visibleCount).forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(color = dividerColor)
            SentenceExampleRow(item = item, onWordClick = onWordClick)
        }
        if (visibleCount < items.size || items.size > initiallyVisible) {
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (visibleCount < items.size) {
            DetailExpandToggle(
                expanded = false,
                onClick = {
                    visibleCount = (visibleCount + EXAMPLES_PAGE_SIZE).coerceAtMost(items.size)
                }
            )
        } else if (items.size > initiallyVisible) {
            DetailExpandToggle(
                expanded = true,
                onClick = { visibleCount = initiallyVisible.coerceAtMost(items.size) }
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
@Suppress("DEPRECATION")
private fun SentenceExampleRow(
    item: SentenceExample,
    onWordClick: (Int) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val exampleFallback = stringResource(R.string.detail_example_fallback)
    val exampleCopiedMessage = stringResource(R.string.detail_example_copied)
    val copyLabel = stringResource(R.string.detail_copy_example)
    val displayText = normalizeSentenceText(item.text).ifBlank { item.kana.ifBlank { exampleFallback } }
    val arabicText = remember(item.arabic) { normalizeSentenceArabic(item.arabic) }
    val colors = MaterialTheme.colorScheme
    val headword = LocalExampleHeadword.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = {},
                onLongClickLabel = copyLabel,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    clipboardManager.setText(AnnotatedString(displayText))
                    Toast.makeText(context, exampleCopiedMessage, Toast.LENGTH_SHORT).show()
                }
            )
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        RubyJapaneseText(
            text = displayText,
            kana = item.kana,
            links = item.wordLinks.orEmpty(),
            onWordClick = onWordClick,
            modifier = Modifier.fillMaxWidth(),
            highlightWordId = headword?.wordId,
            highlightTerms = headword?.terms.orEmpty()
        )
        if (arabicText.isNotBlank()) {
            Text(
                text = forceRtlText(arabicText),
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDirection = TextDirection.Rtl,
                    lineHeight = 22.sp
                ),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun isRubyKanji(char: Char): Boolean {
    val block = Character.UnicodeBlock.of(char)
    return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
        block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
        block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
        char == '々' ||
        char == '〆'
}

private fun rubyLiteralEquals(textChar: Char, kanaChar: Char): Boolean {
    return textChar == kanaChar || normalizeRubyLiteral(textChar) == normalizeRubyLiteral(kanaChar)
}

private fun normalizeRubyLiteral(char: Char): Char {
    return when (char) {
        '。', '.' -> '。'
        '、', ',' -> '、'
        '！', '!' -> '！'
        '？', '?' -> '？'
        '：', ':' -> '：'
        '；', ';' -> '；'
        '（', '(' -> '（'
        '）', ')' -> '）'
        '「', '『' -> '「'
        '」', '』' -> '」'
        'ー', 'ｰ' -> 'ー'
        else -> char
    }
}

private fun rubyCanDropLiteral(char: Char): Boolean {
    return char.isWhitespace() || char == '"' || char == '\'' || char == '“' || char == '”'
}
