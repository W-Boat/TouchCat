package io.github.wboat.touchcat.access

import android.os.Binder
import android.os.Build
import android.os.Process
import androidx.annotation.Keep
import kotlin.system.exitProcess

/** Created by Shizuku in a separate, non-daemon process. Never registered as an Android service. */
@Keep
class TouchCatAccess : ITouchCatAccess.Stub() {
    override fun applyToTouchCat(operation: Int): Int {
        val uid = Process.myUid()
        if (uid != 0 && uid != 2000) return Exit.DENIED
        val grant = Grant.entries.firstOrNull { it.code == operation } ?: return Exit.UNSUPPORTED
        val command = grant.command(Binder.getCallingUid(), Build.VERSION.SDK_INT)
        return runOnce(command, 8)
    }

    override fun destroy() {
        exitProcess(0)
    }
}
