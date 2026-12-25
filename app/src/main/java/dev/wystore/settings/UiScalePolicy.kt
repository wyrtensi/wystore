package dev.wystore.settings

/**
 * Discrete UI and text scaling ranges, legacy enum compatibility, and presets.
 *
 * Kept pure Kotlin (no Android or Compose imports) so policy rules, settings persistence, backup
 * sanitization, and UI controls all share one source of truth.
 */
object UiScalePolicy {
    const val UI_SCALE_MIN_PERCENT = 85
    const val UI_SCALE_MAX_PERCENT = 120
    const val UI_SCALE_STEP = 5
    const val UI_SCALE_DEFAULT = 100

    const val TEXT_SCALE_MIN_PERCENT = 85
    const val TEXT_SCALE_MAX_PERCENT = 125
    const val TEXT_SCALE_STEP = 5
    const val TEXT_SCALE_DEFAULT = 100

    fun normalizeUiScalePercent(raw: Int?, fallback: UiScale): Int {
        val candidate = raw ?: legacyPercent(fallback)
        return snap(candidate, UI_SCALE_MIN_PERCENT, UI_SCALE_MAX_PERCENT, UI_SCALE_STEP)
    }

    fun normalizeTextScalePercent(raw: Int): Int =
        snap(raw, TEXT_SCALE_MIN_PERCENT, TEXT_SCALE_MAX_PERCENT, TEXT_SCALE_STEP)

    fun nearestLegacyScale(percent: Int): UiScale {
        val normalized = normalizeUiScalePercent(percent, UiScale.MEDIUM)
        return when {
            normalized <= 94 -> UiScale.SMALL
            normalized >= 106 -> UiScale.LARGE
            else -> UiScale.MEDIUM
        }
    }

    fun uiScaleFactor(percent: Int): Float =
        normalizeUiScalePercent(percent, UiScale.MEDIUM) / 100f

    fun textScaleFactor(percent: Int): Float =
        normalizeTextScalePercent(percent) / 100f

    fun isDefault(
        uiPercent: Int,
        textPercent: Int,
        density: LayoutDensity,
        ignoreDensity: Boolean = false
    ): Boolean =
        normalizeUiScalePercent(uiPercent, UiScale.MEDIUM) == UI_SCALE_DEFAULT &&
            normalizeTextScalePercent(textPercent) == TEXT_SCALE_DEFAULT &&
            (ignoreDensity || density == LayoutDensity.AUTO)

    fun matchingPreset(
        uiPercent: Int,
        textPercent: Int,
        density: LayoutDensity,
        ignoreDensity: Boolean = false
    ): ScalingPreset? {
        val normalizedUi = normalizeUiScalePercent(uiPercent, UiScale.MEDIUM)
        val normalizedText = normalizeTextScalePercent(textPercent)
        return ScalingPreset.entries.firstOrNull { preset ->
            preset.uiScalePercent == normalizedUi &&
                preset.textScalePercent == normalizedText &&
                (ignoreDensity || preset.layoutDensity == density)
        }
    }

    private fun legacyPercent(scale: UiScale): Int = when (scale) {
        UiScale.SMALL -> 90
        UiScale.MEDIUM -> 100
        UiScale.LARGE -> 110
    }

    private fun snap(value: Int, min: Int, max: Int, step: Int): Int {
        val clamped = value.coerceIn(min, max)
        val offset = clamped - min
        val snapped = min + ((offset + step / 2) / step) * step
        return snapped.coerceIn(min, max)
    }
}

enum class ScalingPreset(
    val uiScalePercent: Int,
    val textScalePercent: Int,
    val layoutDensity: LayoutDensity
) {
    COMPACT(uiScalePercent = 90, textScalePercent = 95, layoutDensity = LayoutDensity.COMPACT),
    STANDARD(uiScalePercent = 100, textScalePercent = 100, layoutDensity = LayoutDensity.AUTO),
    COMFORTABLE(uiScalePercent = 110, textScalePercent = 110, layoutDensity = LayoutDensity.STANDARD)
}
