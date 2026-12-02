package com.cloudshelf.reader.feature.todo

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudshelf.reader.MainActivity
import com.cloudshelf.reader.R
import com.cloudshelf.reader.core.common.CloudShelfLaunchExtras
import com.cloudshelf.reader.core.design.GlassSettings
import com.cloudshelf.reader.core.security.AppLockHelper
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.TodoItem
import com.cloudshelf.reader.domain.model.TodoList
import com.cloudshelf.reader.domain.model.TodoListKind
import com.cloudshelf.reader.feature.widgets.CloudShelfWidgets
import com.cloudshelf.reader.ui.theme.CloudShelfTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Translucent floating Quick To-Do overlay opened from [QuickTodoTileService] or shortcuts.
 * Persists directly to CloudShelf's Room-backed [ProductivityRepository], refreshes widgets,
 * and enforces [AppLockHelper] before showing task contents when App Lock is enabled.
 */
@AndroidEntryPoint
class QuickTodoActivity : ComponentActivity() {

    @Inject lateinit var repo: ProductivityRepository

    private var ready by mutableStateOf(false)
    private var selectedListId by mutableStateOf<String?>(null)
    private var askingAuth = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)
        GlassSettings.load(this)
        val prefs = getSharedPreferences("cloudshelf_quick_todo", MODE_PRIVATE)
        selectedListId = prefs.getString(PREF_LAST_LIST, null)

        val needAuth = AppLockHelper.isAppLockEnabled(this) && AppLockHelper.canLock(this)
        if (!needAuth) ready = true

        applyBehindBlur(32)

        setContent {
            CloudShelfTheme {
                QuickTodoOverlay(
                    ready = ready,
                    repo = repo,
                    selectedListId = selectedListId,
                    onSelectList = { id ->
                        selectedListId = id
                        prefs.edit().putString(PREF_LAST_LIST, id).apply()
                    },
                    onToggleItem = { item ->
                        repo.toggleTodoItem(item)
                        CloudShelfWidgets.refreshAll(this@QuickTodoActivity)
                    },
                    onAddItem = { listId, title ->
                        if (title.isNotBlank()) {
                            repo.saveTodoItem(TodoItem(id = "", listId = listId, title = title.trim()))
                            CloudShelfWidgets.refreshAll(this@QuickTodoActivity)
                        }
                    },
                    onDeleteItem = { itemId ->
                        repo.deleteTodoItem(itemId)
                        CloudShelfWidgets.refreshAll(this@QuickTodoActivity)
                    },
                    onCreateList = { title ->
                        val created = repo.saveList(TodoList(id = "", title = title.trim(), kind = TodoListKind.TODO))
                        selectedListId = created.id
                        prefs.edit().putString(PREF_LAST_LIST, created.id).apply()
                    },
                    onOpenInApp = { openInMainApp() },
                    onDismiss = { finishQuietly() }
                )
            }
        }

        if (needAuth) {
            window.decorView.post {
                if (!askingAuth) {
                    askingAuth = true
                    AppLockHelper.authenticate(
                        activity = this,
                        title = getString(R.string.lock_unlock_title),
                        onCancelled = {
                            askingAuth = false
                            finishQuietly()
                        },
                        onAuthenticated = {
                            askingAuth = false
                            ready = true
                        }
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !askingAuth && !isFinishing) {
            finishQuietly()
        }
    }

    private fun openInMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(CloudShelfLaunchExtras.EXTRA_TARGET_TAB, "todos")
        }
        runCatching { startActivity(intent) }
        finishQuietly()
    }

    private fun finishQuietly() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun applyBehindBlur(radius: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val wm = getSystemService(WindowManager::class.java) ?: return
        if (!wm.isCrossWindowBlurEnabled) return
        if (radius > 0) window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        val lp = window.attributes
        if (lp.blurBehindRadius != radius) {
            lp.blurBehindRadius = radius
            window.attributes = lp
        }
    }

    companion object {
        private const val PREF_LAST_LIST = "last_list_id"
    }
}

@Composable
private fun QuickTodoOverlay(
    ready: Boolean,
    repo: ProductivityRepository,
    selectedListId: String?,
    onSelectList: (String) -> Unit,
    onToggleItem: suspend (TodoItem) -> Unit,
    onAddItem: suspend (String, String) -> Unit,
    onDeleteItem: suspend (String) -> Unit,
    onCreateList: suspend (String) -> Unit,
    onOpenInApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lists by repo.observeAllLists().collectAsState(initial = emptyList())
    var activeListId by remember(selectedListId, lists) {
        mutableStateOf(
            lists.firstOrNull { it.id == selectedListId }?.id ?: lists.firstOrNull()?.id
        )
    }
    var items by remember { mutableStateOf<List<TodoItem>>(emptyList()) }
    var draftTask by remember { mutableStateOf("") }
    var showNewListInput by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (lists.isEmpty()) {
            val def = repo.ensureDefaultTodoList()
            if (activeListId == null) {
                activeListId = def.id
                onSelectList(def.id)
            }
        }
    }

    LaunchedEffect(activeListId) {
        val target = activeListId ?: return@LaunchedEffect
        repo.observeItems(target).collectLatest { items = it }
    }

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.ime))
            .padding(14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (!ready) return@Box

        Surface(
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .clickable(remember { MutableInteractionSource() }, null) {}
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.quick_todo_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onOpenInApp) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text("Open App")
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    lists.forEach { list ->
                        FilterChip(
                            selected = list.id == activeListId,
                            onClick = {
                                activeListId = list.id
                                onSelectList(list.id)
                            },
                            label = { Text(list.title) }
                        )
                    }
                    FilterChip(
                        selected = showNewListInput,
                        onClick = { showNewListInput = !showNewListInput },
                        label = { Text("+ List") }
                    )
                }

                if (showNewListInput) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newListName,
                            onValueChange = { newListName = it },
                            label = { Text("New list name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val name = newListName.trim()
                                if (name.isNotEmpty()) {
                                    scope.launch { onCreateList(name) }
                                    newListName = ""
                                    showNewListInput = false
                                }
                            },
                            enabled = newListName.isNotBlank()
                        ) { Text("Create") }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = draftTask,
                        onValueChange = { draftTask = it },
                        label = { Text("Add quick task") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val listId = activeListId ?: return@KeyboardActions
                                val text = draftTask.trim()
                                if (text.isNotEmpty()) {
                                    scope.launch { onAddItem(listId, text) }
                                    draftTask = ""
                                }
                            }
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val listId = activeListId ?: return@IconButton
                            val text = draftTask.trim()
                            if (text.isNotEmpty()) {
                                scope.launch { onAddItem(listId, text) }
                                draftTask = ""
                            }
                        },
                        enabled = draftTask.isNotBlank() && activeListId != null
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add task")
                    }
                }

                if (items.isEmpty()) {
                    Text(
                        text = "All clear! Add a task above or switch lists.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(items, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { scope.launch { onToggleItem(item) } }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = item.completed,
                                    onCheckedChange = { scope.launch { onToggleItem(item) } }
                                )
                                Text(
                                    text = item.title,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { scope.launch { onDeleteItem(item.id) } }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
