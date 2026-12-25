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
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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

    var menuExpanded by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pillBottomPadding = if (navBottom > 24.dp) navBottom + 10.dp else maxOf(navBottom, 16.dp)
    val bottomClearance = pillBottomPadding + 68.dp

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
            // Symmetrical top bar: ThemeArtPill <-> centered "Sift Files" <-> borderless (Trash | ⋮) capsule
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
                        text = state.activeSourceLabel,
                        color = colors.textSecondary,
                        fontSize = 11.sp,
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
                            Box {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = if (state.stagedTrashCount > 0) colors.coral else colors.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (state.stagedTrashCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 2.dp, y = (-1).dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(colors.coral)
                                    )
                                }
                            }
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
                                    contentDescription = "Trash review (${state.stagedTrashCount})"
                                    role = Role.Button
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    haptics.tick()
                                    onOpenTrash()
                                }
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    contentDescription = "More options"
                                    role = Role.Button
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    haptics.tick()
                                    menuExpanded = true
                                }
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = if (colors.isDark) colors.surfaceHigh else colors.surface
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (state.hideReviewed) "✓ Hide reviewed" else "Hide reviewed",
                                    color = if (state.hideReviewed) colors.accent else colors.textPrimary,
                                    fontWeight = if (state.hideReviewed) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = if (state.hideReviewed) colors.accent else colors.textSecondary
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleHideReviewed()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Rescan files", color = colors.textPrimary) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colors.textSecondary)
                            },
                            onClick = {
                                menuExpanded = false
                                onRescan()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Pick a folder", color = colors.textPrimary) },
                            leadingIcon = {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = colors.textSecondary)
                            },
                            onClick = {
                                menuExpanded = false
                                onPickFolder()
                            }
                        )
                        if (state.isSafSource && hasStoragePermission) {
                            DropdownMenuItem(
                                text = { Text("Switch to All Storage", color = colors.accent) },
                                onClick = {
                                    menuExpanded = false
                                    onSwitchToDeviceStorage()
                                }
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
                        SortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (order == state.sortOrder) "✓ Sort: ${order.label}" else "Sort: ${order.label}",
                                        color = if (order == state.sortOrder) colors.accent else colors.textPrimary,
                                        fontWeight = if (order == state.sortOrder) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onSelectSortOrder(order)
                                }
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
                        DropdownMenuItem(
                            text = { Text("Reset reviewed progress", color = colors.coral) },
                            onClick = {
                                menuExpanded = false
                                showResetDialog = true
                            }
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = colors.divider)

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
                        top = 14.dp,
                        bottom = bottomClearance
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Clean borderless 4-stat strip (no Quick Clean button clutter!)
                    item(key = "summary") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(BucketShape)
                                .background(colors.surfaceCard)
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MetricCol("FILES", "${state.totalFiles}", colors.textPrimary, Modifier.weight(1f))
                            VerticalDivider(modifier = Modifier.height(30.dp), thickness = 0.5.dp, color = colors.divider)
                            MetricCol("REVIEWED", "${state.reviewedCount}/${state.totalFiles}", colors.green, Modifier.weight(1f))
                            VerticalDivider(modifier = Modifier.height(30.dp), thickness = 0.5.dp, color = colors.divider)
                            MetricCol("STAGED", formatByteSize(state.stagedTrashBytes), if (state.stagedTrashCount > 0) colors.coral else colors.textPrimary, Modifier.weight(1f))
                            VerticalDivider(modifier = Modifier.height(30.dp), thickness = 0.5.dp, color = colors.divider)
                            MetricCol("TOTAL", formatByteSize(state.totalSizeBytes), colors.textPrimary, Modifier.weight(1f))
                        }
                    }

                    // Borderless tonal filter chips: Hide reviewed + categories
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
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item(key = "HIDE_REVIEWED") {
                                FilterPill(
                                    label = if (state.hideReviewed) "Hiding reviewed" else "Hide reviewed",
                                    selected = state.hideReviewed,
                                    icon = Icons.Rounded.VisibilityOff,
                                    onClick = {
                                        haptics.tick()
                                        onToggleHideReviewed()
                                    }
                                )
                            }
                            items(categories, key = { it?.name ?: "ALL" }) { cat ->
                                val count = if (cat == null) state.totalFiles else (state.categoryCounts[cat] ?: 0)
                                if (cat == null || count > 0) {
                                    FilterPill(
                                        label = "${cat?.label ?: "All"} ($count)",
                                        selected = state.selectedCategory == cat,
                                        onClick = {
                                            haptics.tick()
                                            onSelectCategory(cat)
                                        }
                                    )
                                }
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
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (state.hideReviewed && state.totalFiles > 0) {
                                        Text(
                                            text = "All files reviewed",
                                            color = colors.textPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Every file in this view has been reviewed.",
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
                                            text = "Open the menu to pick Downloads or Documents, or grant All Files Access.",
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

        // Concentric borderless Instagram icon-only floating pill (Type · Folder · Month · Random)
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
                                GroupMode.TYPE -> if (isSelected) Icons.Rounded.Category else Icons.Outlined.Category
                                GroupMode.FOLDER -> if (isSelected) Icons.Rounded.Folder else Icons.Outlined.Folder
                                GroupMode.MONTH -> if (isSelected) Icons.Rounded.CalendarMonth else Icons.Outlined.CalendarMonth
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

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val colors = SiftFilesTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .tactileScale(interaction, 0.95f)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) colors.accentSoft else colors.surfaceCard)
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) colors.accentOnSoft else colors.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                color = if (selected) colors.accentOnSoft else colors.textSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                style = TabularStyle,
                maxLines = 1
            )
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
private fun MetricCol(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = SiftFilesTheme.colors
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = colors.textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp,
            maxLines = 1
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            style = TabularStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BucketCard(bucket: FileBucket, onClick: () -> Unit) {
    val colors = SiftFilesTheme.colors
    val progress = if (bucket.totalCount > 0) bucket.reviewedCount.toFloat() / bucket.totalCount else 0f
    val remText = if (bucket.remainingCount == 0) {
        val plural = if (bucket.totalCount == 1) "1 file" else "${bucket.totalCount} files"
        "$plural · All reviewed"
    } else {
        val plural = if (bucket.remainingCount == 1) "1 file" else "${bucket.remainingCount} files"
        "$plural left of ${bucket.totalCount}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BucketShape)
            .background(colors.surfaceCard)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = categoryIcon(bucket.categoryIcon),
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bucket.title,
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = remText,
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    style = TabularStyle
                )
            }
            Text(
                text = bucket.formattedSize,
                color = colors.textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = TabularStyle
            )
        }
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape),
            color = if (bucket.remainingCount == 0) colors.green else colors.accent,
            trackColor = colors.surfaceHigh,
            gapSize = 0.dp,
            drawStopIndicator = {}
        )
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
