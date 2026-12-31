package com.shinjikai.dictionary

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.shinjikai.dictionary.data.DictionaryUpdateResult

@Composable
internal fun DictionaryUpdatedDialog(report: DictionaryUpdateResult, onDismiss: () -> Unit) {
    val lines = listOfNotNull(
        if (report.addedImages > 0) {
            stringResource(R.string.dictionary_update_status_updated, report.addedWords, report.addedImages)
        } else if (report.addedWords > 0) {
            stringResource(R.string.dictionary_update_status_updated_words, report.addedWords)
        } else null,
        if (report.updatedWords > 0) stringResource(R.string.dictionary_update_dialog_updated, report.updatedWords) else null,
        if (report.removedWords > 0) stringResource(R.string.dictionary_update_dialog_removed, report.removedWords) else null
    )
    ShinjikaiDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.dictionary_update_dialog_title),
        iconRes = R.drawable.ic_settings_check,
        confirmLabel = stringResource(R.string.dictionary_update_dialog_confirm),
        onConfirm = onDismiss,
        message = lines.joinToString("\n"),
        showDismissButton = false
    )
}
