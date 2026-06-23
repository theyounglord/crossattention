package com.topicsync.data.repo

import android.net.Uri
import com.topicsync.core.crdt.*
import com.topicsync.core.model.*
import com.topicsync.data.db.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Turns user actions into ops, persists them, and exposes materialized state.
 * Every mutation is local-first; [localOps] lets the SyncManager push new ops to peers,
 * and [applyRemoteOps] folds in ops arriving from the network.
 */
class TopicRepository(
    private val opDao: OpDao,
    private val metaDao: TopicMetaDao,
    val blobs: BlobStore,
    private val profiles: ProfileRepository
) {
    private val authorMutex = Mutex()
    private var clock: HlcClock? = null
    private var seqCounter: Long = 0
    private var actor: String = ""
    private var user: String = ""
    private var userName: String = ""

    private val _localOps = MutableSharedFlow<List<Op>>(extraBufferCapacity = 64)
    val localOps: SharedFlow<List<Op>> = _localOps

    suspend fun ensureAuthor() {
        if (clock != null) return
        val p = profiles.current() ?: return
        actor = p.actorId; user = p.userId; userName = p.displayName
        val latest = opDao.latestSelfOp(actor)
        clock = HlcClock(actor, latest?.wall ?: 0L, latest?.counter ?: 0)
        seqCounter = opDao.maxSeqForActor(actor) ?: 0L
    }

    // ---- observation ----
    fun observeMetas(): Flow<List<TopicMeta>> = metaDao.observeAll().map { list ->
        list.map { it.toMeta() }
    }

    fun observeTopic(topicId: String): Flow<TopicState> =
        opDao.observeTopic(topicId).map { Materializer.materialize(it.map { e -> e.toOp() }) }

    suspend fun activity(topicId: String): List<ActivityEvent> {
        val ops = opDao.opsForTopic(topicId).map { it.toOp() }
        return Materializer.activity(ops) { if (it == actor) userName else "A teammate" }
    }

    suspend fun touchOpened(topicId: String) = metaDao.touch(topicId, System.currentTimeMillis())

    // ---- op authoring ----
    private suspend fun emit(builders: List<OpDraft>) {
        ensureAuthor()
        val c = clock ?: return
        val out = ArrayList<Op>(builders.size)
        authorMutex.withLock {
            for (b in builders) {
                val hlc = c.now()
                seqCounter += 1
                out.add(Op(actor, seqCounter, hlc.wall, hlc.counter, b.topicId, b.entityId, b.kind, b.entityType, b.field, b.value))
            }
        }
        opDao.insertAll(out.map { it.toEntity() })
        _localOps.tryEmit(out)
    }

    private fun set(topicId: String, entityId: String, field: String, value: String?) =
        OpDraft(topicId, entityId, OpKind.SET, field = field, value = value)
    private fun create(topicId: String, entityId: String, type: String) =
        OpDraft(topicId, entityId, OpKind.CREATE, entityType = type)
    private fun del(topicId: String, entityId: String) =
        OpDraft(topicId, entityId, OpKind.DELETE)

    // ---- topics ----
    suspend fun createTopic(heading: String, sub: String): String {
        ensureAuthor()
        val id = Ulid.new()
        val code = TopicCode.new()
        emit(listOf(create(id, id, "topic"), set(id, id, "heading", heading), set(id, id, "sub", sub)))
        val now = System.currentTimeMillis()
        metaDao.upsert(TopicMetaEntity(id, code, Role.CREATOR.name, heading, sub, now, now))
        return id
    }

    suspend fun joinTopic(code: String): String {
        val existing = metaDao.byCode(code)
        if (existing != null) return existing.topicId
        val pending = "pending-$code"
        val now = System.currentTimeMillis()
        metaDao.upsert(TopicMetaEntity(pending, code, Role.ENROLLED.name, "Joining…", "Waiting for a device on this Wi‑Fi", now, now))
        return pending
    }

    /** Called by SyncManager once a peer reveals the real topicId behind a code. */
    suspend fun adoptPending(code: String, realTopicId: String) {
        val pending = metaDao.byTopic("pending-$code") ?: return
        if (metaDao.byTopic(realTopicId) == null) {
            metaDao.upsert(pending.copy(topicId = realTopicId, heading = "Syncing…"))
        }
        metaDao.delete("pending-$code")
    }

    suspend fun setHeading(topicId: String, heading: String, sub: String) {
        emit(listOf(set(topicId, topicId, "heading", heading), set(topicId, topicId, "sub", sub)))
        metaDao.updateHeading(topicId, heading, sub)
    }

    suspend fun addTag(topicId: String, tag: String) =
        emit(listOf(set(topicId, topicId, "tag:${tag.trim().lowercase()}", "1")))
    suspend fun removeTag(topicId: String, tag: String) =
        emit(listOf(set(topicId, topicId, "tag:${tag.trim().lowercase()}", "0")))

    // ---- categories ----
    suspend fun addCategory(topicId: String, title: String, order: Double) {
        val id = Ulid.new()
        emit(listOf(
            create(topicId, id, "category"),
            set(topicId, id, "_parent", topicId),
            set(topicId, id, "_order", order.toString()),
            set(topicId, id, "title", title)
        ))
    }
    suspend fun setCategory(topicId: String, id: String, field: String, value: String) =
        emit(listOf(set(topicId, id, field, value)))
    suspend fun moveCategory(topicId: String, id: String, order: Double) =
        emit(listOf(set(topicId, id, "_order", order.toString())))
    suspend fun deleteCategory(topicId: String, id: String) = emit(listOf(del(topicId, id)))

    // ---- questions ----
    suspend fun addQuestion(topicId: String, categoryId: String, text: String, priority: String, tag: String, hint: String, order: Double): String {
        val id = Ulid.new()
        emit(listOf(
            create(topicId, id, "question"),
            set(topicId, id, "_parent", categoryId),
            set(topicId, id, "_order", order.toString()),
            set(topicId, id, "text", text),
            set(topicId, id, "priority", priority),
            set(topicId, id, "qtag", tag),
            set(topicId, id, "hint", hint)
        ))
        return id
    }
    suspend fun setQuestion(topicId: String, id: String, field: String, value: String) =
        emit(listOf(set(topicId, id, field, value)))
    suspend fun moveQuestion(topicId: String, id: String, order: Double) =
        emit(listOf(set(topicId, id, "_order", order.toString())))
    suspend fun deleteQuestion(topicId: String, id: String) = emit(listOf(del(topicId, id)))

    suspend fun cheer(topicId: String, questionId: String, on: Boolean) {
        ensureAuthor()
        emit(listOf(set(topicId, questionId, "cheer:$user", if (on) "1" else "0")))
    }
    suspend fun acceptAnswer(topicId: String, questionId: String, answerId: String?) =
        emit(listOf(set(topicId, questionId, "accepted", answerId)))

    // ---- answers ----
    suspend fun addAnswer(topicId: String, questionId: String, text: String) {
        ensureAuthor()
        val id = Ulid.new()
        emit(listOf(
            create(topicId, id, "answer"),
            set(topicId, id, "_parent", questionId),
            set(topicId, id, "text", text),
            set(topicId, id, "authorUser", user),
            set(topicId, id, "authorName", userName),
            set(topicId, id, "createdAt", System.currentTimeMillis().toString())
        ))
    }
    suspend fun editAnswer(topicId: String, id: String, text: String) =
        emit(listOf(set(topicId, id, "text", text)))
    suspend fun deleteAnswer(topicId: String, id: String) = emit(listOf(del(topicId, id)))

    // ---- attachments ----
    suspend fun addAttachment(topicId: String, parentId: String, uri: Uri) {
        val meta = blobs.ingest(uri)
        val id = Ulid.new()
        emit(listOf(
            create(topicId, id, "attachment"),
            set(topicId, id, "_parent", parentId),
            set(topicId, id, "filename", meta.filename),
            set(topicId, id, "mime", meta.mime),
            set(topicId, id, "size", meta.size.toString()),
            set(topicId, id, "hash", meta.hash)
        ))
    }
    suspend fun deleteAttachment(topicId: String, id: String) = emit(listOf(del(topicId, id)))

    // ---- sync hooks ----
    suspend fun versionVector(topicId: String): VersionVector =
        opDao.versionVector(topicId).associate { it.actor to it.seq }

    suspend fun opsMissing(topicId: String, peerVv: VersionVector): List<Op> =
        opDao.opsForTopic(topicId).map { it.toOp() }.filter { it.seq > (peerVv[it.actor] ?: 0L) }

    /** Fold in ops from a peer; advance our clock so later local ops keep a higher HLC. */
    suspend fun applyRemoteOps(ops: List<Op>) {
        if (ops.isEmpty()) return
        ensureAuthor()
        val c = clock ?: HlcClock(actor)
        authorMutex.withLock { ops.sortedBy { it.hlc }.forEach { c.receive(it.hlc) } }
        opDao.insertAll(ops.map { it.toEntity() })
    }

    suspend fun codeFor(topicId: String): String? = metaDao.byTopic(topicId)?.code

    suspend fun attachmentHashes(topicId: String): List<String> {
        val st = Materializer.materialize(opDao.opsForTopic(topicId).map { it.toOp() })
        val hashes = ArrayList<String>()
        st.attachments.forEach { hashes.add(it.hash) }
        st.categories.forEach { c -> c.attachments.forEach { hashes.add(it.hash) }
            c.questions.forEach { q -> q.attachments.forEach { hashes.add(it.hash) } } }
        return hashes.filter { it.isNotBlank() }.distinct()
    }

    private fun TopicMetaEntity.toMeta() = TopicMeta(topicId, code, Role.valueOf(role), heading, sub, joinedAt, lastOpenedAt)

    private data class OpDraft(
        val topicId: String, val entityId: String, val kind: OpKind,
        val entityType: String? = null, val field: String? = null, val value: String? = null
    )
}

