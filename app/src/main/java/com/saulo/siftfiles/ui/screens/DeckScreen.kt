package com.saulo.siftfiles.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.saulo.siftfiles.model.FileItem
import com.saulo.siftfiles.ui.DeckUiState
import com.saulo.siftfiles.ui.components.FilePreviewContent
import com.saulo.siftfiles.ui.components.SwipeDeck
import com.saulo.siftfiles.ui.theme.KeepGreen
import com.saulo.siftfiles.ui.theme.SiftFilesTheme
import com.saulo.siftfiles.ui.theme.TabularStyle
import com.saulo.siftfiles.ui.theme.TrashRed
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckScreen(
    state: DeckUiState,
    stagedTrashCount: Int,
    isTrashSheetOpen: Boolean,
    onBack: () -> Unit,
    onKeep: (FileItem) -> Boolean,
    onTrash: (FileItem) -> Boolean,
    onUndo: () -> Unit,
    onOpenTrash: () -> Unit,
    onShare: (FileItem) -> Unit
) {
    var programmaticSwipe by remember(state.sessionId) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var inspectItem by remember(state.sessionId) { mutableStateOf<FileItem?>(null) }
    var hasSeenItems by remember(state.sessionId) { mutableStateOf(false) }
    var didAutoBack by remember(state.sessionId) { mutableStateOf(false) }

    val currentItem = state.currentItem
    if (currentItem != null) {
        hasSeenItems = true
    }

    LaunchedEffect(currentItem, hasSeenItems, isTrashSheetOpen, didAutoBack) {
        if (currentItem == null && hasSeenItems && !isTrashSheetOpen && !didAutoBack) {
            delay(130L)
            didAutoBack = true
            onBack()
        }
    }

    val inspected = inspectItem
    if (inspected != null) {
        FullscreenFileInspectorDialog(
            item = inspected,
            onDismiss = { inspectItem = null },
            onShare = { onShare(inspected) },
            onTrash = {
                inspectItem = null
                programmaticSwipe = inspected.id to false
            },
            onKeep = {
                inspectItem = null
                programmaticSwipe = inspected.id to true
            }
        )
    }

    val colors = SiftFilesTheme.colors
    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.bg,
                    titleContentColor = colors.textPrimary,
                    navigationIconContentColor = colors.textPrimary,
                    actionIconContentColor = colors.textSecondary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.bucketTitle,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val counter = if (state.queue.isNotEmpty()) {
                            "${(state.cursor + 1).coerceAtMost(state.queue.size)} / ${state.queue.size}"
                        } else {
                            ""
                        }
                        Text(
                            text = counter,
                            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                            color = colors.textSecondary
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = onOpenTrash,
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Trash tray",
                            tint = if (stagedTrashCount > 0) colors.coral else colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("$stagedTrashCount", maxLines = 1, style = TabularStyle)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                SwipeDeck(
                    topItem = currentItem,
                    nextItem = state.nextItem,
                    isAudioPaused = isTrashSheetOpen || inspectItem != null,
                    programmaticSwipe = programmaticSwipe,
                    onProgrammaticConsumed = { programmaticSwipe = null },
                    onSwipeKeep = onKeep,
                    onSwipeTrash = onTrash,
                    onInspect = { inspectItem = it }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { currentItem?.let { programmaticSwipe = it.id to false } },
                    enabled = currentItem != null,
                    colors = ButtonDefaults.buttonColors(containerColor = TrashRed),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trash", maxLines = 1)
                }

                FilledTonalIconButton(
                    onClick = onUndo,
                    enabled = state.canUndo,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Undo, contentDescription = "Undo")
                }

                FilledTonalIconButton(
                    onClick = { currentItem?.let { inspectItem = it } },
                    enabled = currentItem != null,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.OpenInFull, contentDescription = "Inspect")
                }

                Button(
                    onClick = { currentItem?.let { programmaticSwipe = it.id to true } },
                    enabled = currentItem != null,
                    colors = ButtonDefaults.buttonColors(containerColor = KeepGreen),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Keep", maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullscreenFileInspectorDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
    onKeep: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close")
                        }
                    },
                    title = {
                        Column {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${item.formattedSize} · ${item.folderName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onShare) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share or Open With")
                        }
                    }
                )

                FilePreviewContent(
                    item = item,
                    isActive = true,
                    isAudioPaused = false,
                    isFullscreen = true,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onTrash,
                        colors = ButtonDefaults.buttonColors(containerColor = TrashRed),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Trash")
                    }
                    Button(
                        onClick = onKeep,
                        colors = ButtonDefaults.buttonColors(containerColor = KeepGreen),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Keep")
                    }
                }
            }
        }
    }
}
