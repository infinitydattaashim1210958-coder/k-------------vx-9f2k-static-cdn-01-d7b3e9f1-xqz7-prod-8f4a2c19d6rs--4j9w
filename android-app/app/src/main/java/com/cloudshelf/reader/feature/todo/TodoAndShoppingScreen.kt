package com.cloudshelf.reader.feature.todo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.TodoItem
import com.cloudshelf.reader.domain.model.TodoList
import com.cloudshelf.reader.domain.model.TodoListKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodoAndShoppingViewModel @Inject constructor(
    private val repo: ProductivityRepository
) : ViewModel() {

    private val _activeKind = MutableStateFlow(TodoListKind.TODO)
    val activeKind: StateFlow<TodoListKind> = _activeKind.asStateFlow()

    val lists: StateFlow<List<TodoList>> = _activeKind.flatMapLatest { kind ->
        if (kind == TodoListKind.TODO) repo.observeTodoLists() else repo.observeShoppingLists()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedListId = MutableStateFlow<String?>(null)
    val selectedListId: StateFlow<String?> = _selectedListId.asStateFlow()

    val items: StateFlow<List<TodoItem>> = _selectedListId.flatMapLatest { listId ->
        if (listId == null) flowOf(emptyList()) else repo.observeItems(listId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            val todoDefault = repo.ensureDefaultTodoList()
            repo.ensureDefaultShoppingList()
            _selectedListId.value = todoDefault.id
        }
    }

    fun setKind(kind: TodoListKind) {
        _activeKind.value = kind
        viewModelScope.launch {
            val defaultList = if (kind == TodoListKind.TODO) {
                repo.ensureDefaultTodoList()
            } else {
                repo.ensureDefaultShoppingList()
            }
            _selectedListId.value = defaultList.id
        }
    }

    fun selectList(id: String) {
        _selectedListId.value = id
    }

    fun createList(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val created = repo.saveList(TodoList(id = "", title = title.trim(), kind = _activeKind.value))
            _selectedListId.value = created.id
        }
    }

    fun addItem(title: String, quantity: String?) {
        val listId = _selectedListId.value ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            repo.saveTodoItem(
                TodoItem(
                    id = "",
                    listId = listId,
                    title = title.trim(),
                    quantity = quantity?.takeIf { it.isNotBlank() }?.trim()
                )
            )
        }
    }

    fun toggleItem(item: TodoItem) {
        viewModelScope.launch { repo.toggleTodoItem(item) }
    }

    fun deleteItem(itemId: String) {
        viewModelScope.launch { repo.deleteTodoItem(itemId) }
    }

    fun clearCompleted() {
        val listId = _selectedListId.value ?: return
        viewModelScope.launch { repo.clearCompleted(listId) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoAndShoppingScreen(
    onBack: () -> Unit,
    viewModel: TodoAndShoppingViewModel = hiltViewModel()
) {
    val activeKind by viewModel.activeKind.collectAsState()
    val lists by viewModel.lists.collectAsState()
    val selectedListId by viewModel.selectedListId.collectAsState()
    val items by viewModel.items.collectAsState()

    var newItemTitle by remember { mutableStateOf("") }
    var newItemQty by remember { mutableStateOf("") }
    var showNewListDialog by remember { mutableStateOf(false) }
    var newListTitle by remember { mutableStateOf("") }

    LaunchedEffect(lists, selectedListId) {
        if (lists.isNotEmpty() && lists.none { it.id == selectedListId }) {
            viewModel.selectList(lists.first().id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("To-Do & Shopping Lists") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showNewListDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "New list")
                    }
                    IconButton(onClick = { viewModel.clearCompleted() }) {
                        Icon(Icons.Default.CleaningServices, contentDescription = "Clear completed")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = if (activeKind == TodoListKind.TODO) 0 else 1) {
                Tab(
                    selected = activeKind == TodoListKind.TODO,
                    onClick = { viewModel.setKind(TodoListKind.TODO) },
                    text = { Text("To-Do Lists") },
                    icon = { Icon(Icons.Default.TaskAlt, contentDescription = null) }
                )
                Tab(
                    selected = activeKind == TodoListKind.SHOPPING,
                    onClick = { viewModel.setKind(TodoListKind.SHOPPING) },
                    text = { Text("Shopping Lists") },
                    icon = { Icon(Icons.Default.ShoppingCart, contentDescription = null) }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                lists.forEach { list ->
                    FilterChip(
                        selected = list.id == selectedListId,
                        onClick = { viewModel.selectList(list.id) },
                        label = { Text(list.title) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newItemTitle,
                    onValueChange = { newItemTitle = it },
                    label = { Text(if (activeKind == TodoListKind.SHOPPING) "Item name" else "New task") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                if (activeKind == TodoListKind.SHOPPING) {
                    OutlinedTextField(
                        value = newItemQty,
                        onValueChange = { newItemQty = it },
                        label = { Text("Qty") },
                        singleLine = true,
                        modifier = Modifier.weight(0.45f)
                    )
                }
                Button(
                    onClick = {
                        viewModel.addItem(newItemTitle, newItemQty.takeIf { activeKind == TodoListKind.SHOPPING })
                        newItemTitle = ""
                        newItemQty = ""
                    },
                    enabled = newItemTitle.isNotBlank()
                ) {
                    Text("Add")
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.id }) { item ->
                    Surface(
                        tonalElevation = 1.dp,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.toggleItem(item) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.completed,
                                onCheckedChange = { viewModel.toggleItem(item) }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None
                                )
                                if (!item.quantity.isNullOrBlank()) {
                                    Text("Qty: ${item.quantity}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            IconButton(onClick = { viewModel.deleteItem(item.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete item")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewListDialog) {
        AlertDialog(
            onDismissRequest = { showNewListDialog = false },
            title = { Text("New ${if (activeKind == TodoListKind.SHOPPING) "Shopping" else "To-Do"} List") },
            text = {
                OutlinedTextField(
                    value = newListTitle,
                    onValueChange = { newListTitle = it },
                    label = { Text("List title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createList(newListTitle)
                    newListTitle = ""
                    showNewListDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewListDialog = false }) { Text("Cancel") }
            }
        )
    }
}
