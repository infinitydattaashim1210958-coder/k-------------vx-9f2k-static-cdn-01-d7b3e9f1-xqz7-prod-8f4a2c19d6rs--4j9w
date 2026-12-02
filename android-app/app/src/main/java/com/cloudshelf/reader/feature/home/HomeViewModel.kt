package com.cloudshelf.reader.feature.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.Book
import com.cloudshelf.reader.domain.model.Category
import com.cloudshelf.reader.domain.model.ReadingProgress
import com.cloudshelf.reader.domain.model.RecentLocalDoc
import com.cloudshelf.reader.domain.model.SyncState
import com.cloudshelf.reader.domain.model.ThoughtOfTheDay
import com.cloudshelf.reader.domain.repository.LibraryRepository
import com.cloudshelf.reader.domain.repository.UserActivityRepository
import com.cloudshelf.reader.feature.widgets.CloudShelfWidgets
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class HomeUiState(
    val continueReading: List<Pair<Book, ReadingProgress>> = emptyList(),
    val featured: List<Book> = emptyList(),
    val recentlyAdded: List<Book> = emptyList(),
    val categories: List<Category> = emptyList(),
    val recentLocalDocs: List<RecentLocalDoc> = emptyList(),
    val thought: ThoughtOfTheDay? = null,
    val syncState: SyncState = SyncState(),
    val isLoading: Boolean = true
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val libraryRepository: LibraryRepository,
    private val userActivityRepository: UserActivityRepository,
    private val productivityRepository: ProductivityRepository,
) : ViewModel() {

    private val _thought = MutableStateFlow(productivityRepository.thoughtForToday())

    val uiState: StateFlow<HomeUiState> = combine(
        libraryRepository.observeBooks(),
        libraryRepository.observeCategories(),
        userActivityRepository.observeRecentlyRead(),
        libraryRepository.observeSyncState(),
        productivityRepository.observeRecentLocalDocs(),
        _thought,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val books = values[0] as List<Book>
        @Suppress("UNCHECKED_CAST")
        val categories = values[1] as List<Category>
        @Suppress("UNCHECKED_CAST")
        val recentProgress = values[2] as List<ReadingProgress>
        val sync = values[3] as SyncState
        @Suppress("UNCHECKED_CAST")
        val recentLocal = values[4] as List<RecentLocalDoc>
        val thought = values[5] as ThoughtOfTheDay

        val continueList = recentProgress.mapNotNull { p ->
            books.find { it.id == p.bookId }?.let { it to p }
        }.take(8)
        HomeUiState(
            continueReading = continueList,
            featured = books.filter { it.featured }.take(12),
            recentlyAdded = books.take(20),
            categories = categories,
            recentLocalDocs = recentLocal.take(10),
            thought = thought,
            syncState = sync,
            isLoading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        viewModelScope.launch {
            libraryRepository.refreshCatalogue(force = false)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            libraryRepository.refreshCatalogue(force = true)
            _thought.value = productivityRepository.thoughtForToday()
        }
    }

    fun openLocalUri(uri: Uri, onReady: (RecentLocalDoc) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val stagedResult = withContext(Dispatchers.IO) {
                DocumentUriHelper.stageUri(appContext, uri)
            }
            stagedResult.onSuccess { staged ->
                val doc = RecentLocalDoc(
                    uriKey = staged.uriKey,
                    displayName = staged.displayName,
                    localPath = staged.file.absolutePath,
                    mimeType = staged.mimeType,
                    docKind = staged.kind,
                    fileSize = staged.fileSize,
                )
                productivityRepository.recordRecentLocalDoc(doc)
                CloudShelfWidgets.refreshAll(appContext)
                onReady(doc)
            }.onFailure { err ->
                onError(err.message ?: "Unable to open selected document")
            }
        }
    }

    fun removeRecentLocalDoc(uriKey: String) {
        viewModelScope.launch {
            productivityRepository.removeRecentLocalDoc(uriKey)
            CloudShelfWidgets.refreshAll(appContext)
        }
    }

    fun saveReflection(epochDay: Long, text: String) {
        productivityRepository.saveDailyReflection(epochDay, text)
        _thought.value = productivityRepository.thoughtForToday()
        CloudShelfWidgets.refreshAll(appContext)
    }
}
