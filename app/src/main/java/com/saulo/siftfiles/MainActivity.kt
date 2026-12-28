package com.saulo.siftfiles

import android.app.Activity
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saulo.siftfiles.model.FileItem
import com.saulo.siftfiles.model.formatByteSize
import com.saulo.siftfiles.ui.FilesViewModel
import com.saulo.siftfiles.ui.components.RadialThemeRevealHost
import com.saulo.siftfiles.ui.components.TrashReviewSheet
import com.saulo.siftfiles.ui.screens.DeckScreen
import com.saulo.siftfiles.ui.screens.HomeScreen
import com.saulo.siftfiles.ui.theme.SiftFilesTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: FilesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        requestHighestRefreshRate()

        setContent {
            val isDarkAmoled by viewModel.isDarkAmoledFlow.collectAsStateWithLifecycle()

            LaunchedEffect(isDarkAmoled) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkAmoled) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDarkAmoled) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            RadialThemeRevealHost(
                isDark = isDarkAmoled,
                onFlipTheme = { dark -> viewModel.toggleTheme(dark) }
            ) { triggerReveal ->
                SiftFilesTheme(darkAmoled = isDarkAmoled) {
                    SiftFilesApp(
                        viewModel = viewModel,
                        isDarkAmoled = isDarkAmoled,
                        onToggleTheme = triggerReveal,
                        onShareItem = { shareOrOpenFile(it) },
                        onRequestAllFilesAccess = { launchAllFilesSettings() }
                    )
                }
            }
        }
    }

    private fun requestHighestRefreshRate() {
        runCatching {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val currentMode = activeDisplay?.mode ?: return
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.refreshRate > 60f) {
                val attrs = window.attributes
                attrs.preferredDisplayModeId = bestMode.modeId
                window.attributes = attrs
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.flushPendingProgress()
    }

    private fun launchAllFilesSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Exception) {}
            }
        }
    }

    private fun shareOrOpenFile(item: FileItem) {
        val contentUri = item.absolutePath
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it) }
            ?.takeIf { it.exists() }
            ?.let { f ->
                runCatching { FileProvider.getUriForFile(this, "$packageName.fileprovider", f) }.getOrNull()
            }
            ?: item.uri.takeIf { it.scheme != "file" }
            ?: run {
                Toast.makeText(this, "Could not share this file path", Toast.LENGTH_SHORT).show()
                return
            }

        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, item.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Open ${item.name}"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No app installed to open .${item.extension}", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Could not open file", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun SiftFilesApp(
    viewModel: FilesViewModel,
    isDarkAmoled: Boolean,
    onToggleTheme: (Offset) -> Unit,
    onShareItem: (FileItem) -> Unit,
    onRequestAllFilesAccess: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkHasStoragePermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    var hasStoragePermission by remember { mutableStateOf(checkHasStoragePermission()) }
    val isSafSource by viewModel.isSafSource.collectAsStateWithLifecycle()
    var showTrashSheet by remember { mutableStateOf(false) }

    val legacyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasStoragePermission = granted
        if (granted) viewModel.refreshDeviceFiles()
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}
            val label = DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Selected Folder"
            viewModel.loadSafFolder(treeUri, label)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowGranted = checkHasStoragePermission()
                val wasGranted = hasStoragePermission
                hasStoragePermission = nowGranted
                if (nowGranted && !wasGranted && !viewModel.hasActiveSafSource) {
                    viewModel.refreshDeviceFiles()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hasStoragePermission) {
        if (hasStoragePermission && !viewModel.hasActiveSafSource) {
            viewModel.ensureInitialScan()
        }
    }

    if (!hasStoragePermission && !isSafSource) {
        PermissionGateScreen(
            onGrantAllFiles = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    onRequestAllFilesAccess()
                } else {
                    legacyPermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            },
            onPickFolder = { folderPickerLauncher.launch(null) }
        )
        return
    }

    val deckState by viewModel.deckUiState.collectAsStateWithLifecycle()
    val stagedFiles by viewModel.stagedTrashFlow.collectAsStateWithLifecycle()
    val isDeleting by viewModel.isDeleting.collectAsStateWithLifecycle()
    val recoverableIntentSender by viewModel.recoverableIntentSender.collectAsStateWithLifecycle()

    val recoverableDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onRecoverableConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(recoverableIntentSender) {
        val sender = recoverableIntentSender ?: return@LaunchedEffect
        try {
            recoverableDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } catch (_: Exception) {
            viewModel.onRecoverableConsentResult(false)
        }
    }

    if (deckState.isOpen) {
        BackHandler { viewModel.closeDeck() }
        DeckScreen(
            state = deckState,
            stagedTrashCount = stagedFiles.size,
            isTrashSheetOpen = showTrashSheet,
            onBack = { viewModel.closeDeck() },
            onKeep = { viewModel.keepFile(it) },
            onTrash = { viewModel.trashFile(it) },
            onUndo = { viewModel.undoLast() },
            onOpenTrash = { showTrashSheet = true },
            onShare = onShareItem
        )
    } else {
        val homeState by viewModel.homeUiState.collectAsStateWithLifecycle()
        HomeScreen(
            state = homeState,
            isDarkAmoled = isDarkAmoled,
            hasStoragePermission = hasStoragePermission,
            onToggleTheme = onToggleTheme,
            onOpenBucket = { viewModel.openBucket(it) },
            onSelectCategory = { viewModel.selectCategory(it) },
            onSelectGroupMode = { viewModel.selectGroupMode(it) },
            onSelectSortOrder = { viewModel.selectSortOrder(it) },
            onToggleHideReviewed = { viewModel.toggleHideReviewed() },
            onOpenTrash = { showTrashSheet = true },
            onPickFolder = { folderPickerLauncher.launch(null) },
            onSwitchToDeviceStorage = { viewModel.refreshDeviceFiles() },
            onRescan = { viewModel.rescanActiveSource() },
            onResetProgress = { viewModel.resetReviewedProgress() }
        )
    }

    if (showTrashSheet) {
        TrashReviewSheet(
            stagedFiles = stagedFiles,
            isSubmitting = isDeleting,
            onDismiss = { showTrashSheet = false },
            onRestore = { viewModel.restoreFromTrash(it) },
            onClearAll = { viewModel.clearTrashTray() },
            onConfirmDelete = {
                viewModel.deleteStagedFiles { deleted, freed ->
                    showTrashSheet = false
                    val msg = if (deleted > 0) {
                        "Deleted $deleted file(s) · Freed ${formatByteSize(freed)}"
                    } else {
                        "Could not delete selected file(s)"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

@Composable
private fun PermissionGateScreen(
    onGrantAllFiles: () -> Unit,
    onPickFolder: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(60.dp)
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Sift Files",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "100% offline swipe cleaner for PDFs, Excel sheets, Word docs, and MP3s. Grant storage access to scan Downloads & Documents, or pick a single folder.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onGrantAllFiles,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Allow All Files Access")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onPickFolder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Or Pick a Specific Folder")
            }
        }
    }
}
