package dev.wystore.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.core.view.WindowCompat
import dev.wystore.settings.AppSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WyStoreTheme(
    settings: AppSettings,
    /** The TV interface: the same palette and typeface, at the type sizes its layouts were measured with. */
    tv: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDark = ThemePolicy.isDark(settings.themeMode, systemDark)
    val useDynamic = ThemePolicy.canUseDynamicColor(settings.dynamicColorEnabled, Build.VERSION.SDK_INT)

    // Widened everywhere, dynamic palettes included: every card in the app is a container tone on
    // the surface, and Material's own step between them is a couple of units of lightness - enough
    // on a good screen at full brightness, and not enough anywhere else.
    val colorScheme = when {
        useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isDark -> dynamicDarkColorScheme(context).withSeparatedSurfaces()
        useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isDark -> dynamicLightColorScheme(context).withSeparatedSurfaces()
        // The TV wears the same Wy Hub palette: its graphite ramp is as neutral as the grey one
        // the TV had of its own, and the accent marks the focus as the old cyan did.
        // The phone's own look is Wy Hub's; see HubDarkColorScheme for why it is not widened.
        isDark -> hubDarkColorScheme(Color(settings.accent.argb))
        else -> hubLightColorScheme(Color(settings.accent.argb))
    }
    val language = LocalConfiguration.current.locales[0].language
    val typography = remember(language, tv) {
        // Manrope on the TV too; its sizes stay those its layouts were measured with.
        wyStoreTypography(
            family = if (ThemePolicy.brandFontCovers(language)) Manrope else FontFamily.Default,
            step = if (tv) 0 else 1
        )
    }

    // enableEdgeToEdge() picks both scrim colours and bar icon polarity from system dark mode by
    // default. On Android 9 (API 28), only flipping WindowInsetsController left white navigation
    // icons on a 90%-opaque white #E6FFFFFF scrim whenever in-app Dark theme ran on a Light phone.
    // Re-syncing SystemBarStyle with the in-app isDark keeps scrims and icons matched on API 28-35+.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findComponentActivity()
            if (activity != null) {
                applyEdgeToEdge(activity, isDark = isDark)
            } else {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }
    }

    val currentDensity = androidx.compose.ui.platform.LocalDensity.current
    val systemDensity = LocalSystemDensity.current ?: UiDensity.unwrap(currentDensity)
    val scaleAlreadyApplied = LocalUiScaleApplied.current
    val uiScaleFactor = dev.wystore.settings.UiScalePolicy.uiScaleFactor(settings.effectiveUiScalePercent())
    val textScaleFactor = dev.wystore.settings.UiScalePolicy.textScaleFactor(settings.effectiveTextScalePercent())
    val uiDensity = remember(currentDensity, systemDensity, uiScaleFactor, textScaleFactor, scaleAlreadyApplied) {
        if (scaleAlreadyApplied) {
            currentDensity
        } else if (uiScaleFactor == 1f && textScaleFactor == 1f) {
            systemDensity
        } else {
            UiDensity(systemDensity, uiScaleFactor, textScaleFactor)
        }
    }
    val configuration = LocalConfiguration.current
    val compact = dev.wystore.ui.components.LayoutDensityPolicy.isCompact(
        choice = settings.layoutDensity,
        widthDp = configuration.screenWidthDp.toFloat(),
        fontScale = configuration.fontScale,
        tv = tv,
        uiScaleFactor = uiScaleFactor,
        textScaleFactor = textScaleFactor
    )
    val hub = !useDynamic
    val backgroundTokens = remember(colorScheme.surface, colorScheme.primary, isDark, hub) {
        WyStoreBackgroundTokens.resolve(
            surface = colorScheme.surface,
            accent = colorScheme.primary,
            isDark = isDark,
            hubStyle = hub
        )
    }
    val rippleConfiguration = remember(isDark) {
        dev.wystore.ui.components.wyRippleConfiguration(isDark = isDark)
    }
    val tactileIndication = remember(isDark) {
        dev.wystore.ui.components.wyTactileIndication(isDark = isDark)
    }
    CompositionLocalProvider(
        LocalHubStyle provides hub,
        LocalWyStoreBackground provides backgroundTokens,
        dev.wystore.ui.components.LocalCompactLayout provides compact,
        LocalSystemDensity provides systemDensity,
        LocalUiScaleApplied provides true,
        androidx.compose.ui.platform.LocalDensity provides uiDensity,
        // Small mode must not shrink physical touch targets below Android's 48dp minimum.
        androidx.compose.material3.LocalMinimumInteractiveComponentSize provides
            androidx.compose.ui.unit.Dp(maxOf(48f, 48f / uiScaleFactor))
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = WyStoreShapes,
            typography = typography
        ) {
            CompositionLocalProvider(
                LocalIndication provides tactileIndication,
                LocalRippleConfiguration provides rippleConfiguration,
                content = content
            )
        }
    }
}

/**
 * Whether the Wy Hub palette is on, for the few parts drawn differently in it: cards and the
 * navigation bar get its hairline, and the bar marks the open tab in the accent. A Material You
 * palette has no such hairline - its outline tone is opaque and would box every card in grey.
 */
val LocalHubStyle = staticCompositionLocalOf { false }

/** Unscaled system [androidx.compose.ui.unit.Density] captured before [WyStoreTheme] applies UI scaling. */
val LocalSystemDensity = staticCompositionLocalOf<androidx.compose.ui.unit.Density?> { null }

private val LocalUiScaleApplied = staticCompositionLocalOf { false }

private val DEFAULT_LIGHT_NAV_SCRIM = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DEFAULT_DARK_NAV_SCRIM = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * Synchronizes edge-to-edge status and navigation bar scrims and icon polarity with the in-app
 * [isDark] state instead of the system `uiMode`. Using `SystemBarStyle.auto(..., detectDarkMode)`
 * preserves transparent gesture navigation on API 29-34 while updating the 3-button scrim on API 28.
 */
internal fun applyEdgeToEdge(activity: ComponentActivity, isDark: Boolean) {
    activity.enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(
            lightScrim = android.graphics.Color.TRANSPARENT,
            darkScrim = android.graphics.Color.TRANSPARENT,
            detectDarkMode = { isDark }
        ),
        navigationBarStyle = SystemBarStyle.auto(
            lightScrim = DEFAULT_LIGHT_NAV_SCRIM,
            darkScrim = DEFAULT_DARK_NAV_SCRIM,
            detectDarkMode = { isDark }
        )
    )
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
