package com.topicsync.core.crdt

import kotlinx.serialization.Serializable

enum class OpKind { CREATE, SET, DELETE }

/**
 * The only unit of change. Whole app state = fold of ops.
 * CREATE establishes an entity (+type). SET writes one LWW field. DELETE marks a tombstone.
 * Every op is idempotent (keyed by actor+seq) and ordered by its HLC.
 */
@Serializable
data class Op(
    val actor: String,
    val seq: Long,
    val wall: Long,
    val counter: Int,
    val topicId: String,
    val entityId: String,
    val kind: OpKind,
    val entityType: String? = null,
    val field: String? = null,
    val value: String? = null
) {
    val opId: String get() = "$actor:$seq"
    val hlc: Hlc get() = Hlc(wall, counter, actor)
}

/** {actor -> highest seq seen}. Drives anti-entropy: send peer only what its vector lacks. */
typealias VersionVector = Map<String, Long>

fun List<Op>.versionVector(): VersionVector {
    val vv = HashMap<String, Long>()
    for (op in this) vv[op.actor] = maxOf(vv[op.actor] ?: 0L, op.seq)
    return vv
}
