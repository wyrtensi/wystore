package dev.wystore.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The pieces every screen is assembled from.
 *
 * Screens used to write their own titles, radii and empty-state paragraphs inline, so the same
 * element looked slightly different on each of them. These composables are the single definition:
 * they read shapes and colours from the theme and take only their content from the caller, which
 * keeps text resource-driven for translation and for the UI tests that assert on it.
 */

/** Standard gutter between a screen edge and its content. */
val ScreenPadding: Dp = 16.dp

/** Vertical rhythm between two sections of a screen. */
val SectionSpacing: Dp = 20.dp

/**
 * A section title with an optional caption and an optional trailing action.
 *
 * The action is a labelled button rather than a chevron-only affordance so its purpose is
 * announced to a screen reader by the label itself.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            val interactionSource = remember { MutableInteractionSource() }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .wyPressableScale(interactionSource, pressedScale = 0.96f)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = onActionClick
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    // The label next to it already carries the meaning.
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * An app icon that occupies its slot even before the image arrives.
 *
 * Coil draws nothing while a request is in flight or after it fails, which left ragged holes in
 * lists where an icon URL was missing; the tinted tile keeps the row geometry stable.
 */
@Composable
fun AppIcon(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    fallbackPackageName: String? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val primaryModel: Any? = when (model) {
        is String -> model.takeIf { it.isNotBlank() }
        else -> model
    }
    // An app adopted from GitHub or from the device has no catalogue icon, so rows for it used to
    // show an empty tile; the launcher icon of the installed package is the right thing to draw.
    val installedIcon = remember(fallbackPackageName, primaryModel) {
        if (primaryModel != null || fallbackPackageName.isNullOrBlank()) {
            null
        } else {
            dev.wystore.data.InstalledPackageLookup.icon(context.packageManager, fallbackPackageName)
        }
    }
    val resolvedModel = primaryModel ?: installedIcon
    val sizePx = with(density) { size.roundToPx().coerceAtLeast(1) }
    val fallbackBgArgb = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    // AdaptiveIconDrawable.draw() clips to the device launcher mask (typically a circle), leaving
    // visible gaps inside our rounded-square tile. Render its background and foreground layers
    // directly with expanded bounds so the 72dp safe viewport fills the tile edge-to-edge.
    val adaptiveBitmap = remember(resolvedModel, fallbackPackageName, sizePx, fallbackBgArgb) {
        (resolvedModel as? AdaptiveIconDrawable)?.let { adaptive ->
            val cacheKey = if (primaryModel == null && !fallbackPackageName.isNullOrBlank()) {
                AppIconFallbackCache.key(fallbackPackageName, sizePx, fallbackBgArgb)
            } else {
                null
            }
            cacheKey?.let(AppIconFallbackCache::get)
                ?: runCatching { renderFullBleedAdaptiveIcon(adaptive, sizePx, fallbackBgArgb) }
                    .getOrNull()
                    ?.also { rendered -> cacheKey?.let { AppIconFallbackCache.put(it, rendered) } }
        }
    }
    // When a remote URL is cold or fails for an already-installed app, show the installed launcher
    // icon off the main thread instead of leaving a blank tile until Coil finishes.
    val needsRemoteFallback = primaryModel != null &&
        primaryModel !is Drawable &&
        !fallbackPackageName.isNullOrBlank()
    var remoteLoaded by remember(primaryModel) { mutableStateOf(false) }
    var remoteFailed by remember(primaryModel) { mutableStateOf(false) }
    var fallbackBitmap by remember(primaryModel, fallbackPackageName, sizePx, fallbackBgArgb) {
        mutableStateOf<ImageBitmap?>(null)
    }
    LaunchedEffect(
        needsRemoteFallback,
        remoteLoaded,
        remoteFailed,
        primaryModel,
        fallbackPackageName,
        sizePx,
        fallbackBgArgb
    ) {
        if (!needsRemoteFallback || remoteLoaded || fallbackBitmap != null) return@LaunchedEffect
        val pkg = fallbackPackageName ?: return@LaunchedEffect
        // Gate fallback behind a short window on non-error loads so warm Coil memory-cache hits
        // never trigger PackageManager IPC or flash the launcher icon underneath.
        if (!remoteFailed) {
            delay(REMOTE_FALLBACK_DELAY_MS)
            if (remoteLoaded) return@LaunchedEffect
        }
        val cacheKey = AppIconFallbackCache.key(pkg, sizePx, fallbackBgArgb)
        AppIconFallbackCache.get(cacheKey)?.let { cached ->
            fallbackBitmap = cached
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.IO) {
            val drawable = dev.wystore.data.InstalledPackageLookup.icon(context.packageManager, pkg)
                ?: return@withContext null
            renderDrawableSafely(drawable, sizePx, fallbackBgArgb)
        }
        if (rendered != null) {
            AppIconFallbackCache.put(cacheKey, rendered)
            fallbackBitmap = rendered
        }
    }
    val asyncModel = remember(context, resolvedModel, needsRemoteFallback) {
        if (needsRemoteFallback && resolvedModel != null && resolvedModel !is ImageRequest) {
            // Disable crossfade from null so swapping out the fallback behind AsyncImage on
            // success never flashes the background tile.
            ImageRequest.Builder(context)
                .data(resolvedModel)
                .crossfade(false)
                .build()
        } else {
            resolvedModel
        }
    }
    val iconShape = if (size <= 44.dp) RoundedCornerShape(size * 0.27f) else MaterialTheme.shapes.medium
    Box(
        modifier = modifier
            .size(size)
            .clip(iconShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), iconShape)
    ) {
        if (needsRemoteFallback && !remoteLoaded) {
            fallbackBitmap?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        when {
            adaptiveBitmap != null -> Image(
                bitmap = adaptiveBitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            asyncModel != null -> AsyncImage(
                model = asyncModel,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onLoading = {
                    if (needsRemoteFallback) {
                        remoteLoaded = false
                        remoteFailed = false
                    }
                },
                onSuccess = {
                    if (needsRemoteFallback) {
                        remoteLoaded = true
                        remoteFailed = false
                    }
                },
                onError = {
                    if (needsRemoteFallback) {
                        remoteLoaded = false
                        remoteFailed = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private const val REMOTE_FALLBACK_DELAY_MS = 80L
private const val FALLBACK_ICON_CACHE_MAX_KB = 4 * 1024

private object AppIconFallbackCache {
    private val cache = object : LruCache<String, ImageBitmap>(FALLBACK_ICON_CACHE_MAX_KB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            ((value.width.toLong() * value.height.toLong() * 4L) / 1024L).toInt().coerceAtLeast(1)
    }

    fun key(packageName: String, sizePx: Int, fallbackBackgroundArgb: Int): String =
        "$packageName@$sizePx#$fallbackBackgroundArgb"

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun put(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }
}

private suspend fun renderDrawableSafely(
    drawable: Drawable,
    sizePx: Int,
    fallbackBackgroundArgb: Int
): ImageBitmap? {
    if (drawable is BitmapDrawable) {
        val existing = drawable.bitmap
        if (existing != null && !existing.isRecycled) {
            return existing.asImageBitmap()
        }
    }
    val cloned = drawable.constantState?.newDrawable()?.mutate()
    return if (cloned != null) {
        renderDrawableToImageBitmap(cloned, sizePx, fallbackBackgroundArgb, cloneIfPossible = false)
    } else {
        // Avoid mutating a shared uncloneable PackageManager drawable's bounds off the main thread.
        withContext(Dispatchers.Main.immediate) {
            renderDrawableToImageBitmap(drawable, sizePx, fallbackBackgroundArgb, cloneIfPossible = false)
        }
    }
}

private fun renderDrawableToImageBitmap(
    drawable: Drawable,
    sizePx: Int,
    fallbackBackgroundArgb: Int,
    cloneIfPossible: Boolean = true
): ImageBitmap? = runCatching {
    when (drawable) {
        is AdaptiveIconDrawable -> renderFullBleedAdaptiveIcon(
            drawable = drawable,
            sizePx = sizePx,
            fallbackBackgroundArgb = fallbackBackgroundArgb,
            cloneIfPossible = cloneIfPossible
        )
        is BitmapDrawable -> {
            val existing = drawable.bitmap
            if (existing != null && !existing.isRecycled) {
                existing.asImageBitmap()
            } else {
                renderNonAdaptiveDrawable(drawable, sizePx, cloneIfPossible = cloneIfPossible)
            }
        }
        else -> renderNonAdaptiveDrawable(drawable, sizePx, cloneIfPossible = cloneIfPossible)
    }
}.getOrNull()

private fun renderNonAdaptiveDrawable(
    drawable: Drawable,
    sizePx: Int,
    cloneIfPossible: Boolean = true
): ImageBitmap {
    val side = sizePx.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val source = if (cloneIfPossible) {
        drawable.constantState?.newDrawable()?.mutate() ?: drawable
    } else {
        drawable
    }
    drawLayerPreservingBounds(source, canvas, IconLayerBounds(0, 0, side, side))
    return bitmap.asImageBitmap()
}

private fun renderFullBleedAdaptiveIcon(
    drawable: AdaptiveIconDrawable,
    sizePx: Int,
    fallbackBackgroundArgb: Int,
    cloneIfPossible: Boolean = true
): ImageBitmap {
    val side = sizePx.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val bounds = AdaptiveIconBoundsPolicy.fullBleedLayerBounds(
        viewportWidth = side,
        viewportHeight = side,
        extraInsetFraction = AdaptiveIconDrawable.getExtraInsetFraction()
    )
    // Clone when possible and always restore layer bounds so the shared PackageManager drawable
    // is never mutated across rows or screens.
    val source = if (cloneIfPossible) {
        (drawable.constantState?.newDrawable()?.mutate() as? AdaptiveIconDrawable) ?: drawable
    } else {
        drawable
    }
    val background = source.background
    if (background != null) {
        drawLayerPreservingBounds(background, canvas, bounds)
    } else {
        canvas.drawColor(fallbackBackgroundArgb)
    }
    source.foreground?.let { foreground ->
        drawLayerPreservingBounds(foreground, canvas, bounds)
    }
    return bitmap.asImageBitmap()
}

private fun drawLayerPreservingBounds(
    layer: Drawable,
    canvas: Canvas,
    bounds: IconLayerBounds
) {
    val previousBounds = Rect(layer.bounds)
    try {
        layer.setBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
        layer.draw(canvas)
    } finally {
        layer.bounds = previousBounds
    }
}

/**
 * The app card: one radius, one container colour. Used instead of `Card` so a tapped card and a
 * static one cannot drift apart visually.
 */
@Composable
fun WyCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val hub = dev.wystore.ui.theme.LocalHubStyle.current
    val isDark = colors.surface.luminance() < 0.5f
    val shape = MaterialTheme.shapes.large
    val interactionSource = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    Surface(
        modifier = when {
            onClick != null && onLongClick != null ->
                modifier
                    .wyPressableScale(interactionSource, pressedScale = 0.985f)
                    .clip(shape)
                    .combinedClickable(
                        interactionSource = interactionSource,
                        indication = indication,
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
            onClick != null ->
                modifier
                    .wyPressableScale(interactionSource, pressedScale = 0.985f)
                    .clip(shape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = indication,
                        onClick = onClick
                    )
            else -> modifier
        },
        shape = shape,
        color = containerColor,
        // Gentle elevation on light surfaces lets white cards lift softly off the ambient gradient
        // without needing heavy dark outlines.
        shadowElevation = if (!isDark && hub) 1.5.dp else 0.dp,
        // Wy Hub's cards stand off the page by a hairline, not by a lighter fill.
        border = if (hub) BorderStroke(1.dp, colors.outlineVariant) else null,
        content = content
    )
}

/**
 * What a screen shows instead of an empty list: an icon, a one-line explanation of why nothing is
 * here, and, when there is one, the action that fixes it.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        if (actionLabel != null && onActionClick != null) {
            Spacer(Modifier.height(2.dp))
            Button(onClick = onActionClick) { Text(actionLabel) }
        }
    }
}

/** A key/value line for detail pages, so facts line up in a column instead of running as prose. */
@Composable
fun FactRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            modifier = Modifier.width(fontScaledWidth(132.dp)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            overflow = TextOverflow.Ellipsis,
            maxLines = 3
        )
    }
}

/** A hairline that matches the card colours rather than the default divider grey. */
@Composable
fun WyDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}
