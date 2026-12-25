package dev.wystore.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import dev.wystore.settings.LayoutDensity

object LayoutDensityPolicy {
    const val AUTO_COMPACT_WIDTH_DP = 420f

    fun effectiveWidthDp(widthDp: Float, uiScaleFactor: Float = 1f): Float =
        widthDp / uiScaleFactor.coerceAtLeast(0.01f)

    fun isCompact(
        choice: LayoutDensity,
        widthDp: Float,
        fontScale: Float,
        tv: Boolean,
        uiScaleFactor: Float = 1f,
        textScaleFactor: Float = 1f
    ): Boolean = !tv && when (choice) {
        LayoutDensity.AUTO -> {
            val effectiveWidth = effectiveWidthDp(widthDp, uiScaleFactor)
            val effectiveFontScale = (fontScale * textScaleFactor).coerceAtLeast(1f)
            effectiveWidth / effectiveFontScale < AUTO_COMPACT_WIDTH_DP
        }
        LayoutDensity.STANDARD -> false
        LayoutDensity.COMPACT -> true
    }
}

val LocalCompactLayout = staticCompositionLocalOf { false }
