package io.github.wboat.touchcat.access

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

internal enum class Connection { OFFLINE, OUTDATED, ASK, ADB, ROOT, OTHER }

internal object ShizukuAccess {
    private val nextRequest = AtomicInteger(100)

    fun connection(): Connection = try {
        when {
            !Shizuku.pingBinder() -> Connection.OFFLINE
            Shizuku.isPreV11() || Shizuku.getVersion() < 13 -> Connection.OUTDATED
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Connection.ASK
            else -> when (Shizuku.getUid()) {
                0 -> Connection.ROOT
                2000 -> Connection.ADB
                else -> Connection.OTHER
            }
        }
    } catch (_: RuntimeException) {
        Connection.OFFLINE
    }

    suspend fun run(context: Context, grant: Grant): Int {
        val binder = Shizuku.getBinder() ?: return Exit.DISCONNECTED
        val disconnected = CompletableDeferred<Int>()
        val dead = Shizuku.OnBinderDeadListener { disconnected.complete(Exit.DISCONNECTED) }
        Shizuku.addBinderDeadListener(dead)
        try {
            when (connection()) {
                Connection.OFFLINE -> return Exit.DISCONNECTED
                Connection.OUTDATED, Connection.OTHER -> return Exit.UNSUPPORTED
                Connection.ASK -> {
                    val code = nextRequest.getAndIncrement()
                    val answer = CompletableDeferred<Int>()
                    val listener = Shizuku.OnRequestPermissionResultListener { request, result ->
                        if (request == code) answer.complete(
                            if (result == PackageManager.PERMISSION_GRANTED) Exit.SUCCESS else Exit.DENIED,
                        )
                    }
                    Shizuku.addRequestPermissionResultListener(listener)
                    try {
                        Shizuku.requestPermission(code)
                        val result = withTimeoutOrNull(45_000L) {
                            kotlinx.coroutines.selects.select<Int> {
                                answer.onAwait { it }
                                disconnected.onAwait { it }
                            }
                        } ?: return Exit.TIMEOUT
                        if (result != Exit.SUCCESS) return result
                    } finally {
                        Shizuku.removeRequestPermissionResultListener(listener)
                    }
                }
                else -> Unit
            }
            if (binder !== Shizuku.getBinder() || disconnected.isCompleted) return Exit.DISCONNECTED
            if (connection() !in setOf(Connection.ROOT, Connection.ADB)) return Exit.DENIED
            val service = CompletableDeferred<ITouchCatAccess>()
            val args = Shizuku.UserServiceArgs(ComponentName(context, TouchCatAccess::class.java))
                .daemon(false).processNameSuffix("permission").version(2)
            val callback = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, remote: IBinder) {
                    service.complete(ITouchCatAccess.Stub.asInterface(remote))
                }

                override fun onServiceDisconnected(name: ComponentName) {
                    disconnected.complete(Exit.DISCONNECTED)
                }
            }
            try {
                Shizuku.bindUserService(args, callback)
                return withTimeoutOrNull(18_000L) {
                    kotlinx.coroutines.selects.select<Int> {
                        disconnected.onAwait { it }
                        service.onAwait { api ->
                            withContext(Dispatchers.IO) {
                                if (disconnected.isCompleted || binder !== Shizuku.getBinder()) Exit.DISCONNECTED
                                else api.applyToTouchCat(grant.code)
                            }
                        }
                    }
                } ?: Exit.TIMEOUT
            } finally {
                if (binder === Shizuku.getBinder()) {
                    runCatching { Shizuku.unbindUserService(args, callback, true) }
                    runCatching { Shizuku.unbindUserService(args, callback, false) }
                }
            }
        } finally {
            Shizuku.removeBinderDeadListener(dead)
        }
    }
}
