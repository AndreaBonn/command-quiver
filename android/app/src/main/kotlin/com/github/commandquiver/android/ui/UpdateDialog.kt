package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.ReleaseInfo
import com.github.commandquiver.android.core.plainReleaseNotes

// Le note di release possono essere lunghe: scorrono dentro il dialog senza spingere fuori i pulsanti
private val NOTES_MAX_HEIGHT = 280.dp

/** Propone la release più nuova; «Scarica» apre l'APK nel browser, l'installazione la fa Android. */
@Composable
internal fun UpdateDialog(release: ReleaseInfo, onDownload: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_title, release.versionName)) },
        text = {
            Column(Modifier.heightIn(max = NOTES_MAX_HEIGHT).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.update_message))
                if (release.notes.isNotBlank()) {
                    Text(
                        text = plainReleaseNotes(release.notes).trim(),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDownload, modifier = Modifier.testTag("update_download")) {
                Text(stringResource(R.string.update_download))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_later)) } },
        modifier = Modifier.testTag("update_dialog"),
    )
}
