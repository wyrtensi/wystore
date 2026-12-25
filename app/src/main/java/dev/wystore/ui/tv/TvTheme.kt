package dev.wystore.ui.tv

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.Typography as TvTypography
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme
import dev.wystore.ui.components.wyRippleConfiguration
import dev.wystore.ui.components.wyTactileIndication

/** Distance from the screen edges a TV may cut off: 48dp at the sides, 27dp top and bottom. */
val TvOverscanHorizontal = 48.dp

/** How deep the top of a scrolling TV screen fades under the menu; also its top padding. */
val TvTopFade = 16.dp
val TvOverscanVertical = 27.dp

/**
 * The TV components' theme, taken from the phone theme already in place.
 *
 * One palette, one type scale and one set of corners for both: the TV interface is the same app
 * seen from further away, not a different one. The user's theme choice and dynamic colours reach it
 * too, and the phone components reused on TV - dialogs, settings - match the TV ones around them.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalMaterial3Api::class)
@Composable
fun TvTheme(dark: Boolean, content: @Composable () -> Unit) {
    val m3 = MaterialTheme.colorScheme
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = m3.primary,
        onPrimary = m3.onPrimary,
        primaryContainer = m3.primaryContainer,
        onPrimaryContainer = m3.onPrimaryContainer,
        secondary = m3.secondary,
        onSecondary = m3.onSecondary,
        secondaryContainer = m3.secondaryContainer,
        onSecondaryContainer = m3.onSecondaryContainer,
        tertiary = m3.tertiary,
        onTertiary = m3.onTertiary,
        background = m3.surface,
        onBackground = m3.onSurface,
        surface = m3.surfaceContainerLow,
        onSurface = m3.onSurface,
        surfaceVariant = m3.surfaceContainerHigh,
        onSurfaceVariant = m3.onSurfaceVariant,
        inverseSurface = m3.inverseSurface,
        inverseOnSurface = m3.inverseOnSurface,
        error = m3.error,
        onError = m3.onError,
        border = m3.primary,
        borderVariant = m3.outlineVariant
    )
    val type = MaterialTheme.typography
    // The phone's scale as it is. A TV is laid out at 960dp across, so the same sizes already read
    // from a sofa; enlarging them on top fitted four cards to a row and made every screen look like
    // a zoomed-in phone.
    val typography = TvTypography(
        displayLarge = type.displayLarge,
        displayMedium = type.displayMedium,
        displaySmall = type.displaySmall,
        headlineLarge = type.headlineLarge,
        headlineMedium = type.headlineMedium,
        headlineSmall = type.headlineSmall,
        titleLarge = type.titleLarge,
        titleMedium = type.titleMedium,
        titleSmall = type.titleSmall,
        bodyLarge = type.bodyLarge,
        bodyMedium = type.bodyMedium,
        bodySmall = type.bodySmall,
        labelLarge = type.labelLarge,
        labelMedium = type.labelMedium,
        labelSmall = type.labelSmall
    )
    // Keep any Material3 controls hosted inside TV screens using the same soft, non-blinking
    // shape-clipped tactile veil and ripple configuration as the phone Wy Hub theme.
    val tactileIndication = remember(dark) { wyTactileIndication(isDark = dark) }
    val rippleConfiguration = remember(dark) { wyRippleConfiguration(isDark = dark) }
    TvMaterialTheme(colorScheme = colors, typography = typography) {
        CompositionLocalProvider(
            LocalIndication provides tactileIndication,
            LocalRippleConfiguration provides rippleConfiguration,
            content = content
        )
    }
}
