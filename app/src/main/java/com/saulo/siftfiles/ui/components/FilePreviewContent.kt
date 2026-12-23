package com.saulo.siftfiles.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.saulo.siftfiles.data.DocBlock
import com.saulo.siftfiles.data.DocumentPreviewParser
import com.saulo.siftfiles.data.PdfPageBitmap
import com.saulo.siftfiles.data.SpreadsheetPreview
import com.saulo.siftfiles.data.WordPreview
import com.saulo.siftfiles.model.FileCategory
import com.saulo.siftfiles.model.FileItem
import com.saulo.siftfiles.model.formatDurationMs
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun FilePreviewContent(
    item: FileItem,
    isActive: Boolean,
    isAudioPaused: Boolean,
    modifier: Modifier = Modifier
) {
    when (item.category) {
        FileCategory.PDF -> PdfPreviewPane(item = item, modifier = modifier)
        FileCategory.SPREADSHEET -> SpreadsheetPreviewPane(item = item, modifier = modifier)
        FileCategory.WORD -> WordPreviewPane(item = item, modifier = modifier)
        FileCategory.AUDIO -> AudioPreviewPane(
            item = item,
            isActive = isActive,
            isPaused = isAudioPaused,
            modifier = modifier
        )
        FileCategory.TEXT -> TextPreviewPane(item = item, modifier = modifier)
        FileCategory.IMAGE -> ImagePreviewPane(item = item, modifier = modifier)
        FileCategory.OTHER -> GenericFilePane(item = item, modifier = modifier)
    }
}

@Composable
private fun PdfPreviewPane(item: FileItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var pageIndex by remember(item.id) { mutableIntStateOf(0) }
    var rendered by remember(item.id) { mutableStateOf<PdfPageBitmap?>(null) }
    var isLoading by remember(item.id) { mutableStateOf(true) }

    LaunchedEffect(item.id, pageIndex) {
        isLoading = true
        val bmp = DocumentPreviewParser.renderPdfPage(
            context = context,
            uri = item.uri,
            absolutePath = item.absolutePath,
            pageIndex = pageIndex,
            targetWidthPx = 1080
        )
        rendered?.bitmap?.recycle()
        rendered = bmp
        isLoading = false
    }

    DisposableEffect(item.id) {
        onDispose {
            rendered?.bitmap?.recycle()
            rendered = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val page = rendered
            when {
                page != null -> {
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(8.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Image(
                            bitmap = page.bitmap.asImageBitmap(),
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                isLoading -> CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 2.5.dp)
                else -> Text(
                    text = "Could not render PDF page",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val total = rendered?.totalPages ?: 1
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Page ${pageIndex + 1} of $total",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(
                        onClick = { if (pageIndex > 0) pageIndex-- },
                        enabled = pageIndex > 0 && !isLoading,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous page", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalIconButton(
                        onClick = { if (pageIndex < total - 1) pageIndex++ },
                        enabled = pageIndex < total - 1 && !isLoading,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Next page", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SpreadsheetPreviewPane(item: FileItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var preview by remember(item.id) { mutableStateOf<SpreadsheetPreview?>(null) }
    var selectedSheet by remember(item.id) { mutableIntStateOf(0) }

    LaunchedEffect(item.id) {
        preview = DocumentPreviewParser.parseSpreadsheet(
            context = context,
            uri = item.uri,
            absolutePath = item.absolutePath,
            extension = item.extension
        )
    }

    val data = preview
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        if (data == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
            }
            return
        }

        val sheet = data.sheets.getOrNull(selectedSheet)
        if (sheet == null || sheet.rows.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Empty sheet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val colCount = sheet.rows.maxOfOrNull { it.size }?.coerceIn(1, 16) ?: 1
            val hScroll = rememberScrollState()
            val vScroll = rememberScrollState()
            val borderColor = MaterialTheme.colorScheme.outlineVariant

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(vScroll)
                    .horizontalScroll(hScroll)
            ) {
                // Column header row (A, B, C...)
                Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .border(0.5.dp, borderColor)
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("#", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    for (c in 0 until colCount) {
                        Box(
                            modifier = Modifier
                                .width(116.dp)
                                .border(0.5.dp, borderColor)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = colIndexToLetter(c),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Data rows
                sheet.rows.forEachIndexed { rIdx, rowCells ->
                    val isHeaderRow = rIdx == 0
                    val rowBg = if (isHeaderRow) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        Color.Transparent
                    }
                    Row(modifier = Modifier.background(rowBg)) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(0.5.dp, borderColor)
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${rIdx + 1}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        for (c in 0 until colCount) {
                            val cellText = rowCells.getOrNull(c).orEmpty()
                            Box(
                                modifier = Modifier
                                    .width(116.dp)
                                    .border(0.5.dp, borderColor)
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = cellText,
                                    fontSize = 12.sp,
                                    fontWeight = if (isHeaderRow) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom sheet tabs
        if (data.sheets.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 1.dp) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(data.sheets) { idx, s ->
                        FilterChip(
                            selected = idx == selectedSheet,
                            onClick = { selectedSheet = idx },
                            label = { Text(s.name, maxLines = 1) }
                        )
                    }
                }
            }
        }
    }
}

private fun colIndexToLetter(index: Int): String {
    var n = index
    val sb = StringBuilder()
    while (n >= 0) {
        sb.insert(0, ('A'.code + (n % 26)).toChar())
        n = (n / 26) - 1
    }
    return sb.toString()
}

@Composable
private fun WordPreviewPane(item: FileItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var preview by remember(item.id) { mutableStateOf<WordPreview?>(null) }

    LaunchedEffect(item.id) {
        preview = DocumentPreviewParser.parseWordDocument(
            context = context,
            uri = item.uri,
            absolutePath = item.absolutePath,
            extension = item.extension
        )
    }

    val data = preview
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (data == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
            }
            return
        }

        // Always 100% white A4 paper sheet even in Dark Mode
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(8.dp),
            shadowElevation = 3.dp,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(data.blocks) { _, block ->
                    when (block) {
                        is DocBlock.Heading -> {
                            Text(
                                text = block.text,
                                fontSize = when (block.level) {
                                    1 -> 18.sp
                                    2 -> 15.sp
                                    else -> 13.5.sp
                                },
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A)
                            )
                        }
                        is DocBlock.Paragraph -> {
                            Text(
                                text = block.text,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = Color(0xFF334155)
                            )
                        }
                        is DocBlock.Table -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, Color(0xFFCBD5E1), RoundedCornerShape(4.dp))
                            ) {
                                block.rows.forEachIndexed { rIdx, cells ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (rIdx == 0) Color(0xFFF1F5F9) else Color.White)
                                    ) {
                                        cells.forEach { cell ->
                                            Text(
                                                text = cell,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                                color = Color(0xFF1E293B),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .border(0.5.dp, Color(0xFFE2E8F0))
                                                    .padding(6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Word Document · ~${data.wordCount} words",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "A4 Preview",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AudioPreviewPane(
    item: FileItem,
    isActive: Boolean,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val activeState by rememberUpdatedState(isActive)
    val pausedState by rememberUpdatedState(isPaused)

    var isPlaying by remember(item.id) { mutableStateOf(false) }
    var positionMs by remember(item.id) { mutableLongStateOf(0L) }
    var durationMs by remember(item.id) { mutableLongStateOf(0L) }

    val exoPlayer = remember(item.id) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setMediaItem(Media3Item.fromUri(item.uri))
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
            }
        }
        exoPlayer.addListener(listener)

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(isActive, isPaused) {
        if (!isActive || isPaused) {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(isPlaying, activeState, pausedState) {
        while (isPlaying && activeState && !pausedState) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (durationMs <= 0L) durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(200L)
        }
    }

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val barCount = 28

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.AudioFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = item.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${item.extension.uppercase()} · ${item.formattedSize}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(22.dp))

        // Static stylized waveform with played progress tint
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val litCount = (progress * barCount).toInt()
            for (i in 0 until barCount) {
                val hDp = (14 + (abs(sin(i * 0.65 + item.name.length)) * 36)).dp
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(hDp)
                        .clip(CircleShape)
                        .background(
                            if (i < litCount) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline
                        )
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Slider(
            value = progress,
            onValueChange = { pct ->
                if (durationMs > 0L) {
                    val target = (pct * durationMs).toLong()
                    positionMs = target
                    exoPlayer.seekTo(target)
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                }
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isPlaying) "Pause" else "Play")
            }

            Text(
                text = "${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TextPreviewPane(item: FileItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var content by remember(item.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(item.id) {
        content = DocumentPreviewParser.readTextPreview(context, item.uri, item.absolutePath)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val text = content
        if (text == null) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).size(28.dp), strokeWidth = 2.5.dp)
        } else {
            val lines = remember(text) { text.lines().take(250) }
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(lines) { idx, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "${idx + 1}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 26.dp)
                        )
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImagePreviewPane(item: FileItem, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
        )
    }
}

@Composable
private fun GenericFilePane(item: FileItem, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = item.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${item.extension.uppercase()} · ${item.formattedSize}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
