package io.github.wboat.touchcat.engine

import io.github.wboat.touchcat.COAT_COUNT
import io.github.wboat.touchcat.FriendLook
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.VisitSettings
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class VisitsTest {
    private val manual = VisitSettings(mode = VisitMode.MANUAL)
    private val visitors = Visits(360f, 500f, Random(13))

    private fun Visits.step(ms: Long, options: VisitSettings = VisitSettings(), request: Long = 0L,
        coat: Int = 10, called: Boolean = false, idle: Boolean = true) =
        tick(ms, coat, options, request, 180f, 240f, 1f, idle, called)

    @Test fun allHostsCanCallAndEachNewcomerCanInviteOnce() {
        for (coat in 0 until COAT_COUNT) {
            val scene = Visits(360f, 500f, Random(coat))
            val responses = mutableSetOf<Int>()
            for (ms in 1000L..26000L step 32) {
                scene.step(ms, VisitSettings(limit = 4), coat = coat, called = ms == 1000L)
                if (scene.reply >= 0) responses.add(scene.reply)
                assertTrue(scene.guests.size <= 4)
            }
            assertEquals(4, scene.guests.size)
            assertEquals(listOf(-1, 0, 1, 2), scene.guests.map { it.caller })
            assertEquals(4, responses.size)
            assertFalse(coat in responses)
            assertTrue(scene.guests.all { it.x in 0f..360f && it.y in 0f..500f && it.opacity == 1f })
        }
    }

    @Test fun manualSkipsAutoAndUsesPreferredThenRespectsLimits() {
        val options = manual.copy(relay = false).withFriend(0, FriendLook(15))
        visitors.step(50, options)
        visitors.step(70000, options, called = true)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(71000, options, 71000)
        assertTrue(visitors.hostCalls)
        assertEquals(15, visitors.guests.single().coat)
        visitors.step(79000, options, 71000)
        assertEquals(1, visitors.guests.size)
        visitors.step(80000, options, 80000)
        visitors.step(90000, options, 90000)
        assertEquals(2, visitors.guests.size)
        visitors.step(92000, options.copy(limit = 1))
        assertEquals(1, visitors.guests.size)
        visitors.step(93000, options.copy(mode = VisitMode.OFF), 93000)
        assertTrue(visitors.guests.isEmpty())
    }

    @Test fun reservedAndMatchingFriendsRetainTheirOwnStylesAndArrivalTimes() {
        val rabbit = FriendLook(14, PetStyle().wear(0, 101))
        val other = FriendLook(14, PetStyle(furColor = 0x177889))
        val group = manual.copy(limit = 4, relay = false).withFriend(1, rabbit).withFriend(2, other).withFriend(3, FriendLook(10))
        for (seed in 0..39) {
            val scene = Visits(360f, 500f, Random(seed))
            for (t in 1000L..4000L step 1000) scene.step(t, group, t)
            assertEquals(group.friends, scene.guests.map { it.look })
            val first = scene.guests.first().coat
            assertFalse(first in 10..14)
            val arrivals = scene.guests.map { it.arrival }
            val edited = group.withFriend(1, other).withFriend(2, FriendLook(16))
            scene.step(5000, edited)
            assertEquals(listOf(first, 14, 16, 10), scene.guests.map { it.coat })
            assertEquals(edited.friends, scene.guests.map { it.look })
            scene.step(5100, edited.withFriend(1, null))
            assertNull(scene.guests[1].look)
            assertEquals(arrivals, scene.guests.map { it.arrival })
            assertEquals(first, scene.guests[0].coat)
            assertFalse(scene.hostCalls)
        }
    }

    @Test fun inputNewerThanVsyncIsConsumedExactlyOnceOnTheNextFrame() {
        visitors.step(1000, manual, 1006)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(1016, manual, 1006)
        assertTrue(visitors.hostCalls)
        visitors.step(2016, manual, 1006)
        assertFalse(visitors.hostCalls)
        assertEquals(1, visitors.guests.size)
    }

    @Test fun idleVisitEndsAndDoesNotLoopOrReplayOnRecreation() {
        visitors.step(1000)
        visitors.step(19100, idle = false)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(19200)
        assertTrue(visitors.hostCalls)
        visitors.step(52000)
        visitors.step(53000)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(55000)
        assertTrue(visitors.guests.isEmpty())
        val recreated = Visits(5f, 5f, initialRequest = 55000)
        recreated.step(55100, manual, 55000)
        assertTrue(recreated.guests.isEmpty())
        recreated.step(55200, manual, 55200)
        recreated.step(57100, manual, 55200)
        assertTrue(recreated.guests.single().x.isFinite())
    }

    @Test fun stayUntilSentHomeAndIsolateOtherSurfaces() {
        val options = VisitSettings(stay = true, limit = 1)
        visitors.step(6000, options, called = true)
        visitors.step(99999, options)
        assertEquals(1, visitors.guests.size)
        val other = Visits(300f, 400f)
        other.step(100000)
        assertTrue(other.guests.isEmpty())
        visitors.step(100001, options, -100001)
        visitors.step(101000, options, -100001)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(101500, options, 80000)
        assertTrue(visitors.guests.isEmpty())
    }

    @Test fun lateArrivalHasTimeToJoinAndAnExplicitDepartureCannotImmediatelyRestart() {
        val v = VisitSettings(relay = false)
        visitors.step(1000, v, 1000)
        visitors.step(32500, v, 32500)
        visitors.step(34500, v)
        assertEquals(2, visitors.guests.size)
        assertTrue(visitors.guests.all { it.leaveAt == Long.MAX_VALUE })
        visitors.step(35200, v, -35200)
        visitors.step(37200, v)
        visitors.step(39000, v, called = true)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(39500, v, 39500)
        assertEquals(1, visitors.guests.size)
    }

    @Test fun turningOffStayDoesNotRemoveAVisibleGroupInTheSameFrame() {
        visitors.step(1000, manual.copy(stay = true), 1000)
        visitors.step(64000, manual)
        assertEquals(Long.MAX_VALUE, visitors.guests.single().leaveAt)
        visitors.step(96100, manual)
        visitors.step(97100, manual)
        assertTrue(visitors.guests.isEmpty())
    }

    @Test fun fullGroupAnswersEachAcceptedManualCallOnceAfter400ms() {
        val v = manual.copy(limit = 1)
        visitors.step(1000, v, 1000)
        val guest = visitors.guests.single()
        visitors.step(2400, v)
        assertEquals(guest.coat, visitors.reply)
        visitors.step(4000, v, 4000)
        assertTrue(visitors.hostCalls)
        assertEquals(-1, visitors.reply)
        visitors.step(4399, v, 4000)
        assertEquals(-1, visitors.reply)
        visitors.step(4400, v, 4000)
        assertEquals(guest.coat, visitors.reply)
        assertEquals(4400L, guest.calling)
        visitors.step(4401, v, 4000)
        assertEquals(-1, visitors.reply)
        visitors.step(4950, v, 4950)
        visitors.step(6000, v, 6000) // A dropped frame must not lose the earlier answer.
        assertEquals(guest.coat, visitors.reply)
        assertTrue(visitors.hostCalls)
        visitors.step(6400, v, 6000)
        assertEquals(guest.coat, visitors.reply)
        visitors.step(6500, v, 6000)
        assertEquals(-1, visitors.reply)
        assertSame(guest, visitors.guests.single())
    }

    @Test fun firstGreetingAndFullCallFromTheSameGuestProduceOnlyOneReply() {
        val v = manual.copy(limit = 1)
        visitors.step(1000, v, 1000)
        visitors.step(1950, v, 1950)
        visitors.step(2349, v, 1950)
        assertEquals(-1, visitors.reply)
        visitors.step(2350, v, 1950)
        assertEquals(visitors.guests.single().coat, visitors.reply)
        visitors.step(2366, v, 1950)
        assertEquals(-1, visitors.reply)
    }

    @Test fun naturalCallNeedsANewEdgeAndNeverCallsBackAtCapacity() {
        val v = VisitSettings(relay = false, stay = true)
        for (ms in 1000L..10000L step 100) visitors.step(ms, v, called = true)
        assertEquals(1, visitors.guests.size)
        visitors.step(10100, v)
        visitors.step(10200, v, called = true)
        assertEquals(2, visitors.guests.size)
        visitors.step(12000, v)
        val lastResponse = visitors.guests.first().calling
        visitors.step(15000, v, called = true)
        assertEquals(lastResponse, visitors.guests.first().calling)
        visitors.step(15400, v)
        assertEquals(-1, visitors.reply)
        visitors.step(15500, v, 15500)
        assertTrue(visitors.hostCalls)
    }

    @Test fun echoedHostCallAndDebouncedRequestsCannotStartAnotherInvitation() {
        val v = VisitSettings(relay = false)
        visitors.step(1000, v, 1000)
        assertTrue(visitors.hostCalls)
        visitors.step(1016, v, 1000, called = true)
        visitors.step(1800, v, 1800)
        visitors.step(2800, v, 1800, called = true)
        assertFalse(visitors.hostCalls)
        assertEquals(1, visitors.guests.size)
        visitors.step(4000, v)
        visitors.step(4016, v, 4016, called = true)
        assertFalse(visitors.hostCalls)
        assertEquals(2, visitors.guests.size)
    }

    @Test fun lateFrameDeliversOneVoiceAtATimeThenRelaysOnlyOnce() {
        val v = manual.copy(limit = 3)
        visitors.step(1000, v, 1000)
        visitors.step(2000, v, 2000)
        val (first, second) = visitors.guests
        visitors.step(8000, v)
        assertEquals(first.coat, visitors.reply)
        assertFalse(second.answered)
        visitors.step(8016, v)
        assertEquals(second.coat, visitors.reply)
        assertFalse(second.relayed)
        visitors.step(8032, v)
        assertEquals(second.coat, visitors.reply)
        assertTrue(second.relayed)
        assertEquals(listOf(-1, -1, 1), visitors.guests.map { it.caller })
        visitors.step(9000, v.copy(limit = 2))
        visitors.step(15000, v)
        assertEquals(-1, visitors.reply)
        assertEquals(2, visitors.guests.size)
    }

    @Test fun fullReplyAndAnotherArrivalAreSerializedAndSendingHomeCancelsPendingReply() {
        val v = manual.copy(relay = false)
        visitors.step(1000, v, 1000)
        visitors.step(2500, v, 2500)
        visitors.step(3500, v, 3500)
        visitors.step(3900, v)
        assertEquals(visitors.guests.first().coat, visitors.reply)
        visitors.step(3916, v)
        assertEquals(visitors.guests.last().coat, visitors.reply)
        visitors.step(3932, v)
        assertEquals(-1, visitors.reply)
        visitors.step(5000, v, 5000)
        visitors.step(5400, v, -5400)
        assertEquals(-1, visitors.reply)
        visitors.step(5500, v, 5500)
        assertEquals(1, visitors.guests.size)
        assertEquals(-1, visitors.reply)
        visitors.step(6000, v)
        assertEquals(-1, visitors.reply)
    }

    @Test fun reopeningAndEnablingSocialStartANewIdleWindowWithoutReplayingCommands() {
        val off = VisitSettings(mode = VisitMode.OFF)
        visitors.step(1000, manual, 1000)
        visitors.step(1100, off, 1000)
        visitors.step(1200, off)
        visitors.step(2200, manual, 1000)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(50000)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(68000)
        assertTrue(visitors.hostCalls)
        visitors.step(70000, off)
        visitors.step(120000)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(138000)
        assertEquals(1, visitors.guests.size)
    }

    @Test fun sendingHomeKeepsCooldownAcrossManualAndSocialModes() {
        visitors.step(1000, request = 1000)
        visitors.step(2000, request = -2000, called = true)
        visitors.step(3000, manual)
        visitors.step(4000, called = true)
        visitors.step(48999)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(49000, called = true)
        assertEquals(1, visitors.guests.size)
    }

    @Test fun turningOffOrChangingHostDropsPendingFullReply() {
        val v = manual.copy(limit = 1)
        for (switchOff in listOf(false, true)) {
            val scene = Visits(360f, 500f, Random(13))
            scene.step(1000, v, 1000)
            scene.step(2400, v)
            scene.step(3000, v, 3000)
            if (switchOff) scene.step(3100, v.copy(mode = VisitMode.OFF))
            val coat = if (switchOff) 10 else 11
            scene.step(3200, v, 3200, coat)
            scene.step(3400, v, 3200, coat)
            assertEquals(-1, scene.reply)
            assertFalse(scene.guests.single().answered)
        }
    }

    @Test fun rapidDismissalsSendNewestFirstWithIndependentExitsAndNoRefill() {
        val opts = VisitSettings(limit = 4, stay = true)
        for (ms in 1000L..4000L step 1000) visitors.step(ms, opts, ms)
        visitors.step(5500, opts)
        val (first, second, third, fourth) = visitors.guests
        visitors.sendOneHome(5600)
        visitors.sendOneHome(5600)
        visitors.sendOneHome(5650)
        visitors.step(5900, opts, called = true)
        assertFalse(first.departing)
        assertEquals(5650L, second.leaveAt)
        assertEquals(5600L, third.leaveAt)
        assertEquals(5600L, fourth.leaveAt)
        assertTrue(fourth.opacity in 0.6f..0.7f)
        assertTrue(second.opacity > fourth.opacity)
        visitors.step(6520, opts)
        assertEquals(listOf(first, second), visitors.guests)
        visitors.step(6570, opts)
        visitors.step(15000, opts, called = true)
        visitors.step(48000, opts)
        assertEquals(listOf(first), visitors.guests)
        visitors.sendOneHome(48001)
        visitors.sendOneHome(48001)
        visitors.tick(48050, 10, opts, 0, 180f, 240f, 1f, true, true, 200f, 200f)
        visitors.step(50000, opts)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(50001, opts, 50001)
        assertEquals(1, visitors.guests.size)
    }

    @Test fun manualInviteDuringAnExitKeepsOlderGuestsAndSendAllStillWorks() {
        val v = manual.copy(stay = true, relay = false)
        visitors.step(1000, v, 1000)
        visitors.step(2000, v, 2000)
        visitors.step(3400, v)
        val (first, last) = visitors.guests
        visitors.sendOneHome(3500)
        visitors.step(3510, v, 3510)
        assertEquals(2, visitors.guests.size)
        assertSame(first, visitors.guests.first())
        assertNotSame(last, visitors.guests.last())
        visitors.step(5000, v)
        visitors.sendOneHome(5010)
        visitors.step(5100, v, -5100)
        assertEquals(5100L, first.leaveAt)
        assertEquals(5010L, visitors.guests.last().leaveAt)
        visitors.step(6100, v, -5100)
        assertTrue(visitors.guests.isEmpty())
    }

    @Test fun removalCancelsPendingArrivalOrFullReplyWithoutAffectingAnotherSurface() {
        val v = manual.copy(stay = true)
        val other = Visits(300f, 400f)
        other.step(1000, v, 1000)
        visitors.step(1000, v, 1000)
        visitors.step(2000, v, 2000)
        visitors.sendOneHome(2010)
        visitors.step(3200, v, 2000)
        assertEquals(1, visitors.guests.size)
        val single = v.copy(limit = 1)
        visitors.step(4000, single, 4000)
        visitors.sendOneHome(4100)
        visitors.step(4400, single, 4000)
        assertEquals(-1, visitors.reply)
        visitors.step(4500, v.copy(mode = VisitMode.OFF))
        visitors.sendOneHome(4600)
        visitors.step(4700, v, 4700, coat = 14)
        assertFalse(visitors.guests.single().departing)
        assertFalse(other.guests.single().departing)
    }

    @Test fun sceneSwitchDiscardsUnrenderedRequestsAndDoesNotRearmOldOnes() {
        visitors.step(1000, manual, 1006)
        visitors.reset(1006)
        visitors.reset()
        visitors.step(1016, manual, 1006, coat = 11)
        assertTrue(visitors.guests.isEmpty())
        visitors.step(1050, manual, 1050, coat = 11)
        assertEquals(1, visitors.guests.size)
    }

    @Test fun aGroupStaysPlantedThroughIdleAnimationSleepAndMinorEdgeNoise() {
        val options = manual.copy(limit = 4, stay = true, relay = false)
        for (hz in listOf(30, 60, 144)) for (hostX in listOf(121f, 480f, 839f)) {
            val scene = Visits(960f, 640f, Random(42))
            val fixed = FloatArray(8)
            val slept = BooleanArray(4)
            for (i in 0..hz * 35) {
                val t = i * 1000L / hz
                val x = if (hostX == 480f) hostX else hostX + sin(t * .025f)
                scene.tick(t + 1000, 0, options, 1000L * (1 + minOf(i / hz, 3)), x, 320f, 1f,
                    idle = i < hz * 26, called = false)
                if (i < hz * 7) continue
                assertEquals(4, scene.guests.size)
                for ((k, g) in scene.guests.withIndex()) {
                    if (i == hz * 7) { fixed[2 * k] = g.x; fixed[2 * k + 1] = g.y }
                    assertEquals(fixed[2 * k], g.x, .001f)
                    assertEquals(fixed[2 * k + 1], g.y, .001f)
                    assertTrue(g.clip == 3 || g.clip == 6)
                    if (g.clip == 6) slept[k] = true
                }
            }
            assertTrue(slept.all { it })
        }
    }

    @Test fun arrivalsAndReversalsBoundStepTurnAndStrideAcrossRefreshRates() {
        for (hz in listOf(24, 60, 144)) {
            val scene = Visits(960f, 640f, Random(42))
            val opts = manual.copy(limit = 2, relay = false)
            var previous = 0L
            var peak = 0f
            for (i in 0..hz * 13) {
                val t = i * 1000L / hz
                val dt = (t - previous) * .001f
                previous = t
                val host = when (t) { in 5000L..6199L -> 810f; in 6200L..7999L -> 85f; else -> 480f }
                val old = scene.guests.map { floatArrayOf(it.x, it.y, it.yaw, it.phase, it.clip.toFloat(), it.opacity) }
                scene.tick(t + 1000, 0, opts, if (i < hz) 1000L else 2000L, host, 300f, 1f, false, false)
                for ((k, g) in scene.guests.withIndex()) {
                    if (k >= old.size || old[k][5] == 0f) continue
                    val p = old[k]
                    val step = hypot(g.x - p[0], g.y - p[1])
                    peak = maxOf(peak, step / dt)
                    assertTrue(step <= 560f * dt + .001f)
                    assertTrue(abs(g.yaw - p[2]) <= 5.5f * dt + .001f)
                    if (g.clip in 1..2 && p[4].toInt() in 1..2) {
                        val delta = g.phase - p[3]
                        val advance = if (delta < 0f) 1f + delta else delta
                        assertTrue("$hz Hz, $t ms, phase ${p[3]} to ${g.phase}", advance <= 3.5f * dt + .001f)
                    }
                }
            }
            assertTrue(peak > 150f)
            val (left, right) = scene.guests
            assertTrue(left.x < 410f && right.x > 550f && left.clip == 3 && right.clip == 3)
        }
    }

    @Test fun cornersKeepDistinctSlotsEvenOnSmallPreviews() {
        val opts = manual.copy(limit = 4, relay = false)
        for ((w, h) in listOf(360f to 216f, 960f to 640f, 320f to 640f)) {
            for (x in listOf(38f, w - 38f)) for (y in listOf(44f, h - 44f)) {
                val scene = Visits(w, h, Random(42))
                for (t in 0L..9000L step 16) {
                    scene.tick(t + 1000, 0, opts, minOf(4L, t / 1000 + 1) * 1000, x, y, 1f, true, false)
                }
                assertEquals(4, scene.guests.size)
                for ((i, g) in scene.guests.withIndex()) {
                    assertTrue(g.x in 0f..w && g.y in 0f..h)
                    assertTrue(hypot(g.x - x, g.y - y) > 55f)
                    for (j in 0 until i) {
                        val other = scene.guests[j]
                        assertTrue(hypot(g.x - other.x, g.y - other.y) > 55f)
                    }
                }
            }
        }
    }

    @Test fun arrivalRunsTowardsTheToyAndRaisesPaws() {
        visitors.step(1000, manual, 1000)
        val motion = mutableSetOf<Int>()
        for (t in 1100L..4900L step 16) {
            visitors.tick(t, 10, manual, 1000, 180f, 240f, 1f, false, false, 80f, 410f)
            motion.add(visitors.guests.single().clip)
        }
        assertTrue(motion.containsAll(listOf(2, 14, 10)))
        assertEquals(410f, visitors.guests.single().y, 1f)
    }
}
