package io.github.wboat.touchcat.engine

import io.github.wboat.touchcat.COAT_COUNT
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
    internal class Guest(val coat: Int, val arrival: Long, val caller: Int) {
        var x = 0f
        var y = 0f
        var yaw = 0f
        var phase = 0f
        var size = 0f
        var opacity = 0f
        var clip = RUN
        var leaveAt = Long.MAX_VALUE
        val departing get() = leaveAt != Long.MAX_VALUE
        var calling = 0L
        var answered = false
        var relayed = false
    }

    val guests = ArrayList<Guest>(4)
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

    private fun invite(now: Long, opts: VisitSettings, caller: Int, hostX: Float, hostY: Float) {
        if (guests.size >= opts.limit || now - lastCall < 950L) return
        val id = if (guests.isEmpty() && opts.preferred in 0 until COAT_COUNT && opts.preferred != host) opts.preferred else {
            // Give cats, dogs and smaller families equal chances, regardless of coat count.
            val available = (0 until COAT_COUNT).filter { c -> family(c) != family(host) && guests.none { family(it.coat) == family(c) } }
            available.groupBy(::family).values.random(random).random(random)
        }
        // A guest may invite once, never recurse in a tick.
        if (guests.isEmpty()) groupStart = now
        newest = now
        lastCall = now
        val visitor = Guest(id, now + 480L, caller)
        val left = if (guests.size % 2 == 0) hostX > width / 2 else hostX <= width / 2
        visitor.x = if (left) -20f else width + 20f
        visitor.y = (hostY + if (guests.size < 2) -28f else 36f).coerceIn(0f, height)
        guests.add(visitor)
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
            if (guests.size < opts.limit) invite(now, opts, -1, hostX, hostY)
            else {
                // At capacity an explicit call gets an answer, without spawning a fifth guest.
                lastCall = now
                fullReplyAt = now + 400L
            }
        }
        if (guests.isEmpty()) return
        val base = min(142f * scale, min(width * .55f, height * .94f))
        val distance = min(base * .62f, width * .27f)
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
            val pad = g.size * .23f
            val time = age * .001f
            val chasing = !departing && toyX != null && toyY != null && i == ((now - groupStart) / 2400L % active).toInt()
            val side = if (i % 2 == 0) -1f else 1f
            // Take turns chasing the toy, gather around the host, then curl up.
            val roaming = !idle || time in 2f..10f || time % 33f in 24f..32f
            val mood = if (roaming) sin(time * 1.35f + i * 1.9f) else 0f
            var x = if (chasing) toyX else hostX + side * distance * (1f + .30f * mood)
            var y = if (chasing) toyY else hostY + base * ((if (secondRow) .35f else -.20f) + .17f * mood)
            // If a wall blocks both spots on one side, move those guests across the host.
            if (!chasing && (x < pad || x > width - pad)) {
                x = hostX - side * distance * (if (secondRow) 1.55f else .84f)
                y += if (hostY < height / 2) base * .32f else -base * .32f
            }
            for (j in 0 until i) {
                val other = guests[j]
                val dx = x - other.x
                val dy = y - other.y
                val d = hypot(dx, dy)
                if (d < base * .39f) {
                    x += (if (dx >= 0) 1 else -1) * (base * .39f - d) * .8f
                    y += (if (dy >= 0) 1 else -1) * (base * .39f - d) * .6f
                }
            }
            x = x.coerceIn(pad, width - pad)
            y = y.coerceIn(pad, height - pad)
            if (departing) {
                x = if (g.x < width * .5f) -base else width + base
                y = g.y
            }
            val dx = x - g.x
            val dy = y - g.y
            val d = hypot(dx, dy)
            val step = min(d, dt * min(12f * d, if (age < 1300L || departing) width * 1.8f else 215f * scale))
            val moving = d > 3f
            if (d > .01f) { g.x += dx / d * step; g.y += dy / d * step }
            val face = if (moving) atan2(dx, dy * 1.8f) else atan2(hostX - g.x, (hostY - g.y).coerceAtLeast(22f))
            val turn = atan2(sin(face - g.yaw), cos(face - g.yaw))
            g.yaw += turn * min(1f, 14f * dt)
            val callAge = now - g.calling
            val clip = when {
                departing -> RUN
                g.calling != 0L && callAge in 0L..620L -> CALL
                chasing && d < 14f -> PAW
                d > 34f -> RUN
                moving -> WALK
                idle && (time % 33f) in 15f..23f -> SLEEP
                else -> SIT
            }
            if (g.clip != clip) { g.clip = clip; g.phase = 0f }
            g.phase = when (clip) {
                CALL -> callAge / 630f
                RUN, WALK -> (g.phase + step / (if (clip == RUN) 64f else 35f) / scale) % 1f
                PAW -> (g.phase + dt * 1.5f) % 1f
                else -> (g.phase + dt * .47f) % 1f
            }
        }
        if (relay >= 0) invite(now, opts, relay, guests[relay].x, guests[relay].y)
    }

    private companion object {
        fun family(coat: Int) = when (coat) { in 0..9 -> 0; in 10..13 -> 1; else -> coat }
        const val WALK = 1
        const val RUN = 2
        const val SIT = 3
        const val SLEEP = 6
        const val PAW = 10
        const val CALL = 14
    }
}
