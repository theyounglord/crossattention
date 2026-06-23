package com.topicsync.core.crdt

import java.security.SecureRandom

/** ULID — time-sortable, collision-resistant id generated entirely on-device. */
object Ulid {
    private val ENC = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray()
    private val rnd = SecureRandom()

    fun new(time: Long = System.currentTimeMillis()): String {
        val sb = StringBuilder(26)
        var t = time
        val tc = CharArray(10)
        for (i in 9 downTo 0) { tc[i] = ENC[(t and 0x1F).toInt()]; t = t shr 5 }
        sb.append(tc)
        repeat(16) { sb.append(ENC[rnd.nextInt(32)]) }
        return sb.toString()
    }
}

/** Short, human-typeable topic code (8 chars, no ambiguous glyphs). Doubles as the join secret. */
object TopicCode {
    private val ALPHA = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray()
    private val rnd = SecureRandom()
    fun new(): String = buildString { repeat(8) { append(ALPHA[rnd.nextInt(ALPHA.size)]) } }
}

/** Fractional double position; midpoint keeps reorders mergeable. Tiebreak by entity id. */
object Order {
    fun between(a: Double?, b: Double?): Double = when {
        a == null && b == null -> 1.0
        a == null -> b!! - 1.0
        b == null -> a + 1.0
        else -> (a + b) / 2.0
    }
}
