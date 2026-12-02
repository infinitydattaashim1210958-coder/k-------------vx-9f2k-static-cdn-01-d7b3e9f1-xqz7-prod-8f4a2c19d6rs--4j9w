package com.cloudshelf.reader.feature.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.cloudshelf.reader.MainActivity
import com.cloudshelf.reader.R
import com.cloudshelf.reader.core.common.CloudShelfLaunchExtras
import com.cloudshelf.reader.core.security.AppLockHelper
import com.cloudshelf.reader.data.repository.ProductivityRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetRepositoryEntryPoint {
    fun productivityRepository(): ProductivityRepository
}

object CloudShelfWidgets {
    fun refreshAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context) ?: return
        val providers = listOf(
            NotesWidgetProvider::class.java,
            ThoughtWidgetProvider::class.java,
            TodoWidgetProvider::class.java,
            RecentDocsWidgetProvider::class.java,
        )
        providers.forEach { cls ->
            val ids = mgr.getAppWidgetIds(ComponentName(context, cls))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, cls).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }

    internal fun repo(context: Context): ProductivityRepository {
        return EntryPointAccessors
            .fromApplication(context.applicationContext, WidgetRepositoryEntryPoint::class.java)
            .productivityRepository()
    }
}

class NotesWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        Thread {
            try {
                val repo = CloudShelfWidgets.repo(context)
                val lockedIds = AppLockHelper.lockedNoteIds(context)
                val notes = runBlocking { repo.observeNotes().first().take(3) }
                val lines = notes.map { note ->
                    if (note.id in lockedIds) {
                        "[Locked] ${note.title.ifBlank { "Private Note" }}"
                    } else {
                        val prefix = if (note.pinned) "[Pinned] " else ""
                        "$prefix${note.title.ifBlank { "Untitled Note" }}"
                    }
                }
                val clickIntent = PendingIntent.getActivity(
                    context,
                    101,
                    Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(CloudShelfLaunchExtras.EXTRA_TARGET_TAB, "notes")
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                appWidgetIds.forEach { id ->
                    val views = RemoteViews(context.packageName, R.layout.widget_notes)
                    views.setOnClickPendingIntent(R.id.widget_notes_root, clickIntent)
                    views.setTextViewText(R.id.widget_notes_item_1, lines.getOrElse(0) { "Tap to create a note in CloudShelf" })
                    views.setTextViewText(R.id.widget_notes_item_2, lines.getOrElse(1) { "" })
                    views.setTextViewText(R.id.widget_notes_item_3, lines.getOrElse(2) { "" })
                    appWidgetManager.updateAppWidget(id, views)
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }
}

class ThoughtWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val repo = CloudShelfWidgets.repo(context)
        val thought = repo.thoughtForToday()
        val clickIntent = PendingIntent.getActivity(
            context,
            102,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(CloudShelfLaunchExtras.EXTRA_TARGET_TAB, "notes")
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_thought)
            views.setOnClickPendingIntent(R.id.widget_thought_root, clickIntent)
            views.setTextViewText(R.id.widget_thought_quote, "\"${thought.quote}\"")
            views.setTextViewText(
                R.id.widget_thought_prompt,
                thought.savedReflection?.takeIf { it.isNotBlank() } ?: thought.reflection,
            )
            appWidgetManager.updateAppWidget(id, views)
        }
    }
}

class TodoWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE_TODO) {
            val itemId = intent.getStringExtra(EXTRA_ITEM_ID)
            if (!itemId.isNullOrBlank()) {
                val pendingResult = goAsync()
                Thread {
                    try {
                        val repo = CloudShelfWidgets.repo(context)
                        runBlocking {
                            val item = repo.observeAllItems().first().find { it.id == itemId }
                            if (item != null) {
                                repo.toggleTodoItem(item)
                            }
                        }
                        val mgr = AppWidgetManager.getInstance(context)
                        val ids = mgr.getAppWidgetIds(ComponentName(context, TodoWidgetProvider::class.java))
                        updateWidgets(context, mgr, ids)
                    } finally {
                        pendingResult.finish()
                    }
                }.start()
                return
            }
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        Thread {
            try {
                updateWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    private fun updateWidgets(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val repo = CloudShelfWidgets.repo(context)
        val items = runBlocking { repo.getIncompleteItemsSnapshot(limit = 4) }

        val openTodosIntent = PendingIntent.getActivity(
            context,
            103,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(CloudShelfLaunchExtras.EXTRA_TARGET_TAB, "todos")
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val rows = listOf(
            Triple(R.id.widget_todo_row_1, R.id.widget_todo_check_1, R.id.widget_todo_text_1),
            Triple(R.id.widget_todo_row_2, R.id.widget_todo_check_2, R.id.widget_todo_text_2),
            Triple(R.id.widget_todo_row_3, R.id.widget_todo_check_3, R.id.widget_todo_text_3),
            Triple(R.id.widget_todo_row_4, R.id.widget_todo_check_4, R.id.widget_todo_text_4),
        )

        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_todo)
            views.setOnClickPendingIntent(R.id.widget_todo_header, openTodosIntent)
            views.setViewVisibility(R.id.widget_todo_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            if (items.isEmpty()) {
                views.setOnClickPendingIntent(R.id.widget_todo_empty, openTodosIntent)
            }

            rows.forEachIndexed { idx, (rowId, checkId, textId) ->
                val item = items.getOrNull(idx)
                if (item == null) {
                    views.setViewVisibility(rowId, View.GONE)
                } else {
                    views.setViewVisibility(rowId, View.VISIBLE)
                    views.setTextViewText(checkId, if (item.completed) "[x]" else "[ ]")
                    views.setTextViewText(textId, item.title)
                    val togglePending = PendingIntent.getBroadcast(
                        context,
                        2000 + idx + id * 10,
                        Intent(context, TodoWidgetProvider::class.java).apply {
                            action = ACTION_TOGGLE_TODO
                            putExtra(EXTRA_ITEM_ID, item.id)
                        },
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    views.setOnClickPendingIntent(rowId, togglePending)
                }
            }
            appWidgetManager.updateAppWidget(id, views)
        }
    }

    companion object {
        private const val ACTION_TOGGLE_TODO = "com.cloudshelf.reader.widget.ACTION_TOGGLE_TODO"
        private const val EXTRA_ITEM_ID = "item_id"
    }
}

class RecentDocsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        Thread {
            try {
                val repo = CloudShelfWidgets.repo(context)
                val recent = runBlocking { repo.getRecentLocalDocsSnapshot(limit = 3) }
                val textIds = listOf(
                    R.id.widget_recent_item_1,
                    R.id.widget_recent_item_2,
                    R.id.widget_recent_item_3,
                )
                val homeIntent = PendingIntent.getActivity(
                    context,
                    104,
                    Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(CloudShelfLaunchExtras.EXTRA_TARGET_TAB, "home")
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )

                appWidgetIds.forEach { id ->
                    val views = RemoteViews(context.packageName, R.layout.widget_recent_docs)
                    views.setOnClickPendingIntent(R.id.widget_recent_header, homeIntent)
                    textIds.forEachIndexed { idx, viewId ->
                        val doc = recent.getOrNull(idx)
                        if (doc == null) {
                            views.setTextViewText(viewId, if (idx == 0) "No recent documents yet" else "")
                            views.setOnClickPendingIntent(viewId, homeIntent)
                        } else {
                            val pageBadge = if (doc.totalPages > 0) " (p.${doc.lastPage + 1}/${doc.totalPages})" else ""
                            views.setTextViewText(viewId, "${doc.displayName}$pageBadge")
                            val docIntent = PendingIntent.getActivity(
                                context,
                                3000 + idx + id * 10,
                                Intent(context, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    putExtra(CloudShelfLaunchExtras.EXTRA_STAGED_PATH, doc.localPath)
                                    putExtra(CloudShelfLaunchExtras.EXTRA_DOC_KIND, doc.docKind.name)
                                    putExtra(CloudShelfLaunchExtras.EXTRA_DOC_TITLE, doc.displayName)
                                    putExtra(CloudShelfLaunchExtras.EXTRA_URI_KEY, doc.uriKey)
                                },
                                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                            )
                            views.setOnClickPendingIntent(viewId, docIntent)
                        }
                    }
                    appWidgetManager.updateAppWidget(id, views)
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }
}
