package io.github.wboat.touchcat.engine

import android.graphics.Bitmap
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.PetStyle

/** Calls for one handle are serialized by its owner. All coordinates are in dp. */
internal object NativeCat {
    const val FRAME_FLOATS = 17

    init {
        System.loadLibrary("touchcat")
    }

    external fun create(width: Float, height: Float): Long
    external fun destroy(handle: Long)
    external fun setPhoto(handle: Long, bytes: ByteArray?)
    external fun configure(handle: Long, coat: Int, size: Float, toy: Int, funEnabled: Boolean, reactions: Int)
    external fun customize(handle: Long, style: IntArray, proportions: FloatArray, motion: FloatArray,
        play: IntArray, lowPower: Boolean, indirect: Boolean)
    external fun call(handle: Long)
    private external fun customizeGuest(handle: Long, index: Int, style: IntArray?, proportions: FloatArray?, photo: ByteArray?)
    external fun guest(handle: Long, coat: Int, clip: Int, phase: Float, yaw: Float, target: Bitmap,
        index: Int, arrival: Long, nowMs: Long, x: Float, y: Float, lowPower: Boolean, indirect: Boolean)
    external fun preview(handle: Long, clip: Int, angle: Float, playing: Boolean, seek: Float)

    private fun PetStyle.options() = (gear + colors + listOf(hero, strength, cooldownMs, if (reduceFlash) 1 else 0,
        heroColor, eyeColor, furColor, accentColor, pattern)).toIntArray()
    private fun PetStyle.proportions() = floatArrayOf(eyeScale, earScale, tailScale, headScale, trail)

    fun applyGuest(handle: Long, index: Int, style: PetStyle?, photo: ByteArray?) =
        customizeGuest(handle, index, style?.options(), style?.proportions(), photo)

    fun applySettings(handle: Long, s: CatSettings, restricted: Boolean) {
        configure(handle, s.coat, s.size, s.toy, s.funEnabled, s.reactions)
        customize(handle, s.style.options(), s.style.proportions(), s.motion.encode(), s.play.encode(),
            s.powerSaving || restricted, s.follow == FollowMode.SCROLL)
    }

    /** Gesture constants match the native Action enum. All timestamps use uptime. */
    external fun input(handle: Long, action: Int, x: Float, y: Float, timeMs: Long)

    /**
     * Writes premultiplied ARGB_8888 sprites and FRAME_FLOATS floats. Slots 0..3 hold the cat and toy
     * origins, 4 is toy alpha, 5 the motion tier, 6 the toy-in-front flag. Slots 7..10 are
     * the half-open hit bounds inside the cat sprite. 11 is a one-shot sound cue, 12 the
     * cat extent in dp, 13 the clip playback position, 14 the active native clip ID,
     * 15 the toy extent in dp and 16 whether the toy is anchored to the live pointer.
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
