package io.github.wboat.touchcat.engine

import io.github.wboat.touchcat.COAT_COUNT
import io.github.wboat.touchcat.FriendLook
import io.github.wboat.touchcat.MAX_FRIENDS
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.VisitSettings
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** A visit is local to one visible surface. Guests never own a service, timer or input window. */
internal class Visits(private val width: Float, private val height: Float, private val random: Random = Random.Default,
    initialRequest: Long = 0L) {
    internal class Guest(var coat: Int, val arrival: Long, val caller: Int, var look: FriendLook?) {
        var x = 0f
        var y = 0f
        var yaw = 0f
        var phase = 0f
        var size = 0f
        var opacity = 0f
        var clip = RUN
        var clipSince = 0L
        var leaveAt = Long.MAX_VALUE
        val departing get() = leaveAt != Long.MAX_VALUE
        var calling = 0L
        var answered = false
        var relayed = false
        var tucked = false
        var moving = false
        var speed = 0f
        var lastStep = 0L
        var lastRun = 0L
    }

    val guests = ArrayList<Guest>(MAX_FRIENDS)
    var hostCalls = false
        private set
    var reply = -1
        private set
    private var command = initialRequest
    private var host = -1
    private var last = 0L
    private var nextVisit = 0L
    private var lastCall = -10000L
    private var fullReplyAt = Long.MAX_VALUE
    private var wasCalled = false
    private var social = false
    private var groupStart = 0L
    private var newest = 0L
    private var stayed = false

    fun reset(request: Long = 0L) {
        if (abs(request) > abs(command)) command = request
        guests.clear()
        fullReplyAt = Long.MAX_VALUE
        hostCalls = false
        reply = -1
        wasCalled = false
        social = false
        stayed = false
        host = -1
    }

    // The active guests form a prefix. Each tap starts a separate exit, even between frames.
    fun sendOneHome(now: Long) {
        val index = guests.indexOfLast { !it.departing }
        if (index < 0) return
        val guest = guests[index]
        if (guest.opacity == 0f) guests.removeAt(index) else guest.leaveAt = now
        // A previous caller must not immediately refill the place just freed by the user.
        for (other in guests) other.relayed = true
        nextVisit = now + 65_000L
        fullReplyAt = Long.MAX_VALUE
        lastCall = now - 1000L
    }

    private fun randomCoat(opts: VisitSettings, slot: Int): Int {
        // Reserve later choices too. Only explicitly chosen friends can share a family.
        val taken = mutableSetOf(family(host))
        for (i in 0 until opts.limit) {
            if (i == slot) continue
            val id = opts.friends[i]?.coat ?: guests.getOrNull(i)?.coat ?: continue
            taken += family(id)
        }
        return (0 until COAT_COUNT).filter { family(it) !in taken }.groupBy(::family).values.random(random).random(random)
    }

    private fun invite(now: Long, opts: VisitSettings, caller: Int) {
        if (guests.size >= opts.limit || now - lastCall < 950L) return
        val look = opts.friends[guests.size]
        val id = look?.coat ?: randomCoat(opts, guests.size)
        // A guest may invite once, never recurse in a tick.
        if (guests.isEmpty()) groupStart = now
        newest = now
        lastCall = now
        guests.add(Guest(id, now + 480L, caller, look))
    }

    fun tick(now: Long, coat: Int, opts: VisitSettings, request: Long, hostX: Float, hostY: Float,
        scale: Float, idle: Boolean, called: Boolean, toyX: Float? = null, toyY: Float? = null) {
        hostCalls = false
        reply = -1
        val requestTime = abs(request)
        val fresh = requestTime > abs(command)
        if (opts.mode == VisitMode.OFF) {
            reset(request)
            return
        }
        if (host != coat) {
            reset()
            host = coat
            lastCall = now - 10000L
            nextVisit = 0L
        }
        if (!social && opts.mode == VisitMode.SOCIAL) nextVisit = maxOf(nextVisit, now + 18_000L)
        social = opts.mode == VisitMode.SOCIAL
        val newCall = called && !wasCalled
        wasCalled = called
        val dt = ((now - last).coerceIn(0L, 160L) * .001f)
        last = now
        while (guests.isNotEmpty()) {
            val tail = guests.last()
            if (guests.size <= opts.limit && (!tail.departing || now - tail.leaveAt < 920L)) break
            guests.removeAt(guests.lastIndex)
        }
        // Change just the edited visitor, preserving its pose, arrival and invitation timers.
        for (i in guests.indices) {
            val g = guests[i]
            val look = opts.friends[i]
            if (!g.departing && g.look != look) {
                g.look = look
                g.coat = look?.coat ?: randomCoat(opts, i)
            }
        }
        // Choreographer supplies the *start* of the frame. The tap may be a few ms newer.
        // Clearing the setting or switching modes must not rearm an older tap.
        val explicit = fresh && now - requestTime in 0L..2000L
        if (fresh && requestTime <= now) command = request
        val leave = explicit && request < 0L
        val manual = explicit && request > 0L
        if (stayed && !opts.stay) newest = now
        stayed = opts.stay
        if (leave || (!opts.stay && guests.isNotEmpty() && now - newest >= 32_000L)) {
            if (guests.firstOrNull()?.departing != true) {
                nextVisit = now + 65_000L
                fullReplyAt = Long.MAX_VALUE
                for (g in guests) if (!g.departing) g.leaveAt = now
            }
        }
        if (manual && guests.lastOrNull()?.departing == true) {
            while (guests.lastOrNull()?.departing == true) guests.removeAt(guests.lastIndex)
            lastCall = now - 1000L
        }
        // Deliver before accepting another request, even after a long frame. Other guests wait their turn.
        if (guests.isNotEmpty() && now >= fullReplyAt) {
            val first = guests.first()
            first.answered = true
            first.calling = now
            reply = first.coat
            fullReplyAt = Long.MAX_VALUE
        }
        val natural = social && guests.size < opts.limit && now >= nextVisit - 18_000L && ((newCall && now - lastCall > 3_000L) ||
            (idle && guests.isEmpty() && now >= nextVisit))
        if (!leave && (manual || natural) && now - lastCall >= 950L) {
            hostCalls = !called
            if (guests.size < opts.limit) invite(now, opts, -1)
            else {
                // At capacity an explicit call gets an answer, without spawning a fifth guest.
                lastCall = now
                fullReplyAt = now + 400L
            }
        }
        if (guests.isEmpty()) return
        val base = min(142f * scale, min(width * .55f, height * .94f))
        val pad = base * .24f
        val distance = min(base * .66f, width * .27f)
        val middle = hostX.coerceIn(pad + distance, width - pad - distance)
        val gap = base * .56f
        val active = guests.indexOfLast { !it.departing } + 1
        var relay = -1
        for (i in guests.indices) {
            val g = guests[i]
            val departing = g.departing
            val age = now - g.arrival
            if (age < 0) continue
            // A pending manual reply from the same guest doubles as its arrival greeting.
            val awaitingCall = i == 0 && fullReplyAt != Long.MAX_VALUE
            if (!g.answered && !awaitingCall && age > 820L && !departing && reply < 0) {
                g.answered = true
                g.calling = now
                reply = g.coat
            }
            if (!departing && opts.relay && !g.relayed && reply < 0 && age >= 4200L && now - lastCall > 3600L &&
                i == guests.lastIndex && guests.size < opts.limit) {
                g.calling = now
                g.relayed = true
                reply = g.coat
                relay = i
            }
            val secondRow = i >= 2
            val join = (age / 280f).coerceIn(0f, 1f)
            g.opacity = if (departing) min(g.opacity, 1f - ((now - g.leaveAt) / 900f).coerceIn(0f, 1f)) else join
            g.size = base * (if (secondRow) .85f else 1f)
            val chasing = !departing && toyX != null && toyY != null && i == ((now - groupStart) / 2400L % active).toInt()
            val side = if (i % 2 == 0) -1f else 1f
            // Layout is relative to the host, never another guest's moving feet. At a wall,
            // spread the near column vertically. Only a blocked corner needs the middle slot.
            var x = middle + side * distance
            val spread = (distance - abs(x - hostX)).coerceAtLeast(0f) * .72f
            val top = hostY - base * .22f
            var y = if (secondRow) (top + gap + spread).coerceIn(pad + gap, height - pad)
                else (top - spread).coerceIn(pad, height - pad - gap)
            if (departing) {
                x = if (g.x < width * .5f) -base else width + base
                y = g.y
            } else if (chasing) {
                x = toyX.coerceIn(pad, width - pad)
                y = toyY.coerceIn(pad, height - pad)
            } else {
                g.tucked = hypot(x - hostX, y - hostY) < base * (if (g.tucked) .54f else .44f)
                if (g.tucked) x = (hostX + middle - side * distance) * .5f
            }
            if (g.lastStep == 0L) {
                val left = x < width / 2
                // Fade in within a short run of the assigned slot on wide screens.
                val approach = g.size * 1.55f
                g.x = if (left) maxOf(-20f, x - approach) else min(width + 20f, x + approach)
                g.y = y
                g.yaw = if (left) HALF_PI else -HALF_PI
                g.lastStep = now
            }
            g.follow(x, y, hostX, hostY, now, dt, chasing, idle)
        }
        if (relay >= 0) invite(now, opts, relay)
    }

    private fun Guest.follow(tx: Float, ty: Float, hostX: Float, hostY: Float, now: Long, dt: Float,
        chasing: Boolean, idle: Boolean) {
        val dx = tx - x
        val dy = ty - y
        val d = hypot(dx, dy)
        val unit = size / 142f
        // Finish a step before sitting. Ignore minor shifts of a settled target and
        // keep the current gait through a brief pause or reversal.
        val recent = now - lastStep < 180L
        moving = d > unit * (if (moving) .75f else if (recent) 3.5f else 6f)
        val face = when {
            moving && d > 5f * unit -> atan2(dx, dy * 1.8f)
            moving || recent || chasing -> yaw
            else -> atan2(hostX - x, (hostY - y).coerceAtLeast(22f * unit))
        }
        val turn = atan2(sin(face - yaw), cos(face - yaw))
        val limit = 5.5f * dt
        val rotation = if (moving || abs(turn) > .035f) (turn * min(1f, 10f * dt)).coerceIn(-limit, limit) else 0f
        yaw += rotation

        // Turn before reversing. The old direction must not carry the feet backwards
        // through a switchback or make a sleeping guest slide away at a sprint.
        val cruise = maxOf(330f * unit, min(560f, d * 1.45f))
        val aligned = cos(turn).coerceAtLeast(0f)
        speed = if (moving) minOf(speed + 1900f * dt, 10f * d, cruise * aligned) else 0f
        val step = min(d, dt * speed)
        if (moving) {
            x += dx / d * step
            y += dy / d * step
            lastStep = now
            if (d > unit * (if (clip == RUN) 14f else 26f)) lastRun = now
        }
        val callAge = now - calling
        val next = when {
            departing -> RUN
            calling != 0L && callAge in 0L..620L && d < 12f * unit -> CALL
            chasing && d < (if (clip == PAW) 18f else 9f) * unit -> PAW
            now - lastRun < 100L && (clip != WALK || now - clipSince >= 150L) -> RUN
            moving || recent -> WALK
            (idle || clip == SLEEP) && (now - arrival) % 33000L in 15000L..23000L -> SLEEP
            else -> SIT
        }
        if (clip != next) {
            if (next !in WALK..RUN || clip !in WALK..RUN) phase = 0f
            clip = next
            clipSince = now
        }
        // The rig is authored at 160 units, rendered at .84 scale. Bound cadence
        // independently of screen width, including entrance on a large tablet.
        val stride = maxOf(step, abs(rotation) * 12f * unit)
        phase = when (clip) {
            CALL -> callAge / 630f
            RUN -> (phase + min(3.5f * dt, stride / (size * .525f))) % 1f
            WALK -> (phase + min(2.6f * dt, stride / (size * .21f))) % 1f
            PAW -> (phase + dt / .52f) % 1f
            SLEEP -> (phase + dt / 3.6f) % 1f
            else -> (phase + dt / 4f) % 1f
        }
    }

    private companion object {
        const val HALF_PI = 1.5707964f
        fun family(coat: Int) = when (coat) { in 0..9 -> 0; in 10..13 -> 1; else -> coat }
        const val WALK = 1
        const val RUN = 2
        const val SIT = 3
        const val SLEEP = 6
        const val PAW = 10
        const val CALL = 14
    }
}
