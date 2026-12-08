package com.github.commandquiver.android.core

/**
 * Voci di esempio per provare l'app prima di collegare il PC: le stesse di `core/samples.py`.
 *
 * Vivono solo in memoria e non passano mai dalla coda di invio, così non finiscono nel repository
 * dell'utente al primo sync.
 */
object DemoLibrary {

    private const val SECTION_UUID = "demo-section"

    private fun sample(index: Int, name: String, content: String, type: EntryType, tags: String) = Entry(
        uuid = "demo-$index", name = name, content = content, type = type, tags = tags,
        sectionUuid = SECTION_UUID, createdAt = "", updatedAt = "",
    )

    val library = Library(
        sections = listOf(Section(uuid = SECTION_UUID, name = "Generale", position = 0, isDefault = true)),
        entries = listOf(
            sample(1, "Spazio libero sul disco", "df -h", EntryType.SHELL, "sistema"),
            sample(2, "Cartelle più pesanti qui", "du -sh * | sort -h", EntryType.SHELL, "disco"),
            sample(3, "Ultimi 10 commit", "git log --oneline -10", EntryType.SHELL, "git"),
            sample(4, "Riassumi in 5 punti", "Riassumi il testo seguente in 5 punti chiave, con tono neutro:\n\n", EntryType.PROMPT, "scrittura"),
            sample(
                5, "Rispondi a un'email",
                "Scrivi una risposta cortese e breve a questa email, accettando la proposta:\n\n", EntryType.PROMPT, "email",
            ),
            sample(
                6, "Spiega un comando",
                "Spiegami passo per passo cosa fa questo comando e se è sicuro eseguirlo:\n\n", EntryType.PROMPT, "terminale",
            ),
        ),
    )
}
