package com.saulo.siftfiles.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saulo.siftfiles.model.FileBucket
import com.saulo.siftfiles.model.FileCategory
import com.saulo.siftfiles.model.GroupMode
import com.saulo.siftfiles.model.SortOrder
import com.saulo.siftfiles.model.formatByteSize
import com.saulo.siftfiles.ui.HomeUiState
import com.saulo.siftfiles.ui.components.ThemeArtPill
import com.saulo.siftfiles.ui.components.rememberAppHaptics
import com.saulo.siftfiles.ui.components.tactileScale
import com.saulo.siftfiles.ui.theme.SiftFilesTheme
import com.saulo.siftfiles.ui.theme.TabularStyle
import kotlin.math.roundToInt

private val BucketShape = RoundedCornerShape(16.dp)
private val BucketIconShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    isDarkAmoled: Boolean,
    hasStoragePermission: Boolean,
    onToggleTheme: (Offset) -> Unit,
    onOpenBucket: (FileBucket) -> Unit,
    onSelectCategory: (FileCategory?) -> Unit,
    onSelectGroupMode: (GroupMode) -> Unit,
    onSelectSortOrder: (SortOrder) -> Unit,
    onToggleHideReviewed: () -> Unit,
    onOpenTrash: () -> Unit,
    onPickFolder: () -> Unit,
    onSwitchToDeviceStorage: () -> Unit,
    onRescan: () -> Unit,
    onResetProgress: () -> Unit
) {
    val colors = SiftFilesTheme.colors
    val haptics = rememberAppHaptics()
    val density = LocalDensity.current

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val filteredSizeLabel = remember(state.filteredSizeBytes) {
        formatByteSize(state.filteredSizeBytes)
    }
    val trashSizeLabel = remember(state.stagedTrashBytes) {
        formatByteSize(state.stagedTrashBytes)
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pillBottomPadding = if (navBottom > 24.dp) navBottom + 10.dp else maxOf(navBottom, 16.dp)
    val bottomClearance = pillBottomPadding + 68.dp

    if (showSettingsSheet) {
        SiftFilesSettingsSheet(
            hideReviewed = state.hideReviewed,
            sortOrder = state.sortOrder,
            activeSourceLabel = state.activeSourceLabel,
            isSafSource = state.isSafSource,
            hasStoragePermission = hasStoragePermission,
            onToggleHideReviewed = {
                haptics.toggle(!state.hideReviewed)
                onToggleHideReviewed()
            },
            onSelectSortOrder = { order ->
                haptics.tick()
                onSelectSortOrder(order)
            },
            onRescan = {
                haptics.tick()
                showSettingsSheet = false
                onRescan()
            },
            onPickFolder = {
                haptics.tick()
                showSettingsSheet = false
                onPickFolder()
            },
            onSwitchToDeviceStorage = {
                haptics.tick()
                showSettingsSheet = false
                onSwitchToDeviceStorage()
            },
            onResetProgress = {
                haptics.tick()
                showSettingsSheet = false
                showResetDialog = true
            },
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = if (colors.isDark) colors.surfaceCard else colors.surface,
            title = { Text("Reset reviewed progress?", color = colors.textPrimary) },
            text = {
                Text(
                    "Kept files will return to unreviewed so you can sift them again. Staged trash stays safe.",
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    onResetProgress()
                }) {
                    Text("Reset", color = colors.coral, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Identical skeleton to Sift: ThemeArtPill <-> centered "Sift Files" + count <-> borderless (Sort | ⋮)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ThemeArtPill(
                    isDark = isDarkAmoled,
                    onToggle = onToggleTheme
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Sift Files",
                        color = colors.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1
                    )
                    Text(
                        text = if (state.isSafSource) {
                            "${state.activeSourceLabel} · ${state.filteredCount} files · $filteredSizeLabel"
                        } else {
                            "${state.filteredCount} files · $filteredSizeLabel"
                        },
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        style = TabularStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(48.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Row(
                        modifier = Modifier
                            .width(60.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (colors.isDark) colors.surfaceCard else colors.surfaceHigh),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        VerticalDivider(
                            modifier = Modifier.height(14.dp),
                            thickness = 0.5.dp,
                            color = colors.divider
                        )
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .width(60.dp)
                            .fillMaxHeight()
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    contentDescription = "Sort order"
                                    role = Role.Button
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    haptics.tick()
                                    showSortMenu = true
                                }
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    contentDescription = "Settings"
                                    role = Role.Button
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    haptics.tick()
                                    showSettingsSheet = true
                                }
                        )
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = if (colors.isDark) colors.surfaceHigh else colors.surface
                    ) {
                        SortOrder.entries.forEach { order ->
                            val isSelected = order == state.sortOrder
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = order.label,
                                        color = if (isSelected) colors.accent else colors.textPrimary,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    haptics.tick()
                                    showSortMenu = false
                                    onSelectSortOrder(order)
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = colors.divider)

            // Borderless tonal type filter pills (exact same position & rhythm as Sift!)
            val categories = remember {
                listOf<FileCategory?>(
                    null,
                    FileCategory.PDF,
                    FileCategory.SPREADSHEET,
                    FileCategory.WORD,
                    FileCategory.AUDIO,
                    FileCategory.TEXT,
                    FileCategory.IMAGE
                )
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(categories, key = { it?.name ?: "ALL" }, contentType = { "filter_chip" }) { cat ->
                    val count = if (cat == null) state.totalFiles else (state.categoryCounts[cat] ?: 0)
                    if (cat == null || count > 0 || cat == state.selectedCategory) {
                        val isSelected = state.selectedCategory == cat
                        val interaction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 44.dp)
                                .clickable(interactionSource = interaction, indication = null) {
                                    haptics.tick()
                                    onSelectCategory(cat)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(32.dp)
                                    .tactileScale(interaction, 0.95f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isSelected) colors.accentSoft else colors.surfaceCard)
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = cat?.label ?: "All",
                                    color = if (isSelected) colors.accentOnSoft else colors.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (state.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomClearance),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = colors.accent)
                        Spacer(Modifier.height(12.dp))
                        Text("Scanning files...", color = colors.textSecondary, fontSize = 13.sp)
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = bottomClearance
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (state.stagedTrashCount > 0) {
                        item(key = "trash_pill", contentType = "trash_pill") {
                            val trashInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tactileScale(trashInteraction, 0.98f)
                                    .clip(BucketShape)
                                    .background(colors.coralSoft)
                                    .clickable(interactionSource = trashInteraction, indication = null) {
                                        haptics.tick()
                                        onOpenTrash()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = colors.coral,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Review Trash (${state.stagedTrashCount})",
                                        color = colors.coral,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TabularStyle
                                    )
                                }
                                Text(
                                    text = trashSizeLabel,
                                    color = colors.coral,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TabularStyle
                                )
                            }
                        }
                    }

                    if (state.buckets.isEmpty()) {
                        item(key = "empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(BucketShape)
                                    .background(colors.surfaceCard)
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    if (state.hideReviewed && state.totalFiles > 0) {
                                        Text(
                                            text = "Nothing left to clean here",
                                            color = colors.textPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Try switching filters or showing reviewed items in Settings.",
                                            color = colors.textSecondary,
                                            fontSize = 12.sp
                                        )
                                        TextButton(onClick = {
                                            haptics.tick()
                                            onToggleHideReviewed()
                                        }) {
                                            Text("Show reviewed", color = colors.accent, fontWeight = FontWeight.SemiBold)
                                        }
                                    } else {
                                        Text(
                                            text = "No files found yet",
                                            color = colors.textPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Open Settings to pick Downloads or Documents, or grant All Files Access.",
                                            color = colors.textSecondary,
                                            fontSize = 12.sp
                                        )
                                        TextButton(onClick = {
                                            haptics.tick()
                                            onPickFolder()
                                        }) {
                                            Text("Pick a Folder", color = colors.accent, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(state.buckets, key = { it.id }, contentType = { "bucket" }) { bucket ->
                            BucketCard(
                                bucket = bucket,
                                groupMode = state.groupMode,
                                selectedCategory = state.selectedCategory,
                                onClick = {
                                    haptics.tick()
                                    onOpenBucket(bucket)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Identical 3-tab concentric Instagram floating pill to Sift (By Month · By Folder · Random)
        var pillInnerWidthPx by remember { mutableIntStateOf(0) }
        val selectedIdx = GroupMode.entries.indexOf(state.groupMode).coerceAtLeast(0)
        val animatedIdx by animateFloatAsState(
            targetValue = selectedIdx.toFloat(),
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "siftFilesFloatingNavIdx"
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            colors.bg.copy(alpha = 0.82f),
                            colors.bg
                        )
                    )
                )
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = pillBottomPadding),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = colors.floatingPillBg,
                shadowElevation = if (colors.isDark) 10.dp else 12.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                        .onSizeChanged { pillInnerWidthPx = it.width }
                ) {
                    if (pillInnerWidthPx > 0) {
                        val itemWidthPx = pillInnerWidthPx / GroupMode.entries.size.toFloat()
                        Box(
                            modifier = Modifier
                                .width(with(density) { itemWidthPx.toDp() })
                                .fillMaxHeight()
                                .offset { IntOffset((animatedIdx * itemWidthPx).roundToInt(), 0) }
                                .clip(CircleShape)
                                .background(colors.navIndicator)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GroupMode.entries.forEach { mode ->
                            val isSelected = state.groupMode == mode
                            val icon = when (mode) {
                                GroupMode.MONTH -> if (isSelected) Icons.Rounded.CalendarMonth else Icons.Outlined.CalendarMonth
                                GroupMode.FOLDER -> if (isSelected) Icons.Rounded.Folder else Icons.Outlined.Folder
                                GroupMode.RANDOM -> Icons.Rounded.Shuffle
                            }
                            FilesFloatingNavItem(
                                label = mode.label,
                                icon = icon,
                                isSelected = isSelected,
                                onClick = {
                                    if (!isSelected) haptics.tick()
                                    onSelectGroupMode(mode)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SiftFilesSettingsSheet(
    hideReviewed: Boolean,
    sortOrder: SortOrder,
    activeSourceLabel: String,
    isSafSource: Boolean,
    hasStoragePermission: Boolean,
    onToggleHideReviewed: () -> Unit,
    onSelectSortOrder: (SortOrder) -> Unit,
    onRescan: () -> Unit,
    onPickFolder: () -> Unit,
    onSwitchToDeviceStorage: () -> Unit,
    onResetProgress: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SiftFilesTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sortDropdownExpanded by remember { mutableStateOf(false) }

    val sheetBg = if (colors.isDark) Color(0xFF0A0C0F) else colors.bg
    val groupBg = if (colors.isDark) Color(0xFF15191F) else colors.surfaceCard
    val controlBg = if (colors.isDark) Color(0xFF20262F) else colors.surfaceHigh
    val iconTint = colors.navIcon

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Settings",
                color = colors.textPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )

            // Group 1: Preferences (Hide reviewed switch + Sort order dropdown)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(groupBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleHideReviewed)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hide reviewed",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Hide groups with nothing left to review",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = hideReviewed,
                        onCheckedChange = { onToggleHideReviewed() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colors.accentSolid,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = if (colors.isDark) Color(0xFFB6BDC6) else Color.White,
                            uncheckedTrackColor = controlBg,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.divider,
                    modifier = Modifier.padding(start = 51.dp, end = 16.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sortDropdownExpanded = true }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = "Sort order",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(controlBg)
                                .clickable { sortDropdownExpanded = true }
                                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = sortOrder.label,
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = sortDropdownExpanded,
                            onDismissRequest = { sortDropdownExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = controlBg
                        ) {
                            SortOrder.entries.forEach { order ->
                                val isSelected = order == sortOrder
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = order.label,
                                            color = if (isSelected) colors.accent else colors.textPrimary,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = colors.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        sortDropdownExpanded = false
                                        onSelectSortOrder(order)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Group 2: Storage & library actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(groupBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onRescan)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = "Rescan files",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.divider,
                    modifier = Modifier.padding(start = 51.dp, end = 16.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onPickFolder)
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pick a folder",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = activeSourceLabel,
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (isSafSource && hasStoragePermission) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.divider,
                        modifier = Modifier.padding(start = 51.dp, end = 16.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onSwitchToDeviceStorage)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = "Switch to device storage",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Group 3: Destructive
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(groupBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onResetProgress)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = colors.coral,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = "Reset reviewed progress",
                        color = colors.coral,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.coral.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilesFloatingNavItem(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SiftFilesTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.06f else 1f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "filesNavIconScale"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .semantics {
                contentDescription = label
                role = Role.Tab
                selected = isSelected
            }
            .tactileScale(interactionSource, pressedScale = 0.91f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.navIcon,
            modifier = Modifier
                .size(21.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
    }
}

@Composable
private fun BucketCard(
    bucket: FileBucket,
    groupMode: GroupMode,
    selectedCategory: FileCategory?,
    onClick: () -> Unit
) {
    val colors = SiftFilesTheme.colors
    val isRandom = groupMode == GroupMode.RANDOM
    val progress = if (bucket.totalCount > 0) bucket.reviewedCount.toFloat() / bucket.totalCount else 0f
    val isCompleted = bucket.totalCount > 0 && bucket.remainingCount == 0
    val leadingIcon = when {
        isRandom -> Icons.Rounded.Shuffle
        selectedCategory != null -> categoryIcon(selectedCategory)
        groupMode == GroupMode.MONTH -> Icons.Rounded.CalendarMonth
        else -> Icons.Rounded.Folder
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BucketShape)
            .background(colors.surfaceCard)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(BucketIconShape)
                .background(colors.surfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colors.navIcon,
                modifier = Modifier.size(24.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = bucket.title,
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isCompleted && !isRandom) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Completed",
                        tint = colors.green,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Text(
                text = if (isRandom) {
                    bucket.formattedSize
                } else {
                    "${bucket.remainingCount} left of ${bucket.totalCount} · ${bucket.formattedSize}"
                },
                color = colors.textSecondary,
                fontSize = 12.sp,
                style = TabularStyle
            )

            if (!isRandom) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = if (isCompleted) colors.green else colors.accent,
                    trackColor = colors.surfaceHigh,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }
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
