package com.github.commandquiver.android.ui

import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.SectionError
import com.github.commandquiver.android.sync.SectionRuleException

/** Messaggio localizzato per un rifiuto delle regole sulle sezioni (stesso senso dei messaggi del desktop). */
internal fun sectionErrorMessage(texts: UiTexts, error: SectionError): String = when (error) {
    SectionError.Empty -> texts.string(R.string.section_error_empty)
    is SectionError.Duplicate -> texts.string(R.string.section_error_duplicate, error.name)
    SectionError.DefaultNotDeletable -> texts.string(R.string.section_error_default_not_deletable)
}

/** Messaggio per l'utente: la regola violata se è una [SectionRuleException], altrimenti l'errore generico. */
internal fun sectionFailureMessage(texts: UiTexts, error: Throwable): String =
    if (error is SectionRuleException) sectionErrorMessage(texts, error.error) else texts.failure(error)
