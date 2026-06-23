package com.topicsync.core.model

import com.topicsync.core.crdt.Hlc

data class Profile(
    val userId: String,
    val actorId: String,
    val displayName: String,
    val color: Long,
    val avatarPath: String? = null
)

enum class Role { CREATOR, ENROLLED }

data class TopicMeta(
    val topicId: String,
    val code: String,
    val role: Role,
    val heading: String,
    val sub: String,
    val joinedAt: Long,
    val lastOpenedAt: Long,
    val answered: Int = 0,
    val total: Int = 0
)

data class Attachment(
    val id: String,
    val parentId: String,
    val filename: String,
    val mime: String,
    val size: Long,
    val hash: String
) { val isImage get() = mime.startsWith("image/") }

data class Answer(
    val id: String,
    val questionId: String,
    val text: String,
    val authorUserId: String,
    val authorName: String,
    val createdAt: Long
)

data class Question(
    val id: String,
    val categoryId: String,
    val text: String,
    val hint: String,
    val priority: String,
    val tag: String,
    val order: Double,
    val acceptedAnswerId: String?,
    val cheers: Set<String>,
    val answers: List<Answer>,
    val attachments: List<Attachment>
) {
    val answered get() = acceptedAnswerId != null
    val cheerCount get() = cheers.size
}

data class Category(
    val id: String,
    val title: String,
    val info: String,
    val order: Double,
    val questions: List<Question>,
    val attachments: List<Attachment>
)

data class TopicState(
    val topicId: String,
    val heading: String,
    val sub: String,
    val tags: List<String>,
    val categories: List<Category>,
    val attachments: List<Attachment>
) {
    val total get() = categories.sumOf { it.questions.size }
    val answered get() = categories.sumOf { c -> c.questions.count { it.answered } }
    companion object { fun empty(id: String) = TopicState(id, "", "", emptyList(), emptyList(), emptyList()) }
}

data class ActivityEvent(val hlc: Hlc, val actor: String, val action: String, val at: Long)
