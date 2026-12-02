package com.cloudshelf.reader.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "note_folders")
data class NoteFolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: Long,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "notes",
    indices = [
        Index("folderId"),
        Index("updatedAtEpochMs"),
    ],
)
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val contentMarkdown: String,
    val folderId: String?,
    val kind: String, // NOTE, PHOTO, VOICE, MIND_MAP
    val pinned: Boolean,
    val attachmentPathsJson: String,
    val voiceMemoPath: String?,
    val voiceDurationMs: Long,
    val mindMapJson: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "todo_lists")
data class TodoListEntity(
    @PrimaryKey val id: String,
    val title: String,
    val kind: String, // TODO, SHOPPING
    val sortOrder: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "todo_items",
    indices = [Index("listId")],
)
data class TodoItemEntity(
    @PrimaryKey val id: String,
    val listId: String,
    val title: String,
    val note: String?,
    val quantity: String?,
    val completed: Boolean,
    val priority: Int,
    val dueAtEpochMs: Long?,
    val sortOrder: Int,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "recent_local_docs",
    indices = [Index("lastOpenedEpochMs")],
)
data class RecentLocalDocEntity(
    @PrimaryKey val uriKey: String,
    val displayName: String,
    val localPath: String,
    val mimeType: String,
    val docKind: String, // PDF, WORD, SHEETS, SLIDES, MARKDOWN, TEXT, IMAGE, EPUB, COMIC
    val fileSize: Long,
    val lastPage: Int,
    val totalPages: Int,
    val lastOpenedEpochMs: Long,
)

@Entity(tableName = "digital_ids")
data class DigitalIdEntity(
    @PrimaryKey val id: String,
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
)
