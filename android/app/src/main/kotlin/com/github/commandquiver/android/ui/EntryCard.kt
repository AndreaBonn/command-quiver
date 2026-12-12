package com.github.commandquiver.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.LibraryFilter
import com.github.commandquiver.android.core.LibraryOverview
import com.github.commandquiver.android.core.Presentation

private const val PROMPT_PREVIEW_LINES = 2
private const val SHELL_PREVIEW_LINES = 1
private val MIN_TOUCH_TARGET = 48.dp

/** Come la voce si presenta nella lista, calcolato dalla schermata. */
data class EntryCardInfo(
    val sectionName: String,
    val pending: Boolean,
    val pinned: Boolean,
    val copied: Boolean,
    /** Spostamenti possibili in ordine personale; false altrove e al bordo della lista. */
    val canMoveUp: Boolean = false,
    val canMoveDown: Boolean = false,
    /** Stella accesa: la voce è un preferito del telefono. */
    val favorite: Boolean = false,
    /** La stella si mostra solo a preferiti letti e fuori dagli esempi. */
    val showFavorite: Boolean = false,
)

/** Azioni della card: copiare, modificare o eliminare la voce, filtrare la lista per uno dei suoi tag. */
data class EntryCardActions(
    val onCopy: () -> Unit,
    val onTag: (String) -> Unit,
    val onEdit: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onMoveUp: () -> Unit = {},
    val onMoveDown: () -> Unit = {},
    val onToggleFavorite: () -> Unit = {},
)

/** Voce della lista: il tocco la copia, «Mostra tutto» la apre per leggerla intera. */
@Composable
fun EntryCard(entry: Entry, info: EntryCardInfo, actions: EntryCardActions, modifier: Modifier = Modifier) {
    val copyLabel = stringResource(R.string.action_copy)
    val border = if (info.pinned) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = border,
        modifier = modifier.fillMaxWidth().clickable(onClickLabel = "$copyLabel ${entry.name}", onClick = actions.onCopy),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                MetaLine(entry = entry, info = info, onTag = actions.onTag)
                if (!LibraryOverview.contentRepeatsName(entry)) EntryContent(entry)
                ManageButtons(entryName = entry.name, info = info, actions = actions)
            }
            CopyButton(onCopy = actions.onCopy, entryName = entry.name)
        }
    }
}

/**
 * «Modifica» ed «Elimina» in chiaro sulla card (proposta V16): niente gesture nascoste, area di tocco da 48 dp.
 * In ordine personale si aggiungono «Sposta su» e «Sposta giù», l'alternativa al trascinamento (WCAG 2.5.7).
 */
@Composable
private fun ManageButtons(entryName: String, info: EntryCardInfo, actions: EntryCardActions) {
    val editDescription = stringResource(R.string.action_edit_entry, entryName)
    val deleteDescription = stringResource(R.string.action_delete_entry, entryName)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (info.showFavorite) FavoriteToggle(entryName = entryName, favorite = info.favorite, onToggle = actions.onToggleFavorite)
        OutlinedButton(
            onClick = actions.onEdit,
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET).semantics { contentDescription = editDescription },
        ) { Text(stringResource(R.string.action_edit)) }
        OutlinedButton(
            onClick = actions.onDelete,
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET).semantics { contentDescription = deleteDescription },
        ) { Text(stringResource(R.string.action_delete)) }
        if (info.canMoveUp) {
            MoveButton(icon = R.drawable.ic_arrow_up, description = stringResource(R.string.action_move_up_entry, entryName), onClick = actions.onMoveUp)
        }
        if (info.canMoveDown) {
            MoveButton(icon = R.drawable.ic_arrow_down, description = stringResource(R.string.action_move_down_entry, entryName), onClick = actions.onMoveDown)
        }
    }
}

/** Stella da 48 dp: annuncia lo stato (attiva/non attiva) e l'azione col nome della voce. */
@Composable
private fun FavoriteToggle(entryName: String, favorite: Boolean, onToggle: () -> Unit) {
    val description = stringResource(if (favorite) R.string.action_favorite_remove else R.string.action_favorite_add, entryName)
    IconToggleButton(checked = favorite, onCheckedChange = { onToggle() }, modifier = Modifier.size(MIN_TOUCH_TARGET)) {
        Icon(
            painterResource(if (favorite) R.drawable.ic_star else R.drawable.ic_star_border),
            contentDescription = description,
            tint = if (favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MoveButton(icon: Int, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(MIN_TOUCH_TARGET)) {
        Icon(painterResource(icon), contentDescription = description)
    }
}

@Composable
private fun CopyButton(onCopy: () -> Unit, entryName: String) {
    val description = stringResource(R.string.action_copy) + " " + entryName
    OutlinedButton(
        onClick = onCopy,
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = description },
    ) {
        Icon(painterResource(R.drawable.ic_copy), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.action_copy), Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun EntryContent(entry: Entry) {
    var expanded by rememberSaveable(entry.uuid) { mutableStateOf(false) }
    var overflows by rememberSaveable(entry.uuid) { mutableStateOf(false) }
    val shell = entry.type == EntryType.SHELL
    val colors = LocalTypeColors.current
    val text = if (expanded) LibraryOverview.trimmedContent(entry.content) else Presentation.preview(entry.content)
    if (shell) {
        Surface(color = colors.codeBackground, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = colors.codeText,
                maxLines = if (expanded) Int.MAX_VALUE else SHELL_PREVIEW_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow || entry.content.trim().contains('\n') },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else PROMPT_PREVIEW_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow || entry.content.trim().contains('\n') },
        )
    }
    if (overflows || expanded) {
        TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(stringResource(if (expanded) R.string.action_collapse_arrow else R.string.action_expand_arrow))
        }
    }
}

@Composable
private fun MetaLine(entry: Entry, info: EntryCardInfo, onTag: (String) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // I tag stanno sulla stessa riga del tipo: hanno l'area di tocco minima senza aggiungere una riga alla card
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        TypeBadge(entry.type)
        if (info.sectionName.isNotEmpty()) {
            Text(info.sectionName, style = MaterialTheme.typography.labelMedium, color = muted)
        }
        if (info.copied) {
            Text(stringResource(R.string.copied_badge), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = LocalTypeColors.current.shellText)
        }
        if (info.pending) {
            val why = stringResource(if (info.pinned) R.string.just_added else R.string.pending_why)
            Text(
                stringResource(R.string.pending_badge) + " · " + why,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Presentation.splitTags(entry.tags).forEach { TagChip(tag = it, onTag = onTag) }
    }
}

/** Tipo della voce come etichetta colorata, come il badge del desktop. */
@Composable
fun TypeBadge(type: EntryType) {
    val colors = LocalTypeColors.current
    val shell = type == EntryType.SHELL
    Surface(
        color = if (shell) colors.shellBackground else colors.promptBackground,
        contentColor = if (shell) colors.shellText else colors.promptText,
        shape = RoundedCornerShape(5.dp),
    ) {
        Text(
            stringResource(if (shell) R.string.badge_shell else R.string.type_prompt),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun TagChip(tag: String, onTag: (String) -> Unit) {
    val label = stringResource(R.string.action_filter_tag, tag)
    Surface(
        onClick = { onTag(tag) },
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        Text(
            LibraryFilter.TAG_PREFIX + tag,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
