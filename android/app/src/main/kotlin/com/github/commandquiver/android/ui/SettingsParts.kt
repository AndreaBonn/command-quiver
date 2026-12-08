package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.LibraryOverview
import com.github.commandquiver.android.core.Timestamps
import java.time.Instant

/** Primo collegamento: dove trovare sul PC i valori da copiare qui. */
@Composable
fun SetupSteps() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(R.string.settings_step1, R.string.settings_step2, R.string.settings_step3).forEachIndexed { index, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(26.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Collegamento già attivo: a quale repository e quando è arrivato l'ultimo aggiornamento. */
@Composable
fun ConnectedCard(repo: String, library: LibraryUiState) {
    val age = library.lastSyncAt?.let { LibraryOverview.ageOf(Timestamps.parse(it), Instant.now()) }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.settings_connected, repo), fontWeight = FontWeight.SemiBold)
            Text(
                age?.let { stringResource(R.string.settings_connected_detail, ageText(it)) } ?: stringResource(R.string.status_never),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
