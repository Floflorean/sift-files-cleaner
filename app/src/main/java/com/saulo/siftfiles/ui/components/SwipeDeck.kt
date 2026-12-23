package com.saulo.siftfiles.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saulo.siftfiles.model.FileItem
import com.saulo.siftfiles.ui.theme.KeepGreen
import com.saulo.siftfiles.ui.theme.TrashRed
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CardShape = RoundedCornerShape(22.dp)
private val StampShape = RoundedCornerShape(999.dp)
private val SnapBackSpring = spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)

private class ExitingCard(
    val item: FileItem,
    val isKeep: Boolean,
    val startX: Float
)

@Composable
fun SwipeDeck(
    topItem: FileItem?,
    nextItem: FileItem?,
    isAudioPaused: Boolean,
    programmaticSwipe: Pair<String, Boolean>?, // (fileId, isKeep)
    onProgrammaticConsumed: () -> Unit,
    onSwipeKeep: (FileItem) -> Boolean,
    onSwipeTrash: (FileItem) -> Boolean,
    onInspect: (FileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val exitingCards = remember { mutableStateListOf<ExitingCard>() }

    // Prune exiting card if Undo restored the same item
    LaunchedEffect(topItem?.id) {
        val topId = topItem?.id ?: return@LaunchedEffect
        exitingCards.removeAll { it.item.id == topId }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(300f)
        val thresholdPx = widthPx * 0.28f

        var dragX by remember(topItem?.id) { mutableFloatStateOf(0f) }
        var committedId by remember(topItem?.id) { mutableStateOf<String?>(null) }
        var snapJob by remember(topItem?.id) { mutableStateOf<Job?>(null) }

        fun triggerExit(item: FileItem, isKeep: Boolean, fromX: Float) {
            if (committedId == item.id) return
            val accepted = if (isKeep) onSwipeKeep(item) else onSwipeTrash(item)
            if (!accepted) return
            committedId = item.id
            if (exitingCards.size >= 4) exitingCards.removeAt(0)
            exitingCards.add(ExitingCard(item = item, isKeep = isKeep, startX = fromX))
        }

        // Handle bottom button taps (Trash / Keep)
        LaunchedEffect(programmaticSwipe, topItem?.id) {
            val req = programmaticSwipe ?: return@LaunchedEffect
            val cur = topItem ?: return@LaunchedEffect
            if (req.first == cur.id) {
                onProgrammaticConsumed()
                triggerExit(cur, req.second, dragX)
            }
        }

        // Background next card
        if (nextItem != null) {
            key(nextItem.id) {
                val ratio = (abs(dragX) / thresholdPx).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = 0.95f + ratio * 0.05f
                            scaleX = s
                            scaleY = s
                            translationY = (1f - ratio) * 28f
                            alpha = 0.65f + ratio * 0.35f
                        }
                ) {
                    FileSwipeCardSurface(
                        item = nextItem,
                        isActive = false,
                        isAudioPaused = true,
                        dragRatio = 0f,
                        onInspect = {}
                    )
                }
            }
        }

        // Active top card
        if (topItem != null) {
            key(topItem.id) {
                val velocityTracker = remember(topItem.id) { VelocityTracker() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = dragX
                            rotationZ = (dragX / widthPx) * 12f
                        }
                        .pointerInput(topItem.id) {
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    snapJob?.cancel()
                                    velocityTracker.resetTracking()
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    dragX += dragAmount
                                },
                                onDragEnd = {
                                    val vx = velocityTracker.calculateVelocity().x.coerceIn(-4000f, 4000f)
                                    when {
                                        dragX > thresholdPx || vx > 900f -> triggerExit(topItem, true, dragX)
                                        dragX < -thresholdPx || vx < -900f -> triggerExit(topItem, false, dragX)
                                        else -> {
                                            val start = dragX
                                            snapJob?.cancel()
                                            snapJob = scope.launch {
                                                val anim = Animatable(start)
                                                anim.animateTo(0f, SnapBackSpring) {
                                                    dragX = value
                                                }
                                            }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val start = dragX
                                    snapJob?.cancel()
                                    snapJob = scope.launch {
                                        val anim = Animatable(start)
                                        anim.animateTo(0f, SnapBackSpring) {
                                            dragX = value
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    FileSwipeCardSurface(
                        item = topItem,
                        isActive = true,
                        isAudioPaused = isAudioPaused,
                        dragRatio = (dragX / thresholdPx).coerceIn(-1f, 1f),
                        onInspect = { onInspect(topItem) }
                    )
                }
            }
        }

        // Rapid-fire exiting cards layer
        exitingCards.forEach { exiting ->
            key("exit_${exiting.item.id}") {
                val animX = remember { Animatable(exiting.startX) }
                val animAlpha = remember { Animatable(1f) }
                LaunchedEffect(exiting.item.id) {
                    val targetX = if (exiting.isKeep) widthPx * 1.45f else -widthPx * 1.45f
                    val j1 = launch { animX.animateTo(targetX, tween(220)) }
                    val j2 = launch { animAlpha.animateTo(0f, tween(200)) }
                    j1.join()
                    j2.join()
                    exitingCards.remove(exiting)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = animX.value
                            rotationZ = (animX.value / widthPx) * 14f
                            alpha = animAlpha.value
                        }
                ) {
                    FileSwipeCardSurface(
                        item = exiting.item,
                        isActive = false,
                        isAudioPaused = true,
                        dragRatio = if (exiting.isKeep) 1f else -1f,
                        onInspect = {}
                    )
                }
            }
        }
    }
}

@Composable
private fun FileSwipeCardSurface(
    item: FileItem,
    isActive: Boolean,
    isAudioPaused: Boolean,
    dragRatio: Float,
    onInspect: () -> Unit
) {
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = StampShape
                    ) {
                        Text(
                            text = item.extension.uppercase().ifBlank { item.category.badge },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.formattedSize} · ${item.folderName} · ${item.formattedDate}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onInspect, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = "Inspect file",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                // Live Preview Body
                FilePreviewContent(
                    item = item,
                    isActive = isActive,
                    isAudioPaused = isAudioPaused,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }

            // KEEP stamp
            if (dragRatio > 0.08f) {
                Surface(
                    shape = StampShape,
                    color = KeepGreen.copy(alpha = 0.18f),
                    border = BorderStroke(2.dp, KeepGreen),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 68.dp, start = 20.dp)
                        .alpha(dragRatio.coerceIn(0f, 1f))
                ) {
                    Text(
                        text = "KEEP",
                        color = KeepGreen,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            // TRASH stamp
            if (dragRatio < -0.08f) {
                Surface(
                    shape = StampShape,
                    color = TrashRed.copy(alpha = 0.18f),
                    border = BorderStroke(2.dp, TrashRed),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 68.dp, end = 20.dp)
                        .alpha((-dragRatio).coerceIn(0f, 1f))
                ) {
                    Text(
                        text = "TRASH",
                        color = TrashRed,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
