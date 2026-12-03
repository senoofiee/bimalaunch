package com.ren42377.bimalaunch.ui.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ai.chat.ProviderConfig
import com.ren42377.bimalaunch.ai.chat.ResolvedModel
import com.ren42377.bimalaunch.ai.chat.effortLabel
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors
import kotlin.math.roundToInt

/**
 * Inline model and effort selector sheet rendered inside the Chat overlay card.
 * Lists only models already added in Settings.
 */
@Composable
fun ModelPickerSheet(
    providers: List<ProviderConfig>,
    active: ResolvedModel?,
    onSelectModel: (providerId: String, modelId: String) -> Unit,
    onSelectEffort: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Pilih model",
    showEfforts: Boolean = true,
    emptyMessage: String = "Belum ada model yang ditambahkan. Tambahkan penyedia dan model di Pengaturan aplikasi BimaLaunch.",
    maxSheetHeight: Dp = 320.dp,
    sheetModifier: Modifier = Modifier
) {
    val colors = LocalBimaColors.current
    val configuredProviders = remember(providers) { providers.filter { it.models.isNotEmpty() } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(sheetModifier)
                .padding(8.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            val effectiveMaxHeight = minOf(maxSheetHeight, (maxHeight - 8.dp).coerceAtLeast(140.dp))
            val sheetProgress = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                sheetProgress.animateTo(1f, tween(240, easing = BimaMotion.EaseOutSnappy))
            }
            val entranceSlidePx = with(LocalDensity.current) { 28.dp.toPx() }
            Surface(
                shape = BimaShape.Large,
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val progress = sheetProgress.value
                        alpha = progress
                        translationY = (1f - progress) * entranceSlidePx
                        val scale = 0.97f + 0.03f * progress
                        scaleX = scale
                        scaleY = scale
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = effectiveMaxHeight)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    IconAction(
                        icon = R.drawable.ic_akar_cross,
                        label = "Tutup pemilih model",
                        size = 30.dp,
                        iconSize = 14.dp,
                        onClick = onDismiss
                    )
                }

                if (configuredProviders.isEmpty()) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        configuredProviders.forEachIndexed { providerIndex, provider ->
                            if (providerIndex > 0) {
                                HorizontalDivider(color = colors.borderSubtle)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = provider.label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                provider.models.forEach { model ->
                                    val isSelected = active?.provider?.id == provider.id &&
                                        active.model.id == model.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(BimaShape.Pill)
                                            .background(if (isSelected) colors.primary else colors.surfaceCard)
                                            .border(
                                                1.dp,
                                                if (isSelected) colors.primary else colors.borderSubtle,
                                                BimaShape.Pill
                                            )
                                            .clickable(role = Role.Button) {
                                                onSelectModel(provider.id, model.id)
                                                if (!showEfforts || model.efforts.size < 2) onDismiss()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = model.id,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color = if (isSelected) colors.onPrimary else colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val tint = if (isSelected) colors.onPrimary.copy(alpha = 0.85f) else colors.textSecondary
                                        if (model.supportsImages) {
                                            Akar(R.drawable.ic_akar_image, tint = tint, size = 13.dp)
                                        }
                                        if (model.supportsTools) {
                                            Akar(R.drawable.ic_akar_wrench, tint = tint, size = 13.dp)
                                        }
                                        if (model.supportsWebSearch) {
                                            Akar(R.drawable.ic_akar_globe, tint = tint, size = 13.dp)
                                        }
                                        if (isSelected) {
                                            Akar(R.drawable.ic_akar_check, tint = colors.onPrimary, size = 14.dp)
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = showEfforts && isSelected && model.efforts.size >= 2,
                                        enter = expandVertically(tween(200, easing = BimaMotion.EaseOutSnappy)) +
                                            fadeIn(tween(180, easing = BimaMotion.EaseOutSnappy)),
                                        exit = shrinkVertically(tween(160, easing = BimaMotion.EaseOutSnappy)) +
                                            fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy))
                                    ) {
                                        EffortSteppedSelector(
                                            efforts = model.efforts,
                                            selected = active?.effort ?: model.effectiveEffort(null),
                                            onSelect = onSelectEffort,
                                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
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
    }
}

/**
 * Interactive stepped effort selector styled in BimaLaunch colors.
 */
@Composable
private fun EffortSteppedSelector(
    efforts: List<String>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (efforts.size < 2) return
    val colors = LocalBimaColors.current
    val lastIndex = efforts.lastIndex
    val selectedIndex = efforts.indexOf(selected).coerceIn(0, lastIndex)
    val activeEffort = efforts[selectedIndex]

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "EFFORT",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            Text(
                text = effortLabel(activeEffort),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        ) {
            val density = LocalDensity.current
            val thumbSizePx = with(density) { 20.dp.toPx() }
            val trackHeightPx = with(density) { 10.dp.toPx() }
            val dotHalfPx = with(density) { 2.5.dp.toPx() }.roundToInt()
            val totalWidthPx = constraints.maxWidth.coerceAtLeast(1)
            val maxPx = (totalWidthPx - thumbSizePx).coerceAtLeast(1f)
            var dragFraction by remember(selectedIndex, efforts) {
                mutableFloatStateOf(selectedIndex.toFloat() / lastIndex)
            }
            val currentSelected by rememberUpdatedState(selected)
            val currentOnSelect by rememberUpdatedState(onSelect)

            fun indexForX(x: Float): Int {
                val fraction = ((x - thumbSizePx / 2f) / maxPx).coerceIn(0f, 1f)
                return (fraction * lastIndex).roundToInt().coerceIn(0, lastIndex)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(efforts) {
                        detectTapGestures { offset ->
                            val picked = indexForX(offset.x)
                            dragFraction = picked.toFloat() / lastIndex
                            currentOnSelect(efforts[picked])
                        }
                    }
                    .pointerInput(efforts) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                val picked = (dragFraction * lastIndex).roundToInt().coerceIn(0, lastIndex)
                                dragFraction = picked.toFloat() / lastIndex
                                currentOnSelect(efforts[picked])
                            }
                        ) { change, _ ->
                            change.consume()
                            val fraction = ((change.position.x - thumbSizePx / 2f) / maxPx).coerceIn(0f, 1f)
                            dragFraction = fraction
                            val picked = (fraction * lastIndex).roundToInt().coerceIn(0, lastIndex)
                            if (efforts[picked] != currentSelected) currentOnSelect(efforts[picked])
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                // Background track.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(density) { trackHeightPx.toDp() })
                        .clip(BimaShape.Pill)
                        .background(colors.surfaceDisabled)
                )
                // Active filled track.
                val fillWidthPx = thumbSizePx / 2f + dragFraction * maxPx
                Box(
                    modifier = Modifier
                        .height(with(density) { trackHeightPx.toDp() })
                        .clip(BimaShape.Pill)
                        .background(colors.primary)
                        .fillMaxWidth(fraction = (fillWidthPx / totalWidthPx).coerceIn(0.05f, 1f))
                )
                // Stop dots.
                for (stop in 0..lastIndex) {
                    val stopX = (thumbSizePx / 2f + (stop.toFloat() / lastIndex) * maxPx).roundToInt()
                    val passed = stop.toFloat() / lastIndex <= dragFraction + 0.01f
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(stopX - dotHalfPx, 0) }
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                if (passed) colors.onPrimary.copy(alpha = 0.65f)
                                else colors.textSecondary.copy(alpha = 0.45f)
                            )
                    )
                }
                // Thumb.
                val thumbX = (dragFraction * maxPx).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(thumbX, 0) }
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceElevated)
                        .border(2.dp, colors.primary, CircleShape)
                )
            }
        }
    }
}
