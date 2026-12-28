package io.github.wboat.touchcat.overlay.background

/** Horizontal crop anchor: either fixed, or across the wallpaper at the selected desktop page. */
internal fun wallpaperPosition(cropX: Float, page: Float, scroll: Boolean): Float {
    val center = if (cropX.isFinite()) cropX.coerceIn(0f, 1f) else .5f
    if (!scroll || !page.isFinite()) return center
    val p = page.coerceIn(0f, 1f)
    return if (p <= .5f) center * (2f * p) else center + (1f - center) * (2f * p - 1f)
}
