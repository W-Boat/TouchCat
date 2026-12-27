package io.github.wboat.touchcat.access

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrantTest {
    @Test fun fixedCommandsTargetOnlyTheCallingProfile() {
        assertEquals(listOf("/system/bin/cmd", "appops", "set", "--user", "11", "io.github.wboat.touchcat",
            "SYSTEM_ALERT_WINDOW", "allow"), Grant.OVERLAY.command(1_110_432, 35))
        assertEquals(listOf("/system/bin/cmd", "package", "grant", "--user", "0", "io.github.wboat.touchcat",
            "android.permission.POST_NOTIFICATIONS"), Grant.NOTIFICATIONS.command(10_123, 33))
        assertEquals(setOf(0, 1, 2), Grant.entries.map { it.code }.toSet())
    }

    @Test fun unsupportedOperationsNeverLaunchSu() {
        assertNull(Grant.NOTIFICATIONS.asRoot(10123, 32))
        for (grant in Grant.entries) assertNull(grant.command(-1, 37))
        assertEquals(Exit.UNSUPPORTED, runOnce(null, 1))
    }

    @Test fun rootChecksUidBeforeEachOperation() {
        val probe = requireNotNull(Grant.CHECK.asRoot(10_123, 35))
        assertEquals(listOf("su", "-c"), probe.take(2))
        assertEquals("[ \"$(/system/bin/id -u)\" = 0 ] || exit 77", probe.last())
        assertTrue(Grant.CHECK.command(10_123, 35)!!.isEmpty())
        for (grant in listOf(Grant.OVERLAY, Grant.NOTIFICATIONS)) {
            val request = grant.asRoot(10_123, 35)!!.last()
            assertTrue(request.startsWith(probe.last() + "\nexec /system/bin/cmd "))
            assertFalse(request.contains("--user all"))
        }
    }

    @Test fun workerReportsFailureAndCleansUpOnTimeout() {
        assertEquals(Exit.UNAVAILABLE, runOnce(listOf("/missing/TouchCat-test"), 1))
        assertEquals(Exit.SUCCESS, runOnce(listOf("/bin/true"), 1))
        assertEquals(1, runOnce(listOf("/bin/false"), 1))
        assertEquals(Exit.TIMEOUT, runOnce(listOf("/bin/sleep", "3"), 0))
    }
}
