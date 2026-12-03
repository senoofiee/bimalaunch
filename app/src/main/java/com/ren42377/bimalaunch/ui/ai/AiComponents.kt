package com.ren42377.bimalaunch.ui.ai

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.FloatlyMotion
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors

@Composable
fun Akar(
    icon: Int,
    label: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = LocalBimaColors.current.textPrimary,
    size: Dp = 22.dp
) {
    Icon(painterResource(icon), label, modifier.size(size), tint)
}

@Composable
fun IconAction(
    icon: Int,
    label: String,
    enabled: Boolean = true,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    onClick: () -> Unit
) {
    val colors = LocalBimaColors.current
    Box(
        Modifier.size(size).clip(BimaShape.Medium).clickable(
            enabled = enabled,
            role = Role.Button,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        ),
        contentAlignment = Alignment.Center
    ) {
        Akar(
            icon = icon,
            label = label,
            tint = if (enabled) colors.textPrimary else colors.textDisabled,
            size = iconSize
        )
    }
}

@Composable
fun Action(
    label: String,
    icon: Int? = null,
    filled: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalBimaColors.current
    val tint by animateColorAsState(
        when {
            !enabled -> colors.textDisabled
            filled -> colors.onPrimary
            else -> colors.textPrimary
        },
        BimaMotion.baseTween(),
        label = "action-text"
    )
    val background by animateColorAsState(
        when {
            !enabled -> colors.surfaceDisabled
            filled -> colors.primary
            else -> colors.surfaceCard
        },
        BimaMotion.baseTween(),
        label = "action-background"
    )
    val borderColor by animateColorAsState(
        if (filled && enabled) colors.primary else colors.borderSubtle,
        BimaMotion.baseTween(),
        label = "action-border"
    )
    val minHeight = if (compact) 36.dp else 44.dp
    val hPad = if (compact) 11.dp else 14.dp
    val vPad = if (compact) 6.dp else 8.dp
    val iconSize = if (compact) 16.dp else 19.dp

    Row(
        modifier.sizeIn(minHeight = minHeight).clip(BimaShape.Pill)
            .background(background)
            .border(1.dp, borderColor, BimaShape.Pill)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = hPad, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp, Alignment.CenterHorizontally)
    ) {
        icon?.let { Akar(it, tint = tint, size = iconSize) }
        Text(
            text = label,
            color = tint,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BimaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    leadingIcon: Int? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 3,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val colors = LocalBimaColors.current
    val focusRequester = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val borderColor by animateColorAsState(
        if (isFocused) colors.borderPrimary else colors.borderSubtle,
        BimaMotion.fastTween(),
        label = "field-border"
    )
    val labelColor = if (isFocused) colors.textPrimary else colors.textSecondary

    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = labelColor
            )
            Spacer(modifier = Modifier.height(5.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (singleLine) 44.dp else 40.dp)
                .clip(BimaShape.Medium)
                .background(if (enabled) colors.surfaceCard else colors.surfaceDisabled)
                .border(1.dp, borderColor, BimaShape.Medium)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null
                ) {
                    focusRequester.requestFocus()
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Akar(
                    icon = leadingIcon,
                    tint = if (isFocused) colors.primary else colors.textSecondary,
                    size = 17.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = if (enabled) colors.textPrimary else colors.textDisabled
                ),
                cursorBrush = SolidColor(colors.primary),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                interactionSource = interactionSource,
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textDisabled,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
            )
        }
    }
}

@Composable
fun <T> FloatlyTransition(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val offset = with(LocalDensity.current) { 18.dp.roundToPx() }
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            (FloatlyMotion.enter(offset) togetherWith FloatlyMotion.exit(offset))
                .using(SizeTransform(clip = true) { _, _ -> tween(260, easing = BimaMotion.EaseOutSnappy) })
        },
        label = "screen"
    ) { content(it) }
}

@Composable
fun FloatlyVisible(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val offset = with(LocalDensity.current) { 14.dp.roundToPx() }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = FloatlyMotion.enter(offset),
        exit = FloatlyMotion.exit(offset)
    ) {
        content()
    }
}

/**
 * Full-screen animated modal overlay with scrim fade, hardware back handling,
 * system-bar and IME padding, and an elevated rounded card container.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun BimaModalOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 460.dp,
    horizontalPadding: Dp = 20.dp,
    verticalPadding: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalBimaColors.current
    BackHandler(enabled = visible) { onDismiss() }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(220, easing = BimaMotion.EaseOutSnappy)),
        exit = fadeOut(tween(160, easing = BimaMotion.EaseOutSnappy))
    ) {
        val density = LocalDensity.current
        val slidePx = with(density) { 18.dp.roundToPx() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = BimaShape.Large,
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier
                    .widthIn(max = maxWidth)
                    .fillMaxWidth()
                    .animateEnterExit(
                        enter = scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy)
                        ) + slideInVertically(
                            initialOffsetY = { slidePx },
                            animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy)
                        ),
                        exit = scaleOut(
                            targetScale = 0.96f,
                            animationSpec = tween(160, easing = BimaMotion.EaseOutSnappy)
                        ) + slideOutVertically(
                            targetOffsetY = { slidePx / 2 },
                            animationSpec = tween(160, easing = BimaMotion.EaseOutSnappy)
                        )
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                Column(content = content)
            }
        }
    }
}
