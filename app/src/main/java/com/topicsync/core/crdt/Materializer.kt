package com.topicsync.core.crdt

import com.topicsync.core.model.*

/**
 * Folds an op-log into a TopicState. This is the single place merge semantics live:
 *  - scalar fields are LWW by HLC (highest wins),
 *  - liveness is "latest touch vs latest delete" (an edit after a delete resurrects → edit-wins),
 *  - cheers are fields "cheer:<userId>" (count = users currently "1") so one person counts once,
 *  - tags are fields "tag:<text>"="1" on the topic entity,
 *  - order is a double field "_order"; siblings sort by (order, id).
 * Folding is commutative/associative/idempotent, so every device converges to the same state.
 */
object Materializer {

    private class Ent {
        var type: String? = null
        val f = HashMap<String, Pair<String?, Hlc>>()
        var alive: Hlc? = null
        var dead: Hlc? = null
    }

    fun materialize(ops: List<Op>): TopicState {
        if (ops.isEmpty()) return TopicState.empty("")
        val m = HashMap<String, Ent>()
        for (op in ops) {
            val e = m.getOrPut(op.entityId) { Ent() }
            when (op.kind) {
                OpKind.CREATE -> { if (op.entityType != null) e.type = op.entityType; bump(e, op.hlc) }
                OpKind.SET -> {
                    val cur = e.f[op.field]
                    if (cur == null || op.hlc > cur.second) e.f[op.field!!] = op.value to op.hlc
                    bump(e, op.hlc)
                }
                OpKind.DELETE -> if (e.dead == null || op.hlc > e.dead!!) e.dead = op.hlc
            }
        }

        fun alive(e: Ent) = e.alive != null && (e.dead == null || e.alive!! >= e.dead!!)
        fun field(id: String, k: String): String? = m[id]?.f?.get(k)?.first
        fun parent(id: String): String? = field(id, "_parent")
        fun order(id: String): Double = field(id, "_order")?.toDoubleOrNull() ?: 0.0

        val topicId = ops.first().topicId

        // attachments grouped by parent
        val attByParent = HashMap<String, MutableList<Attachment>>()
        for ((id, e) in m) if (e.type == "attachment" && alive(e)) {
            val p = parent(id) ?: continue
            attByParent.getOrPut(p) { mutableListOf() }.add(
                Attachment(id, p, field(id, "filename") ?: "file", field(id, "mime") ?: "application/octet-stream",
                    field(id, "size")?.toLongOrNull() ?: 0L, field(id, "hash") ?: "")
            )
        }

        // answers grouped by question
        val ansByQ = HashMap<String, MutableList<Answer>>()
        for ((id, e) in m) if (e.type == "answer" && alive(e)) {
            val q = parent(id) ?: continue
            ansByQ.getOrPut(q) { mutableListOf() }.add(
                Answer(id, q, field(id, "text") ?: "", field(id, "authorUser") ?: "",
                    field(id, "authorName") ?: "Someone", field(id, "createdAt")?.toLongOrNull() ?: 0L)
            )
        }
        ansByQ.values.forEach { it.sortBy { a -> a.createdAt } }

        // questions grouped by category
        val qByCat = HashMap<String, MutableList<Question>>()
        for ((id, e) in m) if (e.type == "question" && alive(e)) {
            val cat = parent(id) ?: continue
            val cheers = e.f.keys.filter { it.startsWith("cheer:") && field(id, it) == "1" }
                .map { it.removePrefix("cheer:") }.toSet()
            qByCat.getOrPut(cat) { mutableListOf() }.add(
                Question(
                    id = id, categoryId = cat,
                    text = field(id, "text") ?: "",
                    hint = field(id, "hint") ?: "",
                    priority = field(id, "priority") ?: "med",
                    tag = field(id, "qtag") ?: "new",
                    order = order(id),
                    acceptedAnswerId = field(id, "accepted"),
                    cheers = cheers,
                    answers = ansByQ[id]?.toList() ?: emptyList(),
                    attachments = attByParent[id]?.toList() ?: emptyList()
                )
            )
        }
        qByCat.values.forEach { it.sortWith(compareBy({ q -> q.order }, { q -> q.id })) }

        // categories under the topic
        val cats = ArrayList<Category>()
        for ((id, e) in m) if (e.type == "category" && alive(e) && parent(id) == topicId) {
            cats.add(
                Category(id, field(id, "title") ?: "Untitled", field(id, "info") ?: "", order(id),
                    qByCat[id]?.toList() ?: emptyList(), attByParent[id]?.toList() ?: emptyList())
            )
        }
        cats.sortWith(compareBy({ it.order }, { it.id }))

        val topicEnt = m[topicId]
        val tags = topicEnt?.f?.keys?.filter { it.startsWith("tag:") && field(topicId, it) == "1" }
            ?.map { it.removePrefix("tag:") }?.sorted() ?: emptyList()

        return TopicState(
            topicId = topicId,
            heading = field(topicId, "heading") ?: "",
            sub = field(topicId, "sub") ?: "",
            tags = tags,
            categories = cats,
            attachments = attByParent[topicId]?.toList() ?: emptyList()
        )
    }

    fun activity(ops: List<Op>, nameOf: (String) -> String): List<ActivityEvent> =
        ops.asSequence()
            .filter { it.kind == OpKind.CREATE || (it.kind == OpKind.SET && it.field == "accepted") || (it.kind == OpKind.SET && it.field?.startsWith("cheer:") == true) }
            .map { op ->
                val who = nameOf(op.actor)
                val action = when {
                    op.kind == OpKind.CREATE && op.entityType == "category" -> "$who added a folder"
                    op.kind == OpKind.CREATE && op.entityType == "question" -> "$who asked a question"
                    op.kind == OpKind.CREATE && op.entityType == "answer" -> "$who answered"
                    op.kind == OpKind.CREATE && op.entityType == "attachment" -> "$who attached a file"
                    op.field == "accepted" -> "$who accepted an answer"
                    op.field?.startsWith("cheer:") == true -> "$who cheered a question"
                    else -> "$who made a change"
                }
                ActivityEvent(op.hlc, op.actor, action, op.wall)
            }
            .sortedByDescending { it.hlc }
            .toList()

    private fun bump(e: Ent, hlc: Hlc) { if (e.alive == null || hlc > e.alive!!) e.alive = hlc }
}
