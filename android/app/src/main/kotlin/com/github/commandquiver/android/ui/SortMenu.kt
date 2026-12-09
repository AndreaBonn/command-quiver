package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.SortMode

private val MIN_TOUCH_TARGET = 48.dp
private val ICON_SIZE = 18.dp
private val MENU_ICON_SIZE = 24.dp

internal fun sortLabelRes(mode: SortMode): Int = when (mode) {
    SortMode.NAME_ASC -> R.string.sort_name_asc
    SortMode.NAME_DESC -> R.string.sort_name_desc
    SortMode.RECENT -> R.string.sort_recent
    SortMode.OLDEST -> R.string.sort_oldest
    SortMode.PERSONAL -> R.string.sort_personal
}

/** Selettore dell'ordinamento: il bottone dice quello in uso, il menu li elenca come scelta singola. */
@Composable
fun SortMenu(current: SortMode, onSort: (SortMode) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(sortLabelRes(current))
    val description = stringResource(R.string.sort_current, label)
    Box(modifier) {
        TextButton(
            onClick = { open = true },
            modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET).semantics { contentDescription = description },
        ) {
            Icon(painterResource(R.drawable.ic_sort), contentDescription = null, modifier = Modifier.size(ICON_SIZE))
            Text(label, Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortMode.entries.forEach { mode ->
                val selected = mode == current
                DropdownMenuItem(
                    text = { Text(stringResource(sortLabelRes(mode))) },
                    leadingIcon = {
                        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null)
                        else Spacer(Modifier.size(MENU_ICON_SIZE))
                    },
                    onClick = {
                        open = false
                        onSort(mode)
                    },
                    modifier = Modifier.semantics {
                        this.selected = selected
                        role = Role.RadioButton
                    },
                )
            }
        }
    }
}
