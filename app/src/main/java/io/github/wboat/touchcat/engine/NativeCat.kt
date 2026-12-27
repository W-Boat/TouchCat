package io.github.wboat.touchcat.engine

import android.graphics.Bitmap

/** Calls for one handle are serialized by its owner. All coordinates are in dp. */
internal object NativeCat {
    init {
        System.loadLibrary("touchcat")
    }

    external fun create(width: Float, height: Float): Long
    external fun destroy(handle: Long)
    external fun configure(handle: Long, coat: Int, size: Int, toy: Int, funEnabled: Boolean)

    /** Actions 0..4 are move, tap, begin yarn, release, cancel. Both timestamps use uptime. */
    external fun input(handle: Long, action: Int, x: Float, y: Float, timeMs: Long)

    /**
     * Writes premultiplied ARGB_8888 sprites and 12 floats. Slots 0..3 hold the cat and toy
     * origins, 4 is toy alpha, 5 the motion tier, 6 the toy-in-front flag. Slots 7..10 are
     * the half-open hit bounds inside the cat sprite. Slot 11 is reserved.
     * When toy alpha is zero its bitmap may still contain pixels from a previous frame.
     */
    external fun frame(
        handle: Long,
        nowMs: Long,
        dtSeconds: Float,
        cat: Bitmap,
        toy: Bitmap,
        info: FloatArray,
    )
}
