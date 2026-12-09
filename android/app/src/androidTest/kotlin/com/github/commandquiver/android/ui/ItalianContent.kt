package com.github.commandquiver.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.test.platform.app.InstrumentationRegistry
import com.github.commandquiver.android.settings.LANGUAGE_IT
import com.github.commandquiver.android.settings.localizedContext

/** Contesto di test con le risorse in italiano: questi test asseriscono i testi italiani qualunque sia la lingua dell'emulatore. */
val italianContext get() = localizedContext(base = InstrumentationRegistry.getInstrumentation().targetContext, language = LANGUAGE_IT)

/** Come `setContent`, ma `stringResource` legge le risorse italiane. */
fun ComposeContentTestRule.setItalianContent(content: @Composable () -> Unit) = setContent {
    val italian = remember { italianContext }
    CompositionLocalProvider(LocalContext provides italian, LocalResources provides italian.resources) { content() }
}
