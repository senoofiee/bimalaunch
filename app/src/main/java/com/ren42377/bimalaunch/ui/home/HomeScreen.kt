package com.ren42377.bimalaunch.ui.home

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Main launcher tab matching the reference screen with Anthropic colors,
 * a morphing school selector dropdown with "Tambahkan +" dialog, and clickable developer links.
 */
@Composable
fun HomeScreen(
    uiState: MainUiState,
    strings: AppStrings,
    playEntranceAnimation: Boolean,
    onEntranceFinished: () -> Unit,
    onEnterExam: (SchoolPortal) -> Unit,
    onSelectPortal: (String) -> Unit,
    onSavePortal: (
        editingPortalId: String?,
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String,
        customAppSignature: String
    ) -> Unit,
    onDeletePortal: (String) -> Unit,
    onOpenGithub: () -> Unit,
    onOpenWhatsapp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val density = LocalDensity.current

    var isDropdownOpen by remember { mutableStateOf(false) }
    var isMorphMounted by remember { mutableStateOf(false) }
    var dismissByFadeOnly by remember { mutableStateOf(false) }
    val morphProgress = remember { Animatable(0f) }
    val overlayFade = remember { Animatable(1f) }

    var showPortalDialog by remember { mutableStateOf(false) }
    var editingPortal by remember { mutableStateOf<SchoolPortal?>(null) }

    var rootPosition by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var selectorPosition by remember { mutableStateOf(Offset.Zero) }
    var selectorSize by remember { mutableStateOf(IntSize.Zero) }

    val selectedPortal = uiState.selectedPortal
    val slideOffsetPx = with(density) { 22.dp.toPx() }
    val initialProgress = if (playEntranceAnimation) 0f else 1f
    val greetingAnim = remember { Animatable(initialProgress) }
    val headlineAnim = remember { Animatable(initialProgress) }
    val buttonsAnim = remember { Animatable(initialProgress) }
    val devLabelAnim = remember { Animatable(initialProgress) }
    val devCardAnim = remember { Animatable(initialProgress) }

    LaunchedEffect(playEntranceAnimation) {
        if (playEntranceAnimation) {
            val spec = tween<Float>(durationMillis = 420, easing = BimaMotion.EaseOutSnappy)
            launch { greetingAnim.animateTo(1f, spec) }
            launch {
                delay(60)
                headlineAnim.animateTo(1f, spec)
            }
            launch {
                delay(120)
                buttonsAnim.animateTo(1f, spec)
            }
            launch {
                delay(180)
                devLabelAnim.animateTo(1f, spec)
            }
            devCardAnim.animateTo(1f, spec)
            onEntranceFinished()
        }
    }

    LaunchedEffect(isDropdownOpen) {
        if (isDropdownOpen) {
            dismissByFadeOnly = false
            overlayFade.snapTo(1f)
            isMorphMounted = true
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 260,
                    easing = BimaMotion.EaseOutSnappy
                )
            )
        } else if (isMorphMounted) {
            if (dismissByFadeOnly) {
                overlayFade.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 160,
                        easing = BimaMotion.EaseOutSnappy
                    )
                )
                isMorphMounted = false
                dismissByFadeOnly = false
                morphProgress.snapTo(0f)
                overlayFade.snapTo(1f)
            } else {
                morphProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 200,
                        easing = BimaMotion.EaseOutSnappy
                    )
                )
                isMorphMounted = false
            }
        }
    }

    BackHandler(enabled = isDropdownOpen) {
        isDropdownOpen = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                rootPosition = coordinates.positionInRoot()
                rootSize = coordinates.size
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.height(36.dp))

            Text(
                text = strings.homeGreeting,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary,
                modifier = Modifier.graphicsLayer {
                    alpha = greetingAnim.value
                    translationY = slideOffsetPx * (1f - greetingAnim.value)
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = strings.homeHeadline,
                style = MaterialTheme.typography.displayLarge,
                color = colors.textPrimary,
                modifier = Modifier.graphicsLayer {
                    alpha = headlineAnim.value
                    translationY = slideOffsetPx * (1f - headlineAnim.value)
                }
            )

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = buttonsAnim.value
                        translationY = slideOffsetPx * (1f - buttonsAnim.value)
                    },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (selectedPortal != null) {
                            onEnterExam(selectedPortal)
                        }
                    },
                    enabled = selectedPortal != null,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        disabledContainerColor = colors.surfaceDisabled,
                        disabledContentColor = colors.textDisabled
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(
                        text = strings.homeEnterButton,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        painter = painterResource(id = R.drawable.ic_akar_arrow_right),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { coordinates ->
                            selectorPosition = coordinates.positionInRoot()
                            selectorSize = coordinates.size
                        }
                        .graphicsLayer {
                            alpha = if (isMorphMounted) 1f - overlayFade.value else 1f
                        }
                ) {
                    OutlinedButton(
                        onClick = { isDropdownOpen = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        border = BorderStroke(1.dp, colors.borderPrimary),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = colors.textPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = selectedPortal?.name ?: strings.homeSelectSchool,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            painter = painterResource(id = R.drawable.ic_akar_chevron_down),
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(48.dp))

            Text(
                text = strings.developerLabel,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary,
                modifier = Modifier.graphicsLayer {
                    alpha = devLabelAnim.value
                    translationY = slideOffsetPx * (1f - devLabelAnim.value)
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(BimaMotion.RadiusLg),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = devCardAnim.value
                        translationY = slideOffsetPx * (1f - devCardAnim.value)
                    }
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DeveloperRow(
                        iconRes = R.drawable.ic_akar_github,
                        label = strings.githubLabel,
                        value = strings.githubHandle,
                        onClick = onOpenGithub
                    )
                    HorizontalDivider(
                        color = colors.borderSubtle,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    DeveloperRow(
                        iconRes = R.drawable.ic_akar_whatsapp,
                        label = strings.whatsappLabel,
                        value = strings.whatsappDisplay,
                        onClick = onOpenWhatsapp
                    )
                }
            }

            Spacer(modifier = Modifier.height(120.dp))
        }

        if (isMorphMounted && selectorSize.width > 0 && rootSize.width > 0) {
            val progress = morphProgress.value.coerceIn(0f, 1f)
            val horizontalPaddingPx = with(density) { 24.dp.toPx() }
            val startLeftPx = selectorPosition.x - rootPosition.x
            val startTopPx = selectorPosition.y - rootPosition.y
            val startWidthPx = selectorSize.width.toFloat()

            val targetLeftPx = horizontalPaddingPx
            val targetWidthPx = (rootSize.width - horizontalPaddingPx * 2f)
                .coerceAtLeast(startWidthPx)

            val currentLeftPx = lerpFloat(startLeftPx, targetLeftPx, progress)
            val currentWidthDp = with(density) {
                lerpFloat(startWidthPx, targetWidthPx, progress).toDp()
            }
            val cornerRadius = lerp(25.dp, BimaMotion.RadiusLg, progress)
            // Fades smoothly from transparent (matching the outlined button) to elevated surface.
            val containerColor = colors.surfaceElevated.copy(alpha = progress)
            val elevationDp = if (progress > 0.35f) {
                (((progress - 0.35f) / 0.65f) * 8f).dp
            } else {
                0.dp
            }

            val overlayAlpha = overlayFade.value
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.10f * progress * overlayAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        dismissByFadeOnly = false
                        isDropdownOpen = false
                    }
            )

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = currentLeftPx.roundToInt(),
                            y = startTopPx.roundToInt()
                        )
                    }
                    .width(currentWidthDp)
                    .graphicsLayer {
                        alpha = overlayAlpha
                    }
            ) {
                Surface(
                    shape = RoundedCornerShape(cornerRadius),
                    color = containerColor,
                    border = BorderStroke(1.dp, colors.borderPrimary),
                    shadowElevation = elevationDp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clickable {
                                dismissByFadeOnly = false
                                isDropdownOpen = false
                            }
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedPortal?.name ?: strings.homeSelectSchool,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            painter = painterResource(id = R.drawable.ic_akar_chevron_down),
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier
                                .size(15.dp)
                                .graphicsLayer {
                                    rotationZ = 180f * progress
                                }
                        )
                    }

                    AnimatedVisibility(
                        visible = isDropdownOpen || dismissByFadeOnly,
                        enter = expandVertically(
                            animationSpec = tween(
                                durationMillis = 240,
                                easing = BimaMotion.EaseOutSnappy
                            )
                        ) + fadeIn(
                            animationSpec = tween(
                                durationMillis = 160,
                                delayMillis = 50,
                                easing = BimaMotion.EaseOutSnappy
                            )
                        ),
                        exit = shrinkVertically(
                            animationSpec = tween(
                                durationMillis = 160,
                                easing = BimaMotion.EaseOutSnappy
                            )
                        ) + fadeOut(
                            animationSpec = tween(
                                durationMillis = 100,
                                easing = BimaMotion.EaseOutSnappy
                            )
                        )
                    ) {
                        val contentSlidePx = with(density) { 10.dp.toPx() }
                        val bodyFade = remember { Animatable(0f) }
                        val footerFade = remember { Animatable(0f) }

                        LaunchedEffect(isDropdownOpen) {
                            if (isDropdownOpen) {
                                bodyFade.snapTo(0f)
                                footerFade.snapTo(0f)
                                launch {
                                    delay(70)
                                    bodyFade.animateTo(
                                        1f,
                                        tween(240, easing = BimaMotion.EaseOutSnappy)
                                    )
                                }
                                launch {
                                    delay(130)
                                    footerFade.animateTo(
                                        1f,
                                        tween(240, easing = BimaMotion.EaseOutSnappy)
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                color = colors.borderSubtle,
                                modifier = Modifier.graphicsLayer { alpha = bodyFade.value }
                            )

                            if (uiState.portals.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = bodyFade.value
                                            translationY = contentSlidePx * (1f - bodyFade.value)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 14.dp)
                                        .clip(RoundedCornerShape(BimaMotion.RadiusMd))
                                        .background(colors.surfaceCard)
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_akar_globe),
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.dropdownEmptyMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary
                                    )
                                }
                            } else {
                                val maxListHeightDp = with(density) {
                                    (rootSize.height - startTopPx - 230.dp.toPx())
                                        .toDp()
                                        .coerceIn(100.dp, 220.dp)
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = maxListHeightDp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    uiState.portals.forEachIndexed { index, portal ->
                                        val isSelected = portal.id == uiState.selectedPortalId
                                        PortalDropdownItem(
                                            portal = portal,
                                            index = index,
                                            visible = isDropdownOpen,
                                            isSelected = isSelected,
                                            editDescription = strings.dialogEditTitle,
                                            onClick = {
                                                onSelectPortal(portal.id)
                                                isDropdownOpen = false
                                            },
                                            onEdit = {
                                                dismissByFadeOnly = true
                                                isDropdownOpen = false
                                                editingPortal = portal
                                                showPortalDialog = true
                                            },
                                            onDelete = {
                                                onDeletePortal(portal.id)
                                            }
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(
                                color = colors.borderSubtle,
                                modifier = Modifier.graphicsLayer { alpha = footerFade.value }
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = footerFade.value
                                        translationY = contentSlidePx * (1f - footerFade.value)
                                    }
                                    .padding(12.dp)
                            ) {
                                Button(
                                    onClick = {
                                        dismissByFadeOnly = true
                                        isDropdownOpen = false
                                        editingPortal = null
                                        showPortalDialog = true
                                    },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primary,
                                        contentColor = colors.onPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                ) {
                                    Text(
                                        text = strings.dropdownAddButton,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_akar_plus),
                                        contentDescription = strings.dropdownAddButton,
                                        modifier = Modifier.size(16.dp)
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

    if (showPortalDialog) {
        AddSchoolDialog(
            strings = strings,
            editingPortal = editingPortal,
            onDismiss = {
                showPortalDialog = false
                editingPortal = null
            },
            onSave = { name, url, customUserAgent, examKey, customAppSignature ->
                onSavePortal(
                    editingPortal?.id,
                    name,
                    url,
                    customUserAgent,
                    examKey,
                    customAppSignature
                )
                showPortalDialog = false
                editingPortal = null
            }
        )
    }
}

@Composable
private fun PortalDropdownItem(
    portal: SchoolPortal,
    index: Int,
    visible: Boolean,
    isSelected: Boolean,
    editDescription: String,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = BimaTheme.colors
    val density = LocalDensity.current
    val slidePx = with(density) { 8.dp.toPx() }
    val itemFade = remember(portal.id) { Animatable(0f) }

    LaunchedEffect(visible, portal.id) {
        if (visible) {
            itemFade.snapTo(0f)
            delay((75L + index * 35L).coerceAtMost(215L))
            itemFade.animateTo(1f, tween(220, easing = BimaMotion.EaseOutSnappy))
        }
    }

    val itemShape = RoundedCornerShape(BimaMotion.RadiusMd)

    Surface(
        shape = itemShape,
        color = if (isSelected) colors.surfaceCard else Color.Transparent,
        border = if (isSelected) BorderStroke(1.dp, colors.borderSubtle) else null,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = itemFade.value
                translationY = slidePx * (1f - itemFade.value)
            }
            .clip(itemShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(
                    id = if (isSelected) R.drawable.ic_akar_circle_check else R.drawable.ic_akar_globe
                ),
                contentDescription = null,
                tint = if (isSelected) colors.primary else colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = portal.name,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = UrlSanitizer.extractDisplayHost(portal.url),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_akar_edit),
                    contentDescription = editDescription,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_akar_trash),
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun DeveloperRow(
    @DrawableRes iconRes: Int,
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val colors = BimaTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = colors.textPrimary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary
        )
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float {
    return start + (stop - start) * fraction
}
