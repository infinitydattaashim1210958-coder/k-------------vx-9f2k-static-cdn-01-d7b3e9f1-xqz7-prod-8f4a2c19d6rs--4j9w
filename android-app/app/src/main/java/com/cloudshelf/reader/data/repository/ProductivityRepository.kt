package com.cloudshelf.reader.data.repository

import android.content.Context
import com.cloudshelf.reader.data.local.NoteEntity
import com.cloudshelf.reader.data.local.NoteFolderEntity
import com.cloudshelf.reader.data.local.ProductivityDao
import com.cloudshelf.reader.data.local.RecentLocalDocEntity
import com.cloudshelf.reader.data.local.TodoItemEntity
import com.cloudshelf.reader.data.local.TodoListEntity
import com.cloudshelf.reader.domain.model.LocalDocKind
import com.cloudshelf.reader.domain.model.MindMapNode
import com.cloudshelf.reader.domain.model.NoteFolder
import com.cloudshelf.reader.domain.model.NoteItem
import com.cloudshelf.reader.domain.model.NoteKind
import com.cloudshelf.reader.domain.model.RecentLocalDoc
import com.cloudshelf.reader.domain.model.ThoughtOfTheDay
import com.cloudshelf.reader.domain.model.TodoItem
import com.cloudshelf.reader.domain.model.TodoList
import com.cloudshelf.reader.domain.model.TodoListKind
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProductivityRepository @Inject constructor(
    private val dao: ProductivityDao,
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true }

    // --- Folders ---
    fun observeFolders(): Flow<List<NoteFolder>> =
        dao.observeFolders().map { list -> list.map { it.toDomain() } }

    suspend fun createOrUpdateFolder(name: String, colorHex: Long = 0xFF1B6EF3L, existingId: String? = null): NoteFolder {
        val folder = NoteFolder(
            id = existingId ?: UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Folder" },
            colorHex = colorHex,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        dao.upsertFolder(folder.toEntity())
        return folder
    }

    suspend fun deleteFolder(folderId: String) = dao.deleteFolderAndDetachNotes(folderId)

    // --- Notes ---
    fun observeNotes(): Flow<List<NoteItem>> =
        dao.observeNotes().map { list -> list.map { it.toDomain(json) } }

    fun observeNotesByFolder(folderId: String): Flow<List<NoteItem>> =
        dao.observeNotesByFolder(folderId).map { list -> list.map { it.toDomain(json) } }

    fun observeVoiceMemos(): Flow<List<NoteItem>> =
        dao.observeVoiceMemos().map { list -> list.map { it.toDomain(json) } }

    fun searchNotes(query: String): Flow<List<NoteItem>> =
        dao.searchNotes(query).map { list -> list.map { it.toDomain(json) } }

    suspend fun getNoteById(noteId: String): NoteItem? = dao.getNoteById(noteId)?.toDomain(json)

    suspend fun saveNote(note: NoteItem): NoteItem {
        val now = System.currentTimeMillis()
        val updated = note.copy(
            id = note.id.ifBlank { UUID.randomUUID().toString() },
            updatedAtEpochMs = now,
        )
        dao.upsertNote(updated.toEntity(json))
        return updated
    }

    suspend fun deleteNote(noteId: String) = dao.deleteNote(noteId)

    // --- To-Do & Shopping Lists ---
    fun observeTodoLists(): Flow<List<TodoList>> =
        dao.observeListsByKind(TodoListKind.TODO.name).map { list -> list.map { it.toDomain() } }

    fun observeShoppingLists(): Flow<List<TodoList>> =
        dao.observeListsByKind(TodoListKind.SHOPPING.name).map { list -> list.map { it.toDomain() } }

    fun observeAllLists(): Flow<List<TodoList>> =
        dao.observeAllLists().map { list -> list.map { it.toDomain() } }

    fun observeItems(listId: String): Flow<List<TodoItem>> =
        dao.observeItems(listId).map { list -> list.map { it.toDomain() } }

    fun observeAllItems(): Flow<List<TodoItem>> =
        dao.observeAllItems().map { list -> list.map { it.toDomain() } }

    suspend fun ensureDefaultTodoList(): TodoList {
        val lists = dao.observeListsByKind(TodoListKind.TODO.name)
        val existingId = "default-todo-list"
        val existing = dao.getListById(existingId)
        if (existing != null) return existing.toDomain()
        val created = TodoList(
            id = existingId,
            title = "Tasks",
            kind = TodoListKind.TODO,
            sortOrder = 0,
        )
        dao.upsertList(created.toEntity())
        return created
    }

    suspend fun ensureDefaultShoppingList(): TodoList {
        val existingId = "default-shopping-list"
        val existing = dao.getListById(existingId)
        if (existing != null) return existing.toDomain()
        val created = TodoList(
            id = existingId,
            title = "Shopping",
            kind = TodoListKind.SHOPPING,
            sortOrder = 0,
        )
        dao.upsertList(created.toEntity())
        return created
    }

    suspend fun saveList(list: TodoList): TodoList {
        val now = System.currentTimeMillis()
        val saved = list.copy(
            id = list.id.ifBlank { UUID.randomUUID().toString() },
            updatedAtEpochMs = now,
        )
        dao.upsertList(saved.toEntity())
        return saved
    }

    suspend fun deleteList(listId: String) = dao.deleteListWithItems(listId)

    suspend fun saveTodoItem(item: TodoItem): TodoItem {
        val now = System.currentTimeMillis()
        val saved = item.copy(
            id = item.id.ifBlank { UUID.randomUUID().toString() },
            updatedAtEpochMs = now,
        )
        dao.upsertItem(saved.toEntity())
        return saved
    }

    suspend fun toggleTodoItem(item: TodoItem) {
        saveTodoItem(item.copy(completed = !item.completed))
    }

    suspend fun deleteTodoItem(itemId: String) = dao.deleteItem(itemId)

    suspend fun clearCompleted(listId: String) = dao.clearCompletedItems(listId)

    suspend fun getIncompleteItemsSnapshot(limit: Int = 6): List<TodoItem> {
        val list = ensureDefaultTodoList()
        return dao.getItemsOnce(list.id).filter { !it.completed }.take(limit).map { it.toDomain() }
    }

    // --- Recent Local Documents ---
    fun observeRecentLocalDocs(): Flow<List<RecentLocalDoc>> =
        dao.observeRecentLocalDocs().map { list -> list.map { it.toDomain() } }

    suspend fun getRecentLocalDocsSnapshot(limit: Int = 8): List<RecentLocalDoc> =
        dao.getRecentLocalDocsOnce(limit).map { it.toDomain() }

    suspend fun getRecentLocalDoc(uriKey: String): RecentLocalDoc? =
        dao.getRecentLocalDoc(uriKey)?.toDomain()

    suspend fun recordRecentLocalDoc(doc: RecentLocalDoc) {
        dao.upsertRecentLocalDoc(doc.copy(lastOpenedEpochMs = System.currentTimeMillis()).toEntity())
    }

    suspend fun updateLocalDocProgress(uriKey: String, page: Int, totalPages: Int) {
        val existing = dao.getRecentLocalDoc(uriKey) ?: return
        dao.upsertRecentLocalDoc(
            existing.copy(
                lastPage = page.coerceAtLeast(0),
                totalPages = totalPages.coerceAtLeast(existing.totalPages),
                lastOpenedEpochMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun removeRecentLocalDoc(uriKey: String) = dao.deleteRecentLocalDoc(uriKey)

    // --- Thought of the Day ---
    fun thoughtForToday(dayOffset: Long = 0L): ThoughtOfTheDay {
        val epochDay = LocalDate.now().toEpochDay() + dayOffset
        val idx = Math.floorMod(epochDay, DAILY_THOUGHTS.size.toLong()).toInt()
        val (quote, reflection) = DAILY_THOUGHTS[idx]
        val saved = context.getSharedPreferences("cloudshelf_thoughts", Context.MODE_PRIVATE)
            .getString("reflection_$epochDay", null)
        return ThoughtOfTheDay(
            epochDay = epochDay,
            quote = quote,
            reflection = reflection,
            savedReflection = saved,
        )
    }

    fun saveDailyReflection(epochDay: Long, text: String) {
        context.getSharedPreferences("cloudshelf_thoughts", Context.MODE_PRIVATE).edit()
            .putString("reflection_$epochDay", text.trim())
            .apply()
    }

    companion object {
        private val DAILY_THOUGHTS = listOf(
            "Clarity comes from reading carefully, not quickly." to "Slow down on one difficult paragraph today and summarize its core claim in a single sentence.",
            "Small structured notes compound into lasting knowledge." to "Capture one insight after every document session instead of hoarding unread highlights.",
            "Good tools disappear so the work can stand forward." to "Keep your workspace minimal: pin only the documents and checklists active this week.",
            "Precision in questions creates precision in answers." to "Turn a broad topic into three concrete questions before searching your library.",
            "Order is a form of calm." to "Clear three completed tasks and archive old drafts before starting something new.",
            "A finished page beats ten open tabs." to "Pick one book or document in Continue Reading and move it forward by five pages.",
            "Verify the source before trusting the summary." to "Check original figures, formulas, and signatures directly inside the source file.",
        )
    }
}

private fun NoteFolderEntity.toDomain() = NoteFolder(
    id = id,
    name = name,
    colorHex = colorHex,
    createdAtEpochMs = createdAtEpochMs,
)

private fun NoteFolder.toEntity() = NoteFolderEntity(
    id = id,
    name = name,
    colorHex = colorHex,
    createdAtEpochMs = createdAtEpochMs,
)

private fun NoteEntity.toDomain(json: Json): NoteItem {
    val attachments = runCatching { json.decodeFromString<List<String>>(attachmentPathsJson) }.getOrDefault(emptyList())
    val root = mindMapJson?.let { raw -> runCatching { json.decodeFromString<MindMapNode>(raw) }.getOrNull() }
    return NoteItem(
        id = id,
        title = title,
        contentMarkdown = contentMarkdown,
        folderId = folderId,
        kind = runCatching { NoteKind.valueOf(kind) }.getOrDefault(NoteKind.NOTE),
        pinned = pinned,
        attachmentPaths = attachments,
        voiceMemoPath = voiceMemoPath,
        voiceDurationMs = voiceDurationMs,
        mindMapRoot = root,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
    )
}

private fun NoteItem.toEntity(json: Json) = NoteEntity(
    id = id,
    title = title,
    contentMarkdown = contentMarkdown,
    folderId = folderId,
    kind = kind.name,
    pinned = pinned,
    attachmentPathsJson = json.encodeToString(attachmentPaths),
    voiceMemoPath = voiceMemoPath,
    voiceDurationMs = voiceDurationMs,
    mindMapJson = mindMapRoot?.let { json.encodeToString(it) },
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun TodoListEntity.toDomain() = TodoList(
    id = id,
    title = title,
    kind = runCatching { TodoListKind.valueOf(kind) }.getOrDefault(TodoListKind.TODO),
    sortOrder = sortOrder,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun TodoList.toEntity() = TodoListEntity(
    id = id,
    title = title,
    kind = kind.name,
    sortOrder = sortOrder,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun TodoItemEntity.toDomain() = TodoItem(
    id = id,
    listId = listId,
    title = title,
    note = note,
    quantity = quantity,
    completed = completed,
    priority = priority,
    dueAtEpochMs = dueAtEpochMs,
    sortOrder = sortOrder,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun TodoItem.toEntity() = TodoItemEntity(
    id = id,
    listId = listId,
    title = title,
    note = note,
    quantity = quantity,
    completed = completed,
    priority = priority,
    dueAtEpochMs = dueAtEpochMs,
    sortOrder = sortOrder,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun RecentLocalDocEntity.toDomain() = RecentLocalDoc(
    uriKey = uriKey,
    displayName = displayName,
    localPath = localPath,
    mimeType = mimeType,
    docKind = runCatching { LocalDocKind.valueOf(docKind) }.getOrDefault(LocalDocKind.PDF),
    fileSize = fileSize,
    lastPage = lastPage,
    totalPages = totalPages,
    lastOpenedEpochMs = lastOpenedEpochMs,
)

private fun RecentLocalDoc.toEntity() = RecentLocalDocEntity(
    uriKey = uriKey,
    displayName = displayName,
    localPath = localPath,
    mimeType = mimeType,
    docKind = docKind.name,
    fileSize = fileSize,
    lastPage = lastPage,
    totalPages = totalPages,
    lastOpenedEpochMs = lastOpenedEpochMs,
)
