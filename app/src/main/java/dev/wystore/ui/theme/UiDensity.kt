package dev.wystore.ui.theme

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import dev.wystore.settings.UiScale

/**
 * Scales layout density and optionally text scale on top of Android's system [Density].
 *
 * When [textScaleFactor] is `1f`, delegates [TextUnit.toDp] and [Dp.toSp] directly to [system] so
 * Android's nonlinear font scaling curve is preserved intact. When [textScaleFactor] differs from
 * `1f`, applies it as a clean multiplier on top of that nonlinear conversion.
 */
class UiDensity(
    private val system: Density,
    private val uiScaleFactor: Float,
    private val textScaleFactor: Float = 1f
) : Density {
    constructor(system: Density, scale: UiScale) : this(system, scale.factor, 1f)

    init {
        require(uiScaleFactor > 0f) { "uiScaleFactor must be positive: $uiScaleFactor" }
        require(textScaleFactor > 0f) { "textScaleFactor must be positive: $textScaleFactor" }
    }

    override val density: Float = system.density * uiScaleFactor
    override val fontScale: Float = system.fontScale * textScaleFactor

    override fun TextUnit.toDp(): Dp = with(system) {
        val base = this@toDp.toDp()
        if (textScaleFactor == 1f) base else base * textScaleFactor
    }

    override fun Dp.toSp(): TextUnit = with(system) {
        if (textScaleFactor == 1f) this@toSp.toSp() else (this@toSp / textScaleFactor).toSp()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UiDensity) return false
        return system == other.system &&
            uiScaleFactor == other.uiScaleFactor &&
            textScaleFactor == other.textScaleFactor
    }

    override fun hashCode(): Int {
        var result = system.hashCode()
        result = 31 * result + uiScaleFactor.hashCode()
        result = 31 * result + textScaleFactor.hashCode()
        return result
    }

    companion object {
        /** Returns the underlying unscaled system [Density] if [density] is already a [UiDensity]. */
        tailrec fun unwrap(density: Density): Density =
            if (density is UiDensity) unwrap(density.system) else density
    }
}
