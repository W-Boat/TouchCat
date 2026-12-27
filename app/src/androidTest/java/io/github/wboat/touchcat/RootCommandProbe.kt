package io.github.wboat.touchcat

import android.os.Build
import android.os.Process
import io.github.wboat.touchcat.access.Grant
import io.github.wboat.touchcat.access.runOnce

/** Runs only in the disposable AOSP test image, outside the application. No su manager is emulated. */
object RootCommandProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        check(Build.HARDWARE.startsWith("ranchu") && Build.TYPE == "userdebug")
        val uid = Process.myUid()
        check(uid == 0 || uid == 2000)
        for (grant in Grant.entries) {
            // Exercise the exact shell payload that a root manager would execute after approval.
            val command = checkNotNull(grant.asRoot(uid, Build.VERSION.SDK_INT))
            check(command.take(2) == listOf("su", "-c"))
            val status = runOnce(listOf("/system/bin/sh", "-c", command.last()), 10)
            println("Root permission probe uid=$uid operation=$grant exit=$status")
            check(status == if (uid == 0) 0 else 77)
        }
    }
}
