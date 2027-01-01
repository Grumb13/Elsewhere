package dev.grumb13.hinter.lib

import android.hardware.HardwareBuffer
import android.util.Log
import android.view.Surface
import android.view.SurfaceControl

/** Hybrid panel image queue, see native/panel.rs. Not packaged in Compat. */
internal object RustPanel {
    /** Without the library the panel stays a TextureView. */
    val ready: Boolean by lazy {
        try {
            System.loadLibrary("elsewhere_reader")
            true
        } catch (e: LinkageError) {
            Log.w("NativeLab", "JNI unavailable; panel stays a TextureView", e)
            false
        }
    }

    external fun open(width: Int, height: Int, usage: Long, max: Int): Long
    external fun events(id: Long): Int
    external fun surface(id: Long): Surface?
    /**
     * Fills [out]: [image or 0, buffer, timestamp, fence or -1, 1 when a newer one waits, 1 on error, 1 when the layer
     * has it]; false once closed. Ends the rest.
     */
    external fun next(id: Long, out: LongArray): Boolean
    external fun buffer(id: Long, image: Long): HardwareBuffer?
    /** [address] may go to the layer from now on, or is not used any more. */
    external fun known(id: Long, address: Long, yes: Boolean)
    /**
     * Android 16: pictures go to [layer] without Kotlin from now on, following the finished
     * [image] it shows. False when that is not possible now. [next] gets those that need a look.
     */
    external fun rest(id: Long, layer: SurfaceControl, image: Long, address: Long, made: Long): Boolean
    /** Ends the rest: the newest finished picture, as [next] gives it. False when there is none. */
    external fun wake(id: Long, out: LongArray): Boolean
    /** Moves [ready, made] of each picture shown at rest to [out] (2 * [TIMES]); how many. */
    external fun times(id: Long, out: LongArray): Int
    /** Pictures shown at rest so far. */
    external fun sent(id: Long): Long
    /** Takes [fence] in every case. */
    external fun giveBack(id: Long, image: Long, fence: Int)
    external fun stop(id: Long)
    external fun close(id: Long)
    external fun live(): Int

    const val TIMES = 300 // as in panel.rs
}
