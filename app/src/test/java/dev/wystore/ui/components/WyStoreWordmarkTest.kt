package dev.wystore.ui.components

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class WyStoreWordmarkTest {

    private data class Bounds(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float)

    private fun computeBounds(nodes: List<PathNode>): Bounds {
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var curX = 0f
        var curY = 0f

        fun record(x: Float, y: Float) {
            minX = min(minX, x)
            maxX = max(maxX, x)
            minY = min(minY, y)
            maxY = max(maxY, y)
        }

        for (node in nodes) {
            when (node) {
                is PathNode.MoveTo -> {
                    curX = node.x
                    curY = node.y
                    record(curX, curY)
                }
                is PathNode.LineTo -> {
                    curX = node.x
                    curY = node.y
                    record(curX, curY)
                }
                is PathNode.CurveTo -> {
                    // Sample the cubic Bezier to capture exact geometric extrema (e.g. y tail dip).
                    val x0 = curX
                    val y0 = curY
                    for (step in 1..64) {
                        val t = step / 64f
                        val mt = 1f - t
                        val x = mt * mt * mt * x0 +
                            3f * mt * mt * t * node.x1 +
                            3f * mt * t * t * node.x2 +
                            t * t * t * node.x3
                        val y = mt * mt * mt * y0 +
                            3f * mt * mt * t * node.y1 +
                            3f * mt * t * t * node.y2 +
                            t * t * t * node.y3
                        record(x, y)
                    }
                    curX = node.x3
                    curY = node.y3
                }
                is PathNode.Close -> Unit
                else -> error("Unexpected PathNode type in wordmark glyph: $node")
            }
        }
        return Bounds(minX, maxX, minY, maxY)
    }

    @Test
    fun wyPathMatchesExactLauncherIconMark() {
        val expectedMark =
            "M27.05,36.74L35.17,63.42L39.85,63.31L43.98,50.19L48.39,63.53L52.97,63.25L55.25,55.2" +
                "L59.06,62.6C58.1,64.9 56.5,66.5 53.95,66.96C52.6,67.3 51.9,70.8 52.91,71.31" +
                "C56.4,71.6 60.4,70.3 61.6,67.9L72.67,44.64L67.23,44.85L61.57,57.7L56.83,49.92" +
                "L59.06,40.77L54.0,40.77L50.24,53.56L46.32,40.94L41.92,40.72L37.67,53.56" +
                "L32.88,36.85z"
        assertEquals(expectedMark, WyStoreWordmarkSpec.PATH_WY)
    }

    @Test
    fun allSixGlyphsParseAndCloseCleanly() {
        val parsed = WyStoreWordmarkSpec.parsedNodes
        assertEquals(6, parsed.size)
        parsed.forEachIndexed { index, nodes ->
            assertTrue("Glyph $index should not be empty", nodes.isNotEmpty())
            assertTrue("Glyph $index must start with MoveTo", nodes.first() is PathNode.MoveTo)
            assertTrue("Glyph $index must end with Close", nodes.last() is PathNode.Close)
        }
        // "o" and "e" must each have two closed subpaths (outer contour + inner counter).
        assertEquals(2, parsed[3].count { it is PathNode.Close })
        assertEquals(2, parsed[5].count { it is PathNode.Close })
    }

    @Test
    fun allGlyphsFitInsideViewportWithoutClippingAndFlowLeftToRight() {
        val boundsList = WyStoreWordmarkSpec.parsedNodes.map(::computeBounds)
        val viewportRight = WyStoreWordmarkSpec.VIEWPORT_X + WyStoreWordmarkSpec.VIEWPORT_WIDTH
        val viewportBottom = WyStoreWordmarkSpec.VIEWPORT_Y + WyStoreWordmarkSpec.VIEWPORT_HEIGHT

        boundsList.forEachIndexed { index, b ->
            assertTrue("Glyph $index minX ${b.minX} clipped left", b.minX >= WyStoreWordmarkSpec.VIEWPORT_X)
            assertTrue("Glyph $index maxX ${b.maxX} clipped right", b.maxX <= viewportRight)
            assertTrue("Glyph $index minY ${b.minY} clipped top", b.minY >= WyStoreWordmarkSpec.VIEWPORT_Y)
            assertTrue("Glyph $index maxY ${b.maxY} clipped bottom", b.maxY <= viewportBottom)
        }

        // Strict left-to-right ordering with positive horizontal separation between every glyph.
        for (i in 0 until boundsList.lastIndex) {
            assertTrue(
                "Glyph $i maxX (${boundsList[i].maxX}) overlaps glyph ${i + 1} minX (${boundsList[i + 1].minX})",
                boundsList[i].maxX < boundsList[i + 1].minX
            )
        }

        // Word gap between "Wy" and "Store" is wider than any intra-word letter gap.
        val wordGap = boundsList[1].minX - boundsList[0].maxX
        for (i in 1 until boundsList.lastIndex) {
            val letterGap = boundsList[i + 1].minX - boundsList[i].maxX
            assertTrue(
                "Word gap ($wordGap) should exceed intra-word gap $i ($letterGap)",
                wordGap > letterGap
            )
        }
    }

    @Test
    fun verticalMetricsAlignWithMonogramDna() {
        val boundsList = WyStoreWordmarkSpec.parsedNodes.map(::computeBounds)
        val wy = boundsList[0]
        val s = boundsList[1]
        val t = boundsList[2]
        val o = boundsList[3]
        val r = boundsList[4]
        val e = boundsList[5]

        assertEquals(WyStoreWordmarkSpec.CAP_TOP, wy.minY, 0.05f)
        assertEquals(WyStoreWordmarkSpec.DESCENDER_BOTTOM, wy.maxY, 0.05f)

        // Cap-height "S" overshoots cap top and baseline optically (~0.4-0.6 units).
        assertEquals(WyStoreWordmarkSpec.CAP_TOP, s.minY, 0.6f)
        assertEquals(WyStoreWordmarkSpec.BASELINE, s.maxY, 0.6f)

        // Lowercase "o", "r", "e" share x-height and baseline within optical overshoot.
        listOf(o, r, e).forEach { glyph ->
            assertEquals(WyStoreWordmarkSpec.X_HEIGHT_TOP, glyph.minY, 0.6f)
            assertEquals(WyStoreWordmarkSpec.BASELINE, glyph.maxY, 0.6f)
        }
        // "t" rises above x-height without exceeding cap height, and sits on baseline.
        assertTrue(t.minY > WyStoreWordmarkSpec.CAP_TOP && t.minY < WyStoreWordmarkSpec.X_HEIGHT_TOP)
        assertEquals(WyStoreWordmarkSpec.BASELINE, t.maxY, 0.6f)
    }

    @Test
    fun aspectRatioAndWidthScalingAreExact() {
        val ratio = WyStoreWordmarkSpec.ASPECT_RATIO
        assertTrue("Expected horizontal wordmark aspect ratio around 4.16, got $ratio", ratio in 4.0f..4.3f)

        listOf(16.dp, 24.dp, 28.dp, 34.dp).forEach { height ->
            val width = WyStoreWordmarkSpec.widthForHeight(height)
            assertEquals(height.value * ratio, width.value, 0.001f)
            assertTrue(width > height * 4f)
        }
    }
}
