package com.cloudshelf.reader.domain.model

import kotlinx.serialization.Serializable

enum class NoteKind {
    NOTE,
    PHOTO,
    VOICE,
    MIND_MAP,
}

data class NoteFolder(
    val id: String,
    val name: String,
    val colorHex: Long,
    val createdAtEpochMs: Long,
)

@Serializable
data class MindMapNode(
    val id: String,
    val text: String,
    val colorHex: Long = 0xFF1B6EF3L,
    val children: List<MindMapNode> = emptyList(),
)

data class NoteItem(
    val id: String,
    val title: String,
    val contentMarkdown: String,
    val folderId: String? = null,
    val kind: NoteKind = NoteKind.NOTE,
    val pinned: Boolean = false,
    val attachmentPaths: List<String> = emptyList(),
    val voiceMemoPath: String? = null,
    val voiceDurationMs: Long = 0L,
    val mindMapRoot: MindMapNode? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

enum class TodoListKind {
    TODO,
    SHOPPING,
}

data class TodoList(
    val id: String,
    val title: String,
    val kind: TodoListKind,
    val sortOrder: Int = 0,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

data class TodoItem(
    val id: String,
    val listId: String,
    val title: String,
    val note: String? = null,
    val quantity: String? = null,
    val completed: Boolean = false,
    val priority: Int = 0,
    val dueAtEpochMs: Long? = null,
    val sortOrder: Int = 0,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

enum class LocalDocKind {
    PDF,
    WORD,
    SHEETS,
    SLIDES,
    MARKDOWN,
    TEXT,
    IMAGE,
    EPUB,
    COMIC,
}

data class RecentLocalDoc(
    val uriKey: String,
    val displayName: String,
    val localPath: String,
    val mimeType: String,
    val docKind: LocalDocKind,
    val fileSize: Long,
    val lastPage: Int = 0,
    val totalPages: Int = 0,
    val lastOpenedEpochMs: Long = System.currentTimeMillis(),
)

data class DigitalIdRecord(
    val id: String,
    val displayName: String,
    val issuer: String,
    val email: String?,
    val sha256Fingerprint: String,
    val validFromEpochSec: Long,
    val validToEpochSec: Long,
    val selfSigned: Boolean,
    val pkcs12Path: String,
    val isTrusted: Boolean,
    val createdAtEpochMs: Long,
) {
    val isExpired: Boolean
        get() = (System.currentTimeMillis() / 1000L) > validToEpochSec
}

data class ThoughtOfTheDay(
    val epochDay: Long,
    val quote: String,
    val reflection: String,
    val savedReflection: String? = null,
)
