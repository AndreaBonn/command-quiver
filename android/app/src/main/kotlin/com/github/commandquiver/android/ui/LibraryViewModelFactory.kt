package com.github.commandquiver.android.ui

import android.app.Application
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.settings.currentLanguage
import com.github.commandquiver.android.settings.localizedContext
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File

/** Costruzione di produzione di [LibraryViewModel]: file, Keystore e rete veri. */
internal fun createLibraryViewModel(app: Application): LibraryViewModel {
    val settings = SettingsViewModel.productionSettings(app)
    val repository = VaultRepository(
        store = FileStore(File(app.filesDir, "vault")),
        connect = { settings.load()?.let { SettingsViewModel.productionClient(it.token) } },
        target = { settings.load()?.target },
    )
    return LibraryViewModel(
        repository = repository,
        settings = settings,
        texts = AndroidUiTexts { localizedContext(base = app, language = UiPrefs(app).currentLanguage(app)) },
    )
}
