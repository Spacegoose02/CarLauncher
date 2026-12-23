package com.spacegoose.carlauncher.vehicle

/**
 * Decides when the car counts as moving, for "bigger buttons while moving". It switches on above
 * [START_KMH] and off only after the car has been below [STOP_KMH] for [STOP_HOLD_MS], so the dashboard
 * doesn't flip back and forth at traffic lights or in slow traffic. With no speed at all (a tunnel, a garage)
 * the car may well still be moving, so it stays on for the much longer [LOST_HOLD_MS]: videos must not start
 * playing halfway through a tunnel. Pure, so it can be unit tested.
 */
class DrivingState {
    var moving = false
        private set
    private var slowSince: Long? = null
    private var lostSince: Long? = null

    /** Feed a reading (or null when there's no speed); returns whether the car counts as moving. */
    fun update(metersPerSecond: Float?, nowMillis: Long): Boolean {
        if (metersPerSecond == null) {
            if (!moving) return false
            val since = lostSince ?: nowMillis.also { lostSince = it }
            if (nowMillis - since >= LOST_HOLD_MS) {
                moving = false
                lostSince = null
                slowSince = null
            }
            return moving
        }
        lostSince = null
        val kmh = metersPerSecond * 3.6f
        when {
            kmh >= START_KMH -> {
                moving = true
                slowSince = null
            }
            moving && kmh < STOP_KMH -> {
                val since = slowSince ?: nowMillis.also { slowSince = it }
                if (nowMillis - since >= STOP_HOLD_MS) {
                    moving = false
                    slowSince = null
                }
            }
            else -> slowSince = null
        }
        return moving
    }

    companion object {
        const val START_KMH = 12f
        const val STOP_KMH = 4f
        const val STOP_HOLD_MS = 60_000L
        const val LOST_HOLD_MS = 10 * 60_000L
    }
}
