package com.cloudshelf.reader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cloudshelf.reader.core.common.CloudShelfLaunchExtras
import com.cloudshelf.reader.core.design.CloudShelfWallpaperHost
import com.cloudshelf.reader.core.design.GlassSettings
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.core.security.AppLockHelper
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.LocalDocKind
import com.cloudshelf.reader.domain.model.RecentLocalDoc
import com.cloudshelf.reader.feature.bookdetail.BookDetailScreen
import com.cloudshelf.reader.feature.categories.CategoriesScreen
import com.cloudshelf.reader.feature.home.HomeScreen
import com.cloudshelf.reader.feature.library.LibraryScreen
import com.cloudshelf.reader.feature.notes.NoteEditorScreen
import com.cloudshelf.reader.feature.notes.NotesHubScreen
import com.cloudshelf.reader.feature.offline.OfflineScreen
import com.cloudshelf.reader.feature.pdfeditor.PdfPageOrganizerScreen
import com.cloudshelf.reader.feature.pdfeditor.PdfToolsScreen
import com.cloudshelf.reader.feature.photoeditor.PhotoEditorScreen
import com.cloudshelf.reader.feature.presentation.PresentationScreen
import com.cloudshelf.reader.feature.reader.PdfReaderScreen
import com.cloudshelf.reader.feature.scanner.DocumentScannerScreen
import com.cloudshelf.reader.feature.search.SearchScreen
import com.cloudshelf.reader.feature.settings.SettingsScreen
import com.cloudshelf.reader.feature.spreadsheet.SpreadsheetScreen
import com.cloudshelf.reader.feature.todo.TodoAndShoppingScreen
import com.cloudshelf.reader.feature.voice.VoiceMemoScreen
import com.cloudshelf.reader.feature.widgets.CloudShelfWidgets
import com.cloudshelf.reader.feature.word.WordDocumentScreen
import com.cloudshelf.reader.ui.theme.CloudShelfTheme
import com.cloudshelf.reader.ui.theme.cloudColors
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var productivityRepository: ProductivityRepository

    private val pendingIntentState = mutableStateOf<Intent?>(null)
    private val appUnlocked = mutableStateOf(true)
    private var promptActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GlassSettings.load(this)
        pendingIntentState.value = intent
        val needLock = AppLockHelper.isAppLockEnabled(this) && AppLockHelper.canLock(this)
        appUnlocked.value = !needLock
        enableEdgeToEdge()
        setContent {
            CloudShelfTheme {
                CloudShelfWallpaperHost {
                    if (appUnlocked.value) {
                        CloudShelfRootScreen(
                            productivityRepository = productivityRepository,
                            pendingIntent = pendingIntentState.value,
                            onConsumeIntent = { pendingIntentState.value = null }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Text("CloudShelf is locked", style = MaterialTheme.typography.titleLarge)
                                Button(onClick = { triggerAppLockPrompt() }) {
                                    Text("Unlock")
                                }
                            }
                        }
                    }
                }
            }
        }
        if (needLock) {
            window.decorView.post { triggerAppLockPrompt() }
        }
    }

    private fun triggerAppLockPrompt() {
        if (promptActive) return
        promptActive = true
        AppLockHelper.authenticate(
            activity = this,
            title = getString(R.string.lock_unlock_title),
            onCancelled = { promptActive = false },
            onAuthenticated = {
                promptActive = false
                appUnlocked.value = true
            }
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntentState.value = intent
    }
}

private enum class TopDestination(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Default.Home),
    LIBRARY("library", "Library", Icons.Default.LibraryBooks),
    TOOLS("tools", "Tools", Icons.Default.Build),
    NOTES("notes", "Notes", Icons.Default.EditNote),
    SETTINGS("settings", "Settings", Icons.Default.Settings)
}

@Composable
fun CloudShelfRootScreen(
    productivityRepository: ProductivityRepository? = null,
    pendingIntent: Intent? = null,
    onConsumeIntent: () -> Unit = {},
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in TopDestination.entries.map { it.route }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pendingIntent) {
        val intent = pendingIntent ?: return@LaunchedEffect
        val stagedPath = intent.getStringExtra(CloudShelfLaunchExtras.EXTRA_STAGED_PATH)
        val kindName = intent.getStringExtra(CloudShelfLaunchExtras.EXTRA_DOC_KIND)
        val title = intent.getStringExtra(CloudShelfLaunchExtras.EXTRA_DOC_TITLE).orEmpty()
        val targetTab = intent.getStringExtra(CloudShelfLaunchExtras.EXTRA_TARGET_TAB)
        val noteId = intent.getStringExtra(CloudShelfLaunchExtras.EXTRA_NOTE_ID)

        when {
            !stagedPath.isNullOrBlank() -> {
                val kind = kindName?.let { runCatching { LocalDocKind.valueOf(it) }.getOrNull() }
                    ?: DocumentUriHelper.detectDocKind(stagedPath)
                navigateToLocalDocument(
                    navController = navController,
                    filePath = stagedPath,
                    kind = kind,
                    title = title.ifBlank { File(stagedPath).name },
                )
            }
            !noteId.isNullOrBlank() -> {
                navController.navigate("note/${Uri.encode(noteId)}")
            }
            !targetTab.isNullOrBlank() -> {
                navController.navigate(targetTab) {
                    popUpTo(TopDestination.HOME.route) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
        onConsumeIntent()
    }

    fun stageAndOpenUri(uri: Uri, forcePhotoEditor: Boolean = false) {
        scope.launch {
            val stagedRes = withContext(Dispatchers.IO) {
                DocumentUriHelper.stageUri(context, uri)
            }
            stagedRes.onSuccess { staged ->
                if (productivityRepository != null) {
                    productivityRepository.recordRecentLocalDoc(
                        RecentLocalDoc(
                            uriKey = staged.uriKey,
                            displayName = staged.displayName,
                            localPath = staged.file.absolutePath,
                            mimeType = staged.mimeType,
                            docKind = if (forcePhotoEditor) LocalDocKind.IMAGE else staged.kind,
                            fileSize = staged.fileSize,
                        )
                    )
                    CloudShelfWidgets.refreshAll(context)
                }
                navigateToLocalDocument(
                    navController = navController,
                    filePath = staged.file.absolutePath,
                    kind = if (forcePhotoEditor) LocalDocKind.IMAGE else staged.kind,
                    title = staged.displayName,
                )
            }.onFailure { err ->
                snackbar.showSnackbar(err.message ?: "Unable to open selected file")
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = cloudColors.solidPanel.copy(alpha = 0.88f)
                ) {
                    TopDestination.entries.forEach { dest ->
                        NavigationBarItem(
                            selected = currentRoute == dest.route,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(TopDestination.HOME.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label, maxLines = 1) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopDestination.HOME.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(TopDestination.HOME.route) {
                HomeScreen(
                    onBookClick = { id -> navController.navigate("book/$id") },
                    onOpenLocalDoc = { doc ->
                        navigateToLocalDocument(navController, doc.localPath, doc.docKind, doc.displayName)
                    },
                    onOpenTools = { navController.navigate(TopDestination.TOOLS.route) },
                    onOpenScanner = { navController.navigate("scanner") },
                    onOpenNotes = { navController.navigate(TopDestination.NOTES.route) },
                    onOpenTodos = { navController.navigate("todos") },
                    onOpenOffline = { navController.navigate("offline") },
                    onOpenCategories = { navController.navigate("categories") },
                    onOpenSearch = { navController.navigate("search") },
                )
            }
            composable("categories") {
                CategoriesScreen()
            }
            composable("search") {
                SearchScreen(onBookClick = { id -> navController.navigate("book/$id") })
            }
            composable(TopDestination.LIBRARY.route) {
                LibraryScreen(
                    onBookClick = { id -> navController.navigate("book/$id") },
                    onOpenCategories = { navController.navigate("categories") },
                    onOpenSearch = { navController.navigate("search") },
                    onOpenOffline = { navController.navigate("offline") },
                )
            }
            composable("offline") {
                OfflineScreen(onBookClick = { id -> navController.navigate("reader/$id?offline=true") })
            }
            composable(TopDestination.TOOLS.route) {
                PdfToolsScreen(
                    onOpenOrganizer = { filePath ->
                        val route = if (filePath.isNullOrBlank()) {
                            "organizer"
                        } else {
                            "organizer?filePath=${Uri.encode(filePath)}"
                        }
                        navController.navigate(route)
                    },
                    onOpenScanner = { navController.navigate("scanner") },
                    onOpenPdfFile = { filePath, title ->
                        navigateToLocalDocument(navController, filePath, LocalDocKind.PDF, title)
                    },
                    onOpenOfficeOrLocalDoc = { uri -> stageAndOpenUri(uri, forcePhotoEditor = false) },
                    onOpenPhotoEditor = { uri -> stageAndOpenUri(uri, forcePhotoEditor = true) },
                )
            }
            composable("scanner") {
                DocumentScannerScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPdfInReader = { filePath, title ->
                        navigateToLocalDocument(navController, filePath, LocalDocKind.PDF, title)
                    },
                    onOpenOrganizer = { filePath ->
                        navController.navigate("organizer?filePath=${Uri.encode(filePath)}")
                    }
                )
            }
            composable(TopDestination.NOTES.route) {
                NotesHubScreen(
                    onOpenNote = { noteId -> navController.navigate("note/${Uri.encode(noteId)}") },
                    onOpenTodoShopping = { navController.navigate("todos") },
                    onOpenVoiceMemos = { navController.navigate("voice") },
                )
            }
            composable(TopDestination.SETTINGS.route) {
                SettingsScreen(
                    onOpenOfflineVault = { navController.navigate("offline") }
                )
            }
            composable(
                route = "book/{bookId}",
                arguments = listOf(navArgument("bookId") { type = NavType.StringType })
            ) {
                BookDetailScreen(
                    onRead = { id, offline ->
                        navController.navigate("reader/$id?offline=$offline")
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = "reader/{bookId}?offline={offline}&localPath={localPath}&title={title}",
                arguments = listOf(
                    navArgument("bookId") { type = NavType.StringType },
                    navArgument("offline") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument("localPath") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("title") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                )
            ) {
                PdfReaderScreen(
                    onBack = { navController.popBackStack() },
                    onOpenOrganizer = { filePath ->
                        navController.navigate("organizer?filePath=${Uri.encode(filePath)}")
                    }
                )
            }
            composable(
                route = "organizer?filePath={filePath}",
                arguments = listOf(
                    navArgument("filePath") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) {
                PdfPageOrganizerScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "word?filePath={filePath}&title={title}",
                arguments = listOf(
                    navArgument("filePath") { type = NavType.StringType },
                    navArgument("title") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = ""
                    }
                )
            ) {
                WordDocumentScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "sheet?filePath={filePath}&title={title}",
                arguments = listOf(
                    navArgument("filePath") { type = NavType.StringType },
                    navArgument("title") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = ""
                    }
                )
            ) {
                SpreadsheetScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "slides?filePath={filePath}&title={title}",
                arguments = listOf(
                    navArgument("filePath") { type = NavType.StringType },
                    navArgument("title") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = ""
                    }
                )
            ) {
                PresentationScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "photo?filePath={filePath}",
                arguments = listOf(
                    navArgument("filePath") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) {
                PhotoEditorScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "note/{noteId}",
                arguments = listOf(navArgument("noteId") { type = NavType.StringType })
            ) {
                NoteEditorScreen(
                    onBack = { navController.popBackStack() },
                    onEditPhoto = { filePath ->
                        navController.navigate("photo?filePath=${Uri.encode(filePath)}")
                    }
                )
            }
            composable("todos") {
                TodoAndShoppingScreen(onBack = { navController.popBackStack() })
            }
            composable("voice") {
                VoiceMemoScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

private fun navigateToLocalDocument(
    navController: NavHostController,
    filePath: String,
    kind: LocalDocKind,
    title: String,
) {
    val encodedPath = Uri.encode(filePath)
    val encodedTitle = Uri.encode(title)
    when (kind) {
        LocalDocKind.WORD, LocalDocKind.MARKDOWN, LocalDocKind.TEXT -> {
            navController.navigate("word?filePath=$encodedPath&title=$encodedTitle")
        }
        LocalDocKind.SHEETS -> {
            navController.navigate("sheet?filePath=$encodedPath&title=$encodedTitle")
        }
        LocalDocKind.SLIDES -> {
            navController.navigate("slides?filePath=$encodedPath&title=$encodedTitle")
        }
        LocalDocKind.IMAGE -> {
            navController.navigate("photo?filePath=$encodedPath")
        }
        LocalDocKind.PDF, LocalDocKind.EPUB, LocalDocKind.COMIC -> {
            val localId = "local_${filePath.hashCode().toUInt()}"
            navController.navigate("reader/$localId?offline=false&localPath=$encodedPath&title=$encodedTitle")
        }
    }
}
