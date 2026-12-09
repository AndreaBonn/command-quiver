package com.github.commandquiver.android.core

/** Dati inseriti dall'utente per una voce nuova o modificata. */
data class EntryDraft(
    val name: String,
    val content: String,
    val type: EntryType,
    val tags: String,
    val sectionUuid: String,
)
