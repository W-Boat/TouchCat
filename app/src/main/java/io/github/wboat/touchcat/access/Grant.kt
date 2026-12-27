package io.github.wboat.touchcat.access

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal enum class Route { ROOT, SHIZUKU }

internal enum class Grant(val code: Int) {
    CHECK(0), OVERLAY(1), NOTIFICATIONS(2);

    // No caller-supplied package, permission name, shell text or profile. Android assigns each
    // profile a separate 100000-UID range, including work profiles and secondary users.
    fun command(callerUid: Int, sdk: Int): List<String>? {
        if (callerUid < 0) return null
        val user = (callerUid / 100_000).toString()
        val app = "io.github.wboat.touchcat"
        return when (this) {
            CHECK -> emptyList()
            OVERLAY -> listOf("/system/bin/cmd", "appops", "set", "--user", user, app,
                "SYSTEM_ALERT_WINDOW", "allow")
            NOTIFICATIONS -> if (sdk >= 33) listOf("/system/bin/cmd", "package", "grant", "--user",
                user, app, "android.permission.POST_NOTIFICATIONS") else null
        }
    }

    fun asRoot(callerUid: Int, sdk: Int): List<String>? {
        val args = command(callerUid, sdk) ?: return null
        val identity = "[ \"$(/system/bin/id -u)\" = 0 ] || exit 77"
        val operation = if (args.isEmpty()) "" else "\nexec " + args.joinToString(" ")
        return listOf("su", "-c", identity + operation)
    }
}

internal object Exit {
    const val SUCCESS = 0
    const val UNAVAILABLE = -1
    const val TIMEOUT = -2
    const val UNSUPPORTED = -3
    const val DISCONNECTED = -4
    const val DENIED = -5
}

// The command is one-shot. Keep no interactive shell or privileged process after a request.
internal fun runOnce(args: List<String>?, seconds: Long): Int {
    if (args == null) return Exit.UNSUPPORTED
    if (args.isEmpty()) return Exit.SUCCESS
    val process = try {
        ProcessBuilder(args).redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
    } catch (_: IOException) {
        return Exit.UNAVAILABLE
    } catch (_: SecurityException) {
        return Exit.DENIED
    }
    return try {
        process.outputStream.close()
        if (process.waitFor(seconds, TimeUnit.SECONDS)) process.exitValue() else Exit.TIMEOUT
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        Exit.TIMEOUT
    } catch (_: IOException) {
        Exit.UNAVAILABLE
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
}
