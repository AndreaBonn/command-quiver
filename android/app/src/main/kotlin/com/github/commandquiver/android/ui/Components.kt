package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Azione di uno stato vuoto: etichetta del pulsante e cosa fa. */
data class EmptyAction(val label: String, val onClick: () -> Unit)

/** Stato vuoto o di errore: titolo, spiegazione in linguaggio piano, un'azione principale e una secondaria. */
@Composable
fun EmptyState(title: String, body: String, action: EmptyAction?, secondary: EmptyAction? = null) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action?.let { Button(onClick = it.onClick) { Text(it.label) } }
        secondary?.let { TextButton(onClick = it.onClick) { Text(it.label) } }
    }
}
