package com.cloudshelf.reader.feature.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.common.CloudShelfConfig
import com.cloudshelf.reader.core.design.EaseCurve
import com.cloudshelf.reader.core.design.GlassSettings
import com.cloudshelf.reader.core.design.GlassStyle
import com.cloudshelf.reader.core.design.GlassSurfaceCard
import com.cloudshelf.reader.core.design.MotionSettings
import com.cloudshelf.reader.core.design.MotionStyle
import com.cloudshelf.reader.core.design.Wallpaper
import com.cloudshelf.reader.core.pdf.OnlinePdfCacheManager
import com.cloudshelf.reader.core.security.AppLockHelper
import com.cloudshelf.reader.core.security.DigitalIdStore
import com.cloudshelf.reader.core.security.OfflineVaultManager
import com.cloudshelf.reader.domain.model.DigitalIdRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vaultManager: OfflineVaultManager,
    private val onlineCache: OnlinePdfCacheManager,
    private val digitalIdStore: DigitalIdStore,
) : ViewModel() {

    val digitalIds: StateFlow<List<DigitalIdRecord>> = digitalIdStore.observeDigitalIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _vaultBytes = MutableStateFlow(vaultManager.getTotalEncryptedStorageBytes())
    val vaultBytes: StateFlow<Long> = _vaultBytes.asStateFlow()

    private val _cacheBytes = MutableStateFlow(onlineCache.getCurrentCacheUsageBytes())
    val cacheBytes: StateFlow<Long> = _cacheBytes.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refreshStorageStats() {
        _vaultBytes.value = vaultManager.getTotalEncryptedStorageBytes()
        _cacheBytes.value = onlineCache.getCurrentCacheUsageBytes()
    }

    fun clearOnlineCache() {
        onlineCache.clearAllOnlineCache()
        refreshStorageStats()
        _message.value = "Cleared online document cache"
    }

    fun importPkcs12(uri: Uri, password: String) {
        viewModelScope.launch {
            digitalIdStore.importPkcs12(uri, password)
                .onSuccess {
                    digitalIdStore.syncTrustedCertificatesWithEngine()
                    _message.value = "Imported Digital ID: ${it.displayName}"
                }
                .onFailure {
                    _message.value = it.message ?: "Failed to import PKCS#12"
                }
        }
    }

    fun createSelfSigned(name: String, org: String, email: String, password: String) {
        viewModelScope.launch {
            digitalIdStore.createSelfSignedId(name, org, email, password)
                .onSuccess {
                    digitalIdStore.syncTrustedCertificatesWithEngine()
                    _message.value = "Created Digital ID: ${it.displayName}"
                }
                .onFailure {
                    _message.value = it.message ?: "Unable to create Digital ID"
                }
        }
    }

    fun toggleTrusted(record: DigitalIdRecord) {
        viewModelScope.launch {
            digitalIdStore.setTrusted(record, !record.isTrusted)
            digitalIdStore.syncTrustedCertificatesWithEngine()
        }
    }

    fun deleteDigitalId(record: DigitalIdRecord) {
        viewModelScope.launch {
            digitalIdStore.deleteDigitalId(record)
            digitalIdStore.syncTrustedCertificatesWithEngine()
            _message.value = "Removed ${record.displayName}"
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenOfflineVault: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val digitalIds by viewModel.digitalIds.collectAsState()
    val vaultBytes by viewModel.vaultBytes.collectAsState()
    val cacheBytes by viewModel.cacheBytes.collectAsState()
    val message by viewModel.message.collectAsState()

    var pendingP12Uri by remember { mutableStateOf<Uri?>(null) }
    var p12Password by remember { mutableStateOf("") }
    var showCreateIdDialog by remember { mutableStateOf(false) }
    var showNoticesDialog by remember { mutableStateOf(false) }
    var appLockEnabled by remember { mutableStateOf(AppLockHelper.isAppLockEnabled(context)) }
    val deviceCanLock = remember { AppLockHelper.canLock(context) }

    LaunchedEffect(Unit) { viewModel.refreshStorageStats() }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = GlassSettings.setCustomWallpaper(context, uri)
                snackbar.showSnackbar(if (ok) "Custom wallpaper updated" else "Could not decode image")
            }
        }
    }

    val p12Picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingP12Uri = uri
            p12Password = ""
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text("Settings") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // App & Vault Overview
            item {
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text("CloudShelf Suite", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Version 2.0.0 (com.cloudshelf.reader)", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Catalogue: ${CloudShelfConfig.DEFAULT_CATALOGUE_URL}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Offline encrypted vault: ${"%.2f".format(vaultBytes / (1024.0 * 1024.0))} MB (AES-256-GCM CSPDF1)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Temporary online cache: ${"%.2f".format(cacheBytes / (1024.0 * 1024.0))} MB",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenOfflineVault) {
                            Icon(Icons.Default.CloudOff, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Offline Vault")
                        }
                        OutlinedButton(onClick = { viewModel.clearOnlineCache() }) {
                            Icon(Icons.Default.DeleteSweep, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Clear Cache")
                        }
                    }
                }
            }

            // Liquid Glass & Wallpaper
            item {
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Liquid Glass & Wallpaper", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("Glass Preset", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassStyle.Presets.forEach { preset ->
                            val label = GlassStyle.nameOf(preset)
                            FilterChip(
                                selected = GlassSettings.style == preset,
                                onClick = { GlassSettings.updateStyle(context, preset) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Backdrop Wallpaper", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Wallpaper.entries.forEach { wp ->
                            FilterChip(
                                selected = GlassSettings.wallpaper == wp,
                                onClick = {
                                    if (wp == Wallpaper.Custom && GlassSettings.customWallpaper == null) {
                                        wallpaperPicker.launch(arrayOf("image/*"))
                                    } else {
                                        GlassSettings.updateWallpaper(context, wp)
                                    }
                                },
                                label = { Text(wp.name) }
                            )
                        }
                        OutlinedButton(onClick = { wallpaperPicker.launch(arrayOf("image/*")) }) {
                            Icon(Icons.Default.Image, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Pick Image")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = "Haptic Feedback",
                        checked = GlassSettings.haptics,
                        onCheckedChange = { GlassSettings.updateHaptics(context, it) }
                    )
                    SettingSwitchRow(
                        title = "Reduce Transparency",
                        checked = GlassSettings.reduceTransparency,
                        onCheckedChange = { GlassSettings.updateReduceTransparency(context, it) }
                    )
                    SettingSwitchRow(
                        title = "Clean High-Contrast Appearance",
                        checked = GlassSettings.cleanAppearance,
                        onCheckedChange = { GlassSettings.updateCleanAppearance(context, it) }
                    )
                }
            }

            // Motion Settings
            item {
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Fluid Motion", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    SettingSwitchRow(
                        title = "Enable Fluid Animations",
                        checked = MotionSettings.animationsEnabled,
                        onCheckedChange = { MotionSettings.updateAnimationsEnabled(context, it) }
                    )
                    Text("Spring Physics", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val labels = listOf("Calm", "Normal", "Bouncy", "Jelly")
                        MotionStyle.Presets.forEachIndexed { idx, preset ->
                            FilterChip(
                                selected = MotionSettings.style == preset,
                                onClick = { MotionSettings.update(context, preset) },
                                label = { Text(labels[idx]) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Transition Curve", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val curveNames = listOf("Drawer", "Standard", "Emphasized", "EaseInOut", "Linear")
                        EaseCurve.Presets.forEachIndexed { idx, curve ->
                            FilterChip(
                                selected = MotionSettings.curve == curve,
                                onClick = { MotionSettings.updateCurve(context, curve) },
                                label = { Text(curveNames[idx]) }
                            )
                        }
                    }
                }
            }

            // Security & App Lock
            item {
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Security & App Lock", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    SettingSwitchRow(
                        title = "App Lock (Biometrics / Device PIN)",
                        checked = appLockEnabled,
                        onCheckedChange = { wantEnable ->
                            if (!deviceCanLock) {
                                scope.launch {
                                    snackbar.showSnackbar("Configure a device PIN, pattern, or biometric in Android Settings first.")
                                }
                            } else {
                                appLockEnabled = wantEnable
                                AppLockHelper.setAppLockEnabled(context, wantEnable)
                            }
                        }
                    )
                    Text(
                        text = if (deviceCanLock) {
                            "Require fingerprint, face, or device PIN when launching CloudShelf or Quick To-Do."
                        } else {
                            "Set a screen lock in Android Settings to enable biometric or PIN protection."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Digital IDs & Certificates
            item {
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Digital IDs & Certificates (PKCS#12)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { p12Picker.launch(arrayOf("application/x-pkcs12", "*/*")) }) {
                            Icon(Icons.Default.Badge, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Import .p12")
                        }
                        OutlinedButton(onClick = { showCreateIdDialog = true }) {
                            Text("Create ID")
                        }
                    }
                    if (digitalIds.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "No PKCS#12 Digital IDs stored. Import a .p12/.pfx file or generate a self-signed ID for PDF signing & trust validation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))
                        digitalIds.forEach { rec ->
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.displayName, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${rec.issuer} • ${if (rec.selfSigned) "Self-signed" else "CA-issued"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "SHA-256: ${rec.sha256Fingerprint.take(24)}...",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                TextButton(onClick = { viewModel.toggleTrusted(rec) }) {
                                    Text(if (rec.isTrusted) "Trusted" else "Untrusted")
                                }
                                IconButton(onClick = { viewModel.deleteDigitalId(rec) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete Digital ID")
                                }
                            }
                        }
                    }
                }
            }

            // Third-Party Notices & Attributions
            item {
                GlassSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showNoticesDialog = true }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Gavel, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Third-Party Notices & Licenses",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "Artefact (MIT/Apache-2.0), PdfCraft, WordCraft, DeckCraft, GridCraft, LightCraft, Kyant Backdrop, Ocrs (CC-BY-SA-4.0), Foxit (BSD-3-Clause), Lucide, OFL Fonts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    pendingP12Uri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingP12Uri = null },
            title = { Text("PKCS#12 Password") },
            text = {
                OutlinedTextField(
                    value = p12Password,
                    onValueChange = { p12Password = it },
                    label = { Text("Certificate password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.importPkcs12(uri, p12Password)
                    pendingP12Uri = null
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { pendingP12Uri = null }) { Text("Cancel") }
            }
        )
    }

    if (showCreateIdDialog) {
        var name by remember { mutableStateOf("") }
        var org by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateIdDialog = false },
            title = { Text("Create Self-Signed Digital ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name (CN)") }, singleLine = true)
                    OutlinedTextField(value = org, onValueChange = { org = it }, label = { Text("Organization") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("PKCS#12 Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && pass.isNotBlank(),
                    onClick = {
                        viewModel.createSelfSigned(name, org, email, pass)
                        showCreateIdDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateIdDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showNoticesDialog) {
        AlertDialog(
            onDismissRequest = { showNoticesDialog = false },
            title = { Text("Third-Party Notices & Attributions") },
            text = {
                Column(
                    modifier = Modifier
                        .height(360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "CloudShelf preserves all required copyright notices and open-source licenses:",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text("• Artefact (https://github.com/Chethan616/Artefact) — Copyright (c) 2026 Chethan616 — MIT / Apache-2.0. Adapted components for document bridge, Liquid Glass design, Quick Preview, Notes/Todo/Voice/Photo, and Office viewers.")
                    Text("• PdfCraft & PdfCraft-Android (storytold / artcraft-android) — MIT / Apache-2.0.")
                    Text("• WordCraft, DeckCraft, GridCraft, LightCraft, krilla (storytold) — MIT / Apache-2.0.")
                    Text("• AndroidLiquidGlass / Backdrop & Kyant Shapes (Kyant0) — Copyright 2024 Kyant — Apache License 2.0 (modified for Kotlin 2.0.21 & minSdk 26).")
                    Text("• hayro / hayro-interpret / hayro-syntax / hayro-cmap / hayro-jbig2 / hayro-postscript / vello_cpu — MIT / Apache-2.0.")
                    Text("• Foxit Standard-14 Substitute Fonts — Copyright 2014 PDFium Authors / Foxit Software Inc. — BSD-3-Clause.")
                    Text("• Adobe CMap Resources — Copyright 1990-2023 Adobe — BSD-3-Clause.")
                    Text("• Ocrs OCR Models (*.rten) — Robert Knight — CC-BY-SA-4.0.")
                    Text("• Lucide Icons — ISC License; Inter, JetBrains Mono, Dancing Script, Source Sans 3, Source Serif 4 — SIL OFL 1.1; UniFFI — MPL-2.0; JNA — Apache-2.0.")
                }
            },
            confirmButton = {
                TextButton(onClick = { showNoticesDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
