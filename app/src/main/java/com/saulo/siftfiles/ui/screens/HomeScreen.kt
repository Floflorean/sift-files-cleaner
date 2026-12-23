package com.saulo.siftfiles.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saulo.siftfiles.model.FileBucket
import com.saulo.siftfiles.model.FileCategory
import com.saulo.siftfiles.model.GroupMode
import com.saulo.siftfiles.model.SortOrder
import com.saulo.siftfiles.model.formatByteSize
import com.saulo.siftfiles.ui.HomeUiState
import com.saulo.siftfiles.ui.theme.KeepGreen
import com.saulo.siftfiles.ui.theme.TrashRed

private val BucketShape = RoundedCornerShape(16.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    hasStoragePermission: Boolean,
    onQuickClean: () -> Unit,
    onOpenBucket: (FileBucket) -> Unit,
    onSelectCategory: (FileCategory?) -> Unit,
    onSelectGroupMode: (GroupMode) -> Unit,
    onSelectSortOrder: (SortOrder) -> Unit,
    onOpenTrash: () -> Unit,
    onPickFolder: () -> Unit,
    onSwitchToDeviceStorage: () -> Unit,
    onRescan: () -> Unit,
    onResetProgress: () -> Unit
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset reviewed progress?") },
            text = { Text("Kept files will return to unreviewed so you can sift them again. Staged trash stays safe.") },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    onResetProgress()
                }) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Sift Files", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = state.activeSourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onPickFolder) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = "Pick folder")
                    }
                    IconButton(onClick = onRescan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan files")
                    }
                    FilledTonalButton(
                        onClick = onOpenTrash,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Trash review",
                            tint = if (state.stagedTrashCount > 0) TrashRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${state.stagedTrashCount}",
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { showResetDialog = true }) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset reviewed progress")
                    }
                }
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Scanning files...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            return@Scaffold
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            item(key = "summary") {
                Surface(
                    shape = BucketShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricCol("FILES", "${state.totalFiles}")
                            MetricCol("REVIEWED", "${state.reviewedCount}/${state.totalFiles}", KeepGreen)
                            MetricCol("STAGED", formatByteSize(state.stagedTrashBytes), TrashRed)
                            MetricCol("TOTAL", formatByteSize(state.totalSizeBytes))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onQuickClean,
                                enabled = state.totalFiles > 0,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Quick Clean", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (state.isSafSource && hasStoragePermission) {
                                FilledTonalButton(onClick = onSwitchToDeviceStorage) {
                                    Text("All Storage", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "categories") {
                val categories = listOf<FileCategory?>(
                    null,
                    FileCategory.PDF,
                    FileCategory.SPREADSHEET,
                    FileCategory.WORD,
                    FileCategory.AUDIO,
                    FileCategory.TEXT,
                    FileCategory.IMAGE
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories, key = { it?.name ?: "ALL" }) { cat ->
                        val count = if (cat == null) state.totalFiles else (state.categoryCounts[cat] ?: 0)
                        if (cat == null || count > 0) {
                            FilterChip(
                                selected = state.selectedCategory == cat,
                                onClick = { onSelectCategory(cat) },
                                label = {
                                    Text("${cat?.label ?: "All"} ($count)", maxLines = 1)
                                }
                            )
                        }
                    }
                }
            }

            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        GroupMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = state.groupMode == mode,
                                onClick = { onSelectGroupMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, GroupMode.entries.size),
                                icon = {}
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Box {
                            FilledTonalButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(state.sortOrder.label, maxLines = 1)
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.label) },
                                        onClick = {
                                            showSortMenu = false
                                            onSelectSortOrder(order)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.buckets.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        shape = BucketShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("No files found yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Tap the folder icon above to pick Downloads or Documents, or grant All Files Access.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(onClick = onPickFolder) {
                                Text("Pick a Folder")
                            }
                        }
                    }
                }
            } else {
                items(state.buckets, key = { it.id }, contentType = { "bucket" }) { bucket ->
                    BucketCard(bucket = bucket, onClick = { onOpenBucket(bucket) })
                }
            }
        }
    }
}

@Composable
private fun MetricCol(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun BucketCard(bucket: FileBucket, onClick: () -> Unit) {
    val progress = if (bucket.totalCount > 0) bucket.reviewedCount.toFloat() / bucket.totalCount else 0f
    val remText = if (bucket.remainingCount == 0) {
        val plural = if (bucket.totalCount == 1) "1 file" else "${bucket.totalCount} files"
        "$plural · All reviewed"
    } else {
        val plural = if (bucket.remainingCount == 1) "1 file" else "${bucket.remainingCount} files"
        "$plural left of ${bucket.totalCount}"
    }

    Surface(
        onClick = onClick,
        shape = BucketShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = categoryIcon(bucket.categoryIcon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bucket.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = remText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = bucket.formattedSize,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = if (bucket.remainingCount == 0) KeepGreen else MaterialTheme.colorScheme.primary,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
        }
    }
}

private fun categoryIcon(cat: FileCategory): ImageVector = when (cat) {
    FileCategory.PDF -> Icons.Rounded.PictureAsPdf
    FileCategory.SPREADSHEET -> Icons.Rounded.TableChart
    FileCategory.WORD -> Icons.Rounded.Description
    FileCategory.AUDIO -> Icons.Rounded.AudioFile
    FileCategory.TEXT -> Icons.Rounded.Code
    FileCategory.IMAGE -> Icons.Rounded.Image
    FileCategory.OTHER -> Icons.Rounded.FolderOpen
}
