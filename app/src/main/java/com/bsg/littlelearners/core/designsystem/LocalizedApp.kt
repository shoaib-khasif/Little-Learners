package com.bsg.littlelearners.core.designsystem

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.LayoutDirection
import com.bsg.littlelearners.core.designsystem.theme.LittleLearnersTheme
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.domain.model.AppLanguage
import java.util.Locale

/**
 * Switches the whole UI to [language] in-process (no network, no Activity restart, works on API 24+):
 * string resources resolve from values-ur, layout becomes RTL for Urdu, and the theme swaps to the
 * Nastaliq typography.
 *
 * The Activity context is kept as the base of a [ContextWrapper] (only resources are overridden) so
 * that Hilt view models, permission launchers and other Activity lookups keep working.
 */
@Composable
fun LocalizedApp(language: AppLanguage, content: @Composable () -> Unit) {
    val baseContext = LocalContext.current
    val baseConfiguration = LocalConfiguration.current
    val locale = remember(language) { Locale.forLanguageTag(language.bcp47) }
    val configuration = remember(baseConfiguration, locale) {
        Configuration(baseConfiguration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
    }
    val localizedContext = remember(baseContext, configuration) { LocalizedContextWrapper(baseContext, configuration) }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides configuration,
        LocalResources provides localizedContext.resources,
        LocalLayoutDirection provides if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalAppLanguage provides language,
    ) {
        LittleLearnersTheme(language, content)
    }
}

private class LocalizedContextWrapper(base: Context, configuration: Configuration) : ContextWrapper(base) {
    private val localizedResources: Resources = base.createConfigurationContext(configuration).resources
    override fun getResources(): Resources = localizedResources
}
