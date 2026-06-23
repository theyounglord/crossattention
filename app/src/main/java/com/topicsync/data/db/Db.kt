package com.topicsync.data.db

import androidx.room.*
import com.topicsync.core.crdt.Op
import com.topicsync.core.crdt.OpKind
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "ops", indices = [Index("topicId"), Index("actor")])
data class OpEntity(
    @PrimaryKey val opId: String,
    val actor: String, val seq: Long, val wall: Long, val counter: Int,
    val topicId: String, val entityId: String, val kind: String,
    val entityType: String?, val field: String?, val value: String?
)

fun OpEntity.toOp() = Op(actor, seq, wall, counter, topicId, entityId, OpKind.valueOf(kind), entityType, field, value)
fun Op.toEntity() = OpEntity(opId, actor, seq, wall, counter, topicId, entityId, kind.name, entityType, field, value)

@Entity(tableName = "topic_meta")
data class TopicMetaEntity(
    @PrimaryKey val topicId: String,
    val code: String, val role: String,
    val heading: String, val sub: String,
    val joinedAt: Long, val lastOpenedAt: Long
)

data class ActorSeq(val actor: String, val seq: Long)

@Dao
interface OpDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(op: OpEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(ops: List<OpEntity>)

    @Query("SELECT * FROM ops WHERE topicId = :topicId")
    fun observeTopic(topicId: String): Flow<List<OpEntity>>

    @Query("SELECT * FROM ops WHERE topicId = :topicId")
    suspend fun opsForTopic(topicId: String): List<OpEntity>

    @Query("SELECT actor, MAX(seq) AS seq FROM ops WHERE topicId = :topicId GROUP BY actor")
    suspend fun versionVector(topicId: String): List<ActorSeq>

    @Query("SELECT MAX(seq) FROM ops WHERE actor = :actor")
    suspend fun maxSeqForActor(actor: String): Long?

    @Query("SELECT * FROM ops WHERE actor = :actor ORDER BY wall DESC, counter DESC LIMIT 1")
    suspend fun latestSelfOp(actor: String): OpEntity?
}

@Dao
interface TopicMetaDao {
    @Query("SELECT * FROM topic_meta ORDER BY lastOpenedAt DESC")
    fun observeAll(): Flow<List<TopicMetaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: TopicMetaEntity)

    @Query("SELECT * FROM topic_meta WHERE topicId = :topicId")
    suspend fun byTopic(topicId: String): TopicMetaEntity?

    @Query("SELECT * FROM topic_meta WHERE code = :code")
    suspend fun byCode(code: String): TopicMetaEntity?

    @Query("DELETE FROM topic_meta WHERE topicId = :topicId")
    suspend fun delete(topicId: String)

    @Query("UPDATE topic_meta SET heading = :heading, sub = :sub WHERE topicId = :topicId")
    suspend fun updateHeading(topicId: String, heading: String, sub: String)

    @Query("UPDATE topic_meta SET lastOpenedAt = :t WHERE topicId = :topicId")
    suspend fun touch(topicId: String, t: Long)
}

@Database(entities = [OpEntity::class, TopicMetaEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun opDao(): OpDao
    abstract fun metaDao(): TopicMetaDao
}
