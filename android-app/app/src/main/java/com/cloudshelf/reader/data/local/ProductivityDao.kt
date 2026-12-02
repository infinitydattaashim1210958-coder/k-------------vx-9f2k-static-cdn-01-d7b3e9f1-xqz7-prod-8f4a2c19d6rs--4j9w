package com.cloudshelf.reader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductivityDao {
    // --- Note Folders ---
    @Query("SELECT * FROM note_folders ORDER BY name ASC")
    fun observeFolders(): Flow<List<NoteFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: NoteFolderEntity)

    @Query("DELETE FROM note_folders WHERE id = :folderId")
    suspend fun deleteFolder(folderId: String)

    // --- Notes ---
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAtEpochMs DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE folderId = :folderId ORDER BY pinned DESC, updatedAtEpochMs DESC")
    fun observeNotesByFolder(folderId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :noteId LIMIT 1")
    suspend fun getNoteById(noteId: String): NoteEntity?

    @Query("SELECT * FROM notes WHERE kind = 'VOICE' ORDER BY updatedAtEpochMs DESC")
    fun observeVoiceMemos(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE title LIKE '%' || :query || '%' OR contentMarkdown LIKE '%' || :query || '%' ORDER BY updatedAtEpochMs DESC")
    fun searchNotes(query: String): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :noteId")
    suspend fun deleteNote(noteId: String)

    @Query("UPDATE notes SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearNotesFolder(folderId: String)

    @Transaction
    suspend fun deleteFolderAndDetachNotes(folderId: String) {
        clearNotesFolder(folderId)
        deleteFolder(folderId)
    }

    // --- To-Do & Shopping Lists ---
    @Query("SELECT * FROM todo_lists WHERE kind = :kind ORDER BY sortOrder ASC, updatedAtEpochMs DESC")
    fun observeListsByKind(kind: String): Flow<List<TodoListEntity>>

    @Query("SELECT * FROM todo_lists ORDER BY sortOrder ASC, updatedAtEpochMs DESC")
    fun observeAllLists(): Flow<List<TodoListEntity>>

    @Query("SELECT * FROM todo_lists WHERE id = :listId LIMIT 1")
    suspend fun getListById(listId: String): TodoListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertList(list: TodoListEntity)

    @Query("DELETE FROM todo_lists WHERE id = :listId")
    suspend fun deleteListOnly(listId: String)

    @Query("SELECT * FROM todo_items WHERE listId = :listId ORDER BY completed ASC, sortOrder ASC, updatedAtEpochMs DESC")
    fun observeItems(listId: String): Flow<List<TodoItemEntity>>

    @Query("SELECT * FROM todo_items WHERE listId = :listId ORDER BY completed ASC, sortOrder ASC")
    suspend fun getItemsOnce(listId: String): List<TodoItemEntity>

    @Query("SELECT * FROM todo_items ORDER BY completed ASC, sortOrder ASC, updatedAtEpochMs DESC")
    fun observeAllItems(): Flow<List<TodoItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: TodoItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<TodoItemEntity>)

    @Query("DELETE FROM todo_items WHERE id = :itemId")
    suspend fun deleteItem(itemId: String)

    @Query("DELETE FROM todo_items WHERE listId = :listId")
    suspend fun deleteItemsInList(listId: String)

    @Query("DELETE FROM todo_items WHERE listId = :listId AND completed = 1")
    suspend fun clearCompletedItems(listId: String)

    @Transaction
    suspend fun deleteListWithItems(listId: String) {
        deleteItemsInList(listId)
        deleteListOnly(listId)
    }

    // --- Recent Local Docs ---
    @Query("SELECT * FROM recent_local_docs ORDER BY lastOpenedEpochMs DESC LIMIT 30")
    fun observeRecentLocalDocs(): Flow<List<RecentLocalDocEntity>>

    @Query("SELECT * FROM recent_local_docs ORDER BY lastOpenedEpochMs DESC LIMIT :limit")
    suspend fun getRecentLocalDocsOnce(limit: Int = 8): List<RecentLocalDocEntity>

    @Query("SELECT * FROM recent_local_docs WHERE uriKey = :uriKey LIMIT 1")
    suspend fun getRecentLocalDoc(uriKey: String): RecentLocalDocEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecentLocalDoc(doc: RecentLocalDocEntity)

    @Query("DELETE FROM recent_local_docs WHERE uriKey = :uriKey")
    suspend fun deleteRecentLocalDoc(uriKey: String)

    // --- Digital IDs ---
    @Query("SELECT * FROM digital_ids ORDER BY createdAtEpochMs DESC")
    fun observeDigitalIds(): Flow<List<DigitalIdEntity>>

    @Query("SELECT * FROM digital_ids WHERE isTrusted = 1 ORDER BY displayName ASC")
    suspend fun getTrustedDigitalIdsOnce(): List<DigitalIdEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDigitalId(id: DigitalIdEntity)

    @Query("DELETE FROM digital_ids WHERE id = :id")
    suspend fun deleteDigitalId(id: String)
}
