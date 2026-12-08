package com.github.commandquiver.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Presentation

private const val COLLAPSED_LINES = 2

/** Voce della lista: tocco sulla card per leggerla intera, pulsante per copiarla. */
@Composable
fun EntryCard(entry: Entry, sectionName: String, pending: Boolean, onCopy: () -> Unit) {
    var expanded by rememberSaveable(entry.uuid) { mutableStateOf(false) }
    val clickLabel = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand)
    Card(Modifier.fillMaxWidth().clickable(onClickLabel = clickLabel) { expanded = !expanded }) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                MetaLine(entry = entry, sectionName = sectionName, pending = pending)
                Text(
                    text = if (expanded) entry.content else Presentation.preview(entry.content),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = if (entry.type == EntryType.SHELL) FontFamily.Monospace else FontFamily.Default,
                    maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
                val tags = Presentation.splitTags(entry.tags)
                if (tags.isNotEmpty()) {
                    Text(
                        tags.joinToString("  ") { "#$it" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(onClick = onCopy) {
                Icon(painterResource(R.drawable.ic_copy), contentDescription = stringResource(R.string.action_copy) + " " + entry.name)
            }
        }
    }
}

@Composable
private fun MetaLine(entry: Entry, sectionName: String, pending: Boolean) {
    val type = stringResource(if (entry.type == EntryType.SHELL) R.string.type_shell else R.string.type_prompt)
    val parts = listOfNotNull(type, sectionName.ifEmpty { null })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            parts.joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (pending) {
            Text(
                stringResource(R.string.pending_badge),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

/** Stato vuoto o di errore: titolo, spiegazione in linguaggio piano e un'azione per uscirne. */
@Composable
fun EmptyState(title: String, body: String, action: Pair<String, () -> Unit>?) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action?.let { (label, onClick) -> Button(onClick = onClick) { Text(label) } }
    }
}
