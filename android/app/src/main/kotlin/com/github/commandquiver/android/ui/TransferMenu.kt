package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.github.commandquiver.android.R

/** Menu «altre azioni» della libreria: importa ed esporta le voci da file. */
@Composable
fun TransferMenu(canExport: Boolean, onImport: () -> Unit, onExport: () -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_import)) },
                onClick = {
                    open = false
                    onImport()
                },
            )
            // Una libreria vuota darebbe un file senza voci: meglio non offrirlo
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_export)) },
                enabled = canExport,
                onClick = {
                    open = false
                    onExport()
                },
            )
        }
    }
}
