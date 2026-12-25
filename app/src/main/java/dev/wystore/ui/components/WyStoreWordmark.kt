package dev.wystore.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/**
 * Pure geometric specification of the bespoke "Wy Store" vector logotype.
 *
 * All six glyphs live in the launcher icon's exact 108-unit coordinate system:
 * - Cap top: `36.74` (round overshoot `36.30`)
 * - x-height: `44.64` (round overshoot `44.10`)
 * - Baseline: `63.53` (round overshoot `64.05`)
 * - `y` tail bottom: `71.35`
 * - Vertical stem weight: `~5.1` units; horizontal bar weight: `~4.4` units
 *
 * Keeping the SVG path strings and parsed [PathNode] lists separate from Android [Path] allocation
 * lets JVM unit tests verify path invariants without touching native Android graphics classes.
 */
object WyStoreWordmarkSpec {
    const val CONTENT_DESCRIPTION = "Wy Store"

    const val CAP_TOP = 36.74f
    const val X_HEIGHT_TOP = 44.64f
    const val BASELINE = 63.53f
    const val DESCENDER_BOTTOM = 71.35f

    const val VIEWPORT_X = 27.05f
    const val VIEWPORT_Y = 36.25f
    const val VIEWPORT_WIDTH = 146.45f
    const val VIEWPORT_HEIGHT = 35.20f

    const val ASPECT_RATIO = VIEWPORT_WIDTH / VIEWPORT_HEIGHT

    /** Exact launcher icon monogram path for "Wy" (res/drawable/ic_wy_store_foreground.xml). */
    const val PATH_WY =
        "M27.05,36.74L35.17,63.42L39.85,63.31L43.98,50.19L48.39,63.53L52.97,63.25L55.25,55.2" +
            "L59.06,62.6C58.1,64.9 56.5,66.5 53.95,66.96C52.6,67.3 51.9,70.8 52.91,71.31" +
            "C56.4,71.6 60.4,70.3 61.6,67.9L72.67,44.64L67.23,44.85L61.57,57.7L56.83,49.92" +
            "L59.06,40.77L54.0,40.77L50.24,53.56L46.32,40.94L41.92,40.72L37.67,53.56" +
            "L32.88,36.85z"

    /** Geometric grotesque "S" with smooth continuous spine and angled flat-cut terminals. */
    const val PATH_S =
        "M100.2,43.0C99.3,38.45 95.85,36.3 91.3,36.3C86.05,36.3 82.55,39.3 82.55,43.9" +
            "C82.55,48.35 85.45,50.5 91.15,51.7C95.35,52.6 96.45,53.75 96.45,55.9" +
            "C96.45,58.3 94.55,59.75 91.55,59.75C88.5,59.75 86.7,58.35 86.25,55.7" +
            "L81.5,56.55C82.25,61.55 85.85,64.05 91.6,64.05C97.45,64.05 101.4,60.75 101.4,55.65" +
            "C101.4,51.1 98.45,48.75 92.55,47.5C88.55,46.65 87.45,45.55 87.45,43.65" +
            "C87.45,41.65 89.1,40.55 91.45,40.55C93.85,40.55 95.2,41.65 95.6,43.9Z"

    /** Geometric "t" with x-height crossbar and sweeping bottom-right curve echoing "y". */
    const val PATH_T =
        "M106.7,39.1L111.8,39.1L111.8,44.64L115.75,44.64L115.75,48.7L111.8,48.7" +
            "L111.8,56.75C111.8,58.95 112.85,59.85 115.0,59.55L116.25,59.35L116.75,63.35" +
            "C115.35,63.85 113.9,64.05 112.55,64.05C108.3,64.05 106.7,61.9 106.7,57.45" +
            "L106.7,48.7L103.55,48.7L103.55,44.64L106.7,44.64Z"

    /** Superellipse "o" with opposite-winding counter so NonZero and EvenOdd both punch cleanly. */
    const val PATH_O =
        "M128.05,44.1C133.45,44.1 137.6,48.44 137.6,54.08C137.6,59.71 133.45,64.05 128.05,64.05" +
            "C122.65,64.05 118.5,59.71 118.5,54.08C118.5,48.44 122.65,44.1 128.05,44.1Z" +
            "M128.05,48.5C125.56,48.5 123.6,50.95 123.6,54.08C123.6,57.2 125.56,59.65 128.05,59.65" +
            "C130.54,59.65 132.5,57.2 132.5,54.08C132.5,50.95 130.54,48.5 128.05,48.5Z"

    /** Geometric "r" with clean vertical stem and angled slash terminal echoing "y". */
    const val PATH_R =
        "M141.0,44.64L146.1,44.64L146.1,47.8C147.1,45.45 148.9,44.15 151.35,44.15" +
            "C152.0,44.15 152.55,44.23 153.1,44.4L152.0,49.0C151.45,48.85 150.9,48.78 150.3,48.78" +
            "C147.5,48.78 146.1,50.55 146.1,53.95L146.1,63.53L141.0,63.53Z"

    /** Superellipse "e" matched to "o", open lower aperture, and angled flat-cut lower terminal. */
    const val PATH_E =
        "M159.45,55.95L173.35,55.95C173.45,55.25 173.45,54.65 173.45,54.08" +
            "C173.45,48.44 169.32,44.1 163.95,44.1C158.58,44.1 154.45,48.44 154.45,54.08" +
            "C154.45,59.71 158.58,64.05 164.2,64.05C168.4,64.05 171.4,62.35 172.7,59.5" +
            "L168.3,57.75C167.45,59.15 166.05,59.85 164.25,59.85C161.2,59.85 159.65,58.4 159.45,55.95Z" +
            "M159.45,52.35C159.65,49.8 161.3,48.35 163.95,48.35C166.6,48.35 168.25,49.8 168.45,52.35Z"

    val GLYPH_PATHS: List<String> = listOf(PATH_WY, PATH_S, PATH_T, PATH_O, PATH_R, PATH_E)

    val parsedNodes: List<List<PathNode>> by lazy {
        GLYPH_PATHS.map { pathData ->
            PathParser().parsePathString(pathData).toNodes()
        }
    }

    fun widthForHeight(height: Dp): Dp = height * ASPECT_RATIO
}

private object WyStoreWordmarkCache {
    val paths: List<Path> by lazy {
        WyStoreWordmarkSpec.GLYPH_PATHS.map { pathData ->
            PathParser().parsePathString(pathData).toPath().apply {
                fillType = PathFillType.NonZero
            }
        }
    }
}

/**
 * Crisp bespoke vector logotype for "Wy Store", drawn directly on [Canvas] from pre-parsed paths.
 *
 * Exposes [contentDescription] via Compose semantics so TalkBack and UI dumps read "Wy Store".
 */
@Composable
fun WyStoreWordmark(
    height: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = WyStoreWordmarkSpec.CONTENT_DESCRIPTION
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .then(semanticsModifier)
            .size(width = WyStoreWordmarkSpec.widthForHeight(height), height = height)
    ) {
        val scaleX = size.width / WyStoreWordmarkSpec.VIEWPORT_WIDTH
        val scaleY = size.height / WyStoreWordmarkSpec.VIEWPORT_HEIGHT
        withTransform({
            scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
            translate(
                left = -WyStoreWordmarkSpec.VIEWPORT_X,
                top = -WyStoreWordmarkSpec.VIEWPORT_Y
            )
        }) {
            WyStoreWordmarkCache.paths.forEach { glyphPath ->
                drawPath(path = glyphPath, color = color)
            }
        }
    }
}
