package com.cloudshelf.reader.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.cloudshelf.reader.core.design.GlassSurfaceCard
import com.cloudshelf.reader.domain.model.LocalDocKind
import com.cloudshelf.reader.domain.model.RecentLocalDoc
import com.cloudshelf.reader.feature.common.BookCard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onBookClick: (String) -> Unit,
    onOpenLocalDoc: (RecentLocalDoc) -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenNotes: () -> Unit = {},
    onOpenTodos: () -> Unit = {},
    onOpenOffline: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showThoughtDialog by remember { mutableStateOf(false) }

    val openDocPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.openLocalUri(
                uri = uri,
                onReady = onOpenLocalDoc,
                onError = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
            )
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text("CloudShelf", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = {
                        openDocPicker.launch(
                            arrayOf(
                                "application/pdf",
                                "application/msword",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.oasis.opendocument.text",
                                "application/rtf",
                                "application/vnd.ms-excel",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.oasis.opendocument.spreadsheet",
                                "text/csv",
                                "text/tab-separated-values",
                                "application/vnd.ms-powerpoint",
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                "application/epub+zip",
                                "text/*",
                                "image/*",
                            )
                        )
                    }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Open local file")
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Default.Search, contentDescription = "Search catalogue")
                    }
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh catalogue")
                    }
                }
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.syncState.isSyncing,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Quick Workspace Strip
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AssistChip(
                                    onClick = {
                                        openDocPicker.launch(arrayOf("*/*"))
                                    },
                                    label = { Text("Open File") },
                                    leadingIcon = { Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp)) }
                                )
                                AssistChip(
                                    onClick = onOpenScanner,
                                    label = { Text("Scan") },
                                    leadingIcon = { Icon(Icons.Default.DocumentScanner, null, Modifier.size(18.dp)) }
                                )
                                AssistChip(
                                    onClick = onOpenTools,
                                    label = { Text("PDF & Office Tools") },
                                    leadingIcon = { Icon(Icons.Default.Build, null, Modifier.size(18.dp)) }
                                )
                                AssistChip(
                                    onClick = onOpenNotes,
                                    label = { Text("Notes") },
                                    leadingIcon = { Icon(Icons.Default.EditNote, null, Modifier.size(18.dp)) }
                                )
                                AssistChip(
                                    onClick = onOpenTodos,
                                    label = { Text("Tasks") },
                                    leadingIcon = { Icon(Icons.Default.Checklist, null, Modifier.size(18.dp)) }
                                )
                                AssistChip(
                                    onClick = onOpenCategories,
                                    label = { Text("Categories") },
                                    leadingIcon = { Icon(Icons.Default.Category, null, Modifier.size(18.dp)) }
                                )
                                AssistChip(
                                    onClick = onOpenOffline,
                                    label = { Text("Offline Vault") },
                                    leadingIcon = { Icon(Icons.Default.CloudOff, null, Modifier.size(18.dp)) }
                                )
                            }
                        }

                        // Thought of the Day
                        state.thought?.let { thought ->
                            item {
                                GlassSurfaceCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { showThoughtDialog = true },
                                    contentPadding = PaddingValues(14.dp)
                                ) {
                                    Text(
                                        text = "Thought of the Day",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "\"${thought.quote}\"",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = thought.savedReflection?.takeIf { it.isNotBlank() } ?: thought.reflection,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        state.syncState.lastError?.let { err ->
                            item {
                                Text(
                                    text = "Sync note: $err",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        // Recent Local Documents
                        if (state.recentLocalDocs.isNotEmpty()) {
                            item {
                                Text(
                                    "Recent Local Documents",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                            item {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(state.recentLocalDocs, key = { it.uriKey }) { doc ->
                                        GlassSurfaceCard(
                                            modifier = Modifier.width(210.dp),
                                            cornerRadius = 18.dp,
                                            contentPadding = PaddingValues(12.dp),
                                            onClick = { onOpenLocalDoc(doc) }
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = localDocIcon(doc.docKind),
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = doc.docKind.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = { viewModel.removeRecentLocalDoc(doc.uriKey) },
                                                    modifier = Modifier.size(22.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Close,
                                                        contentDescription = "Remove recent",
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = doc.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (doc.totalPages > 0) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = "Page ${doc.lastPage + 1} of ${doc.totalPages}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Continue Reading (CloudShelf catalogue)
                        if (state.continueReading.isNotEmpty()) {
                            item {
                                Text(
                                    "Continue Reading",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }

                            items(
                                items = state.continueReading,
                                key = { "continue:${it.first.id}" }
                            ) { (book, _) ->
                                BookCard(
                                    book = book,
                                    onClick = { onBookClick(book.id) }
                                )
                            }
                        }

                        // Featured
                        if (state.featured.isNotEmpty()) {
                            item {
                                Text(
                                    "Featured",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }

                            items(
                                items = state.featured,
                                key = { "featured:${it.id}" }
                            ) { book ->
                                BookCard(
                                    book = book,
                                    onClick = { onBookClick(book.id) }
                                )
                            }
                        }

                        // Library
                        item {
                            Text(
                                "Catalogue Library",
                                style = MaterialTheme.typography.titleLarge
                            )
                        }

                        if (state.recentlyAdded.isEmpty()) {
                            item {
                                Text(
                                    text = "No catalogue books yet. Upload PDFs to GitHub Releases and add entries to catalogue.json, or open any local document above.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else {
                            items(
                                items = state.recentlyAdded,
                                key = { "library:${it.id}" }
                            ) { book ->
                                BookCard(
                                    book = book,
                                    onClick = { onBookClick(book.id) }
                                )
                            }
                        }

                        item {
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }

    if (showThoughtDialog && state.thought != null) {
        val current = state.thought!!
        var reflectionDraft by remember(current.epochDay) { mutableStateOf(current.savedReflection.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showThoughtDialog = false },
            title = { Text("Thought of the Day") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("\"${current.quote}\"", style = MaterialTheme.typography.titleSmall)
                    Text(current.reflection, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = reflectionDraft,
                        onValueChange = { reflectionDraft = it },
                        label = { Text("Personal reflection") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveReflection(current.epochDay, reflectionDraft)
                    showThoughtDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showThoughtDialog = false }) { Text("Close") }
            }
        )
    }
}

private fun localDocIcon(kind: LocalDocKind) = when (kind) {
    LocalDocKind.PDF -> Icons.Default.PictureAsPdf
    LocalDocKind.SHEETS -> Icons.Default.TableChart
    LocalDocKind.SLIDES -> Icons.Default.Slideshow
    LocalDocKind.IMAGE -> Icons.Default.Image
    else -> Icons.Default.Description
}
