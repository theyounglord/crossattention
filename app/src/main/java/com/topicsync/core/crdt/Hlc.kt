package com.topicsync.core.crdt

import kotlinx.serialization.Serializable

/** Hybrid Logical Clock timestamp: causal order first, wall time only as a loose tiebreak. */
@Serializable
data class Hlc(val wall: Long, val counter: Int, val actor: String) : Comparable<Hlc> {
    override fun compareTo(other: Hlc): Int {
        if (wall != other.wall) return wall.compareTo(other.wall)
        if (counter != other.counter) return counter.compareTo(other.counter)
        return actor.compareTo(other.actor)
    }
}

class HlcClock(private val actor: String, startWall: Long = 0L, startCounter: Int = 0) {
    private var wall = startWall
    private var counter = startCounter

    @Synchronized
    fun now(physical: Long = System.currentTimeMillis()): Hlc {
        val nw = maxOf(wall, physical)
        counter = if (nw == wall) counter + 1 else 0
        wall = nw
        return Hlc(wall, counter, actor)
    }

    @Synchronized
    fun receive(remote: Hlc, physical: Long = System.currentTimeMillis()): Hlc {
        val nw = maxOf(wall, remote.wall, physical)
        counter = when {
            nw == wall && nw == remote.wall -> maxOf(counter, remote.counter) + 1
            nw == wall -> counter + 1
            nw == remote.wall -> remote.counter + 1
            else -> 0
        }
        wall = nw
        return Hlc(wall, counter, actor)
    }

    @Synchronized
    fun snapshot(): Pair<Long, Int> = wall to counter
}
