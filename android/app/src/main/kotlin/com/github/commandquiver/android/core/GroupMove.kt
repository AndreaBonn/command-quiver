package com.github.commandquiver.android.core

/**
 * Riordino personale dentro un gruppo: i preferiti stanno sempre sopra le altre voci, quindi una voce si
 * sposta solo fra quelle con la sua stessa stella. [visible] sono gli uuid nell'ordine a schermo.
 */
object GroupMove {

    /** Gli uuid del gruppo di [uuid] (preferiti o altre), nell'ordine a schermo. */
    fun groupOf(visible: List<String>, favorites: Set<String>, uuid: String): List<String> {
        val starred = uuid in favorites
        return visible.filter { (it in favorites) == starred }
    }

    /** Vero se [uuid] ha un vicino nel suo gruppo nella direzione chiesta. */
    fun canMove(visible: List<String>, favorites: Set<String>, uuid: String, up: Boolean): Boolean {
        val group = groupOf(visible, favorites, uuid)
        val index = group.indexOf(uuid)
        return index >= 0 && (if (up) index > 0 else index < group.lastIndex)
    }

    /** La riga [targetIndex] della lista intera, riportata dentro il gruppo di [uuid]: oltre il confine si ferma al bordo. */
    fun clampToGroup(visible: List<String>, favorites: Set<String>, uuid: String, targetIndex: Int): Int {
        val starred = uuid in favorites
        val first = visible.indexOfFirst { (it in favorites) == starred }
        val last = visible.indexOfLast { (it in favorites) == starred }
        return targetIndex.coerceIn(first, last)
    }
}
