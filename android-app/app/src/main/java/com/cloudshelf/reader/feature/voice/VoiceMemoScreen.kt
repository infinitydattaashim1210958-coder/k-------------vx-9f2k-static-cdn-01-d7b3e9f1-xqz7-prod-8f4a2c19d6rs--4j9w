package com.cloudshelf.reader.feature.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.design.GlassSurfaceCard
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.NoteItem
import com.cloudshelf.reader.domain.model.NoteKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class VoiceMemoViewModel @Inject constructor(
    private val repo: ProductivityRepository
) : ViewModel() {

    val memos: StateFlow<List<NoteItem>> = repo.observeVoiceMemos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun saveRecordedMemo(file: File, durationMs: Long) {
        viewModelScope.launch {
            val stamp = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
            repo.saveNote(
                NoteItem(
                    id = UUID.randomUUID().toString(),
                    title = "Voice Memo · $stamp",
                    contentMarkdown = "",
                    kind = NoteKind.VOICE,
                    voiceMemoPath = file.absolutePath,
                    voiceDurationMs = durationMs
                )
            )
        }
    }

    fun renameMemo(memo: NoteItem, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            repo.saveNote(memo.copy(title = newTitle.trim()))
        }
    }

    fun deleteMemo(memo: NoteItem) {
        viewModelScope.launch {
            memo.voiceMemoPath?.let { runCatching { File(it).delete() } }
            repo.deleteNote(memo.id)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceMemoScreen(
    onBack: () -> Unit,
    viewModel: VoiceMemoViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember { VoiceMemoRecorder(context, scope) }
    val recState by recorder.state.collectAsState()
    val memos by viewModel.memos.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var renameTarget by remember { mutableStateOf<NoteItem?>(null) }
    var renameInput by remember { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recorder.startRecording().onFailure { err ->
                scope.launch { snackbar.showSnackbar(err.message ?: "Unable to start recording") }
            }
        } else {
            scope.launch { snackbar.showSnackbar("Microphone permission is required to record voice memos") }
        }
    }

    DisposableEffect(Unit) {
        onDispose { recorder.release() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Voice Memos") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = formatDuration(recState.elapsedMs),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )

                    // Live waveform bar visualizer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val bars = if (recState.amplitudes.isEmpty()) List(32) { 0.12f } else recState.amplitudes
                        bars.forEach { level ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height((8f + level * 40f).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (recState.isRecording) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    )
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!recState.isRecording) {
                            Button(
                                onClick = {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPerm) {
                                        recorder.startRecording().onFailure { err ->
                                            scope.launch { snackbar.showSnackbar(err.message ?: "Recorder error") }
                                        }
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                shape = CircleShape
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Record")
                            }
                        } else {
                            OutlinedButton(onClick = { recorder.togglePauseRecording() }) {
                                Icon(if (recState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (recState.isPaused) "Resume" else "Pause")
                            }
                            Button(
                                onClick = {
                                    val saved = recorder.stopRecording()
                                    if (saved != null) {
                                        viewModel.saveRecordedMemo(saved.first, saved.second)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Stop & Save")
                            }
                        }
                    }
                }
            }

            Text("Saved Recordings (${memos.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(memos, key = { it.id }) { memo ->
                    val path = memo.voiceMemoPath
                    val isPlaying = path != null && recState.playingPath == path
                    Surface(
                        tonalElevation = 1.dp,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { if (path != null) recorder.playOrToggle(path) },
                                    enabled = path != null
                                ) {
                                    Icon(
                                        if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Stop"
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(memo.title, fontWeight = FontWeight.Medium)
                                    Text(formatDuration(memo.voiceDurationMs), style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = {
                                    renameTarget = memo
                                    renameInput = memo.title
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Rename")
                                }
                                if (path != null) {
                                    IconButton(onClick = {
                                        DocumentUriHelper.shareFile(context, File(path), "audio/mp4", "Share Voice Memo")
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = "Share")
                                    }
                                }
                                IconButton(onClick = {
                                    if (isPlaying) recorder.stopPlayback()
                                    viewModel.deleteMemo(memo)
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete")
                                }
                            }
                            if (isPlaying && recState.playbackDurationMs > 0) {
                                LinearProgressIndicator(
                                    progress = { (recState.playbackProgressMs.toFloat() / recState.playbackDurationMs).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Voice Memo") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("Memo title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameMemo(target, renameInput)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}
