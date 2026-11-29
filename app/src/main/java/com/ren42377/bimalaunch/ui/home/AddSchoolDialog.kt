package com.ren42377.bimalaunch.ui.home

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme
import kotlin.math.roundToInt

private val FieldShape = RoundedCornerShape(BimaMotion.RadiusMd)

/**
 * In-window modal overlay for adding or editing a school Bimasoft portal.
 * Supports morphing seamlessly from [sourceBounds] (the website picker card) into
 * the centered modal dialog, falling back to a scale-fade entrance when null.
 */
@Composable
fun AddSchoolDialog(
    visible: Boolean,
    strings: AppStrings,
    editingPortal: SchoolPortal?,
    sourceBounds: Rect? = null,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String,
        customAppSignature: String
    ) -> Unit
) {
    var isMounted by remember { mutableStateOf(visible) }
    var openSessionId by remember { mutableIntStateOf(0) }
    var activeSourceBounds by remember { mutableStateOf<Rect?>(null) }
    val morphProgress = remember { Animatable(if (visible && sourceBounds != null) 0f else 1f) }
    val overlayAlpha = remember { Animatable(if (visible) 1f else 0f) }

    LaunchedEffect(visible) {
        if (visible) {
            openSessionId++
            activeSourceBounds = sourceBounds
            isMounted = true
            if (sourceBounds != null) {
                overlayAlpha.snapTo(1f)
                morphProgress.snapTo(0f)
                morphProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 360,
                        easing = BimaMotion.EaseOutSnappy
                    )
                )
            } else {
                morphProgress.snapTo(1f)
                overlayAlpha.snapTo(0f)
                overlayAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 200,
                        easing = BimaMotion.EaseOutSnappy
                    )
                )
            }
        } else if (isMounted) {
            overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = 150,
                    easing = BimaMotion.EaseOutSnappy
                )
            )
            isMounted = false
            activeSourceBounds = null
        }
    }

    BackHandler(enabled = visible) {
        onDismiss()
    }

    if (!isMounted) {
        return
    }

    key(editingPortal, openSessionId) {
        AddSchoolDialogOverlay(
            strings = strings,
            editingPortal = editingPortal,
            sourceBounds = activeSourceBounds,
            morphProgressProvider = { morphProgress.value },
            overlayAlphaProvider = { overlayAlpha.value },
            onDismiss = onDismiss,
            onSave = onSave
        )
    }
}

@Composable
private fun AddSchoolDialogOverlay(
    strings: AppStrings,
    editingPortal: SchoolPortal?,
    sourceBounds: Rect?,
    morphProgressProvider: () -> Float,
    overlayAlphaProvider: () -> Float,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String,
        customAppSignature: String
    ) -> Unit
) {
    val colors = BimaTheme.colors
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    var name by remember { mutableStateOf(editingPortal?.name ?: "") }
    var url by remember { mutableStateOf(editingPortal?.url ?: "") }
    var customUserAgent by remember { mutableStateOf(editingPortal?.customUserAgent ?: "") }
    var examKey by remember { mutableStateOf(editingPortal?.examKey ?: "") }
    var customAppSignature by remember { mutableStateOf(editingPortal?.customAppSignature ?: "") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var urlError by remember { mutableStateOf<String?>(null) }

    val submitForm = {
        val trimmedName = name.trim()
        val trimmedUrl = url.trim()
        var valid = true
        if (trimmedName.isEmpty()) {
            nameError = strings.errorNameRequired
            valid = false
        }
        if (!UrlSanitizer.isValidWebUrl(trimmedUrl)) {
            urlError = strings.errorUrlInvalid
            valid = false
        }
        if (valid) {
            onSave(
                trimmedName,
                trimmedUrl,
                customUserAgent.trim(),
                examKey.trim(),
                customAppSignature.trim()
            )
        }
    }

    val safeInsets = WindowInsets.systemBars.union(WindowInsets.ime)
    val leftInset = safeInsets.getLeft(density, layoutDirection)
    val rightInset = safeInsets.getRight(density, layoutDirection)
    val topInset = safeInsets.getTop(density)
    val bottomInset = safeInsets.getBottom(density)
    val hPad = with(density) { 24.dp.roundToPx() }
    val vPad = with(density) { 20.dp.roundToPx() }

    val cardContent: @Composable () -> Unit = {
        AddSchoolDialogCardContent(
            strings = strings,
            isEditing = editingPortal != null,
            name = name,
            url = url,
            customUserAgent = customUserAgent,
            examKey = examKey,
            customAppSignature = customAppSignature,
            nameError = nameError,
            urlError = urlError,
            onNameChange = {
                name = it
                nameError = null
            },
            onUrlChange = {
                url = it
                urlError = null
            },
            onCustomUserAgentChange = { customUserAgent = it },
            onExamKeyChange = { examKey = it },
            onCustomAppSignatureChange = { customAppSignature = it },
            onDismiss = onDismiss,
            onSubmit = submitForm
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val progress = morphProgressProvider().coerceIn(0f, 1f)
                val alpha = overlayAlphaProvider().coerceIn(0f, 1f)
                val baseScrim = if (sourceBounds != null) {
                    lerpFloat(0.10f, 0.36f, progress)
                } else {
                    0.36f
                }
                drawRect(Color.Black.copy(alpha = baseScrim * alpha))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        SubcomposeLayout(modifier = Modifier.fillMaxSize()) { constraints ->
            val leftPad = leftInset + hPad
            val rightPad = rightInset + hPad
            val topPad = topInset + vPad
            val bottomPad = bottomInset + vPad

            val availableWidth = (constraints.maxWidth - leftPad - rightPad).coerceAtLeast(1)
            val availableHeight = (constraints.maxHeight - topPad - bottomPad).coerceAtLeast(1)

            val progress = morphProgressProvider().coerceIn(0f, 1f)
            val alpha = overlayAlphaProvider().coerceIn(0f, 1f)
            val isMorphing = sourceBounds != null && progress < 1f

            if (isMorphing && sourceBounds != null) {
                val measurePlaceables = subcompose("measure", cardContent).map {
                    it.measure(
                        Constraints(
                            minWidth = availableWidth,
                            maxWidth = availableWidth,
                            minHeight = 0,
                            maxHeight = availableHeight
                        )
                    )
                }

                val targetW = measurePlaceables.maxOfOrNull { it.width } ?: availableWidth
                val targetH = measurePlaceables.maxOfOrNull { it.height } ?: availableHeight
                val targetX = leftPad + (availableWidth - targetW) / 2f
                val targetY = topPad + (availableHeight - targetH) / 2f

                val currentX = lerpFloat(sourceBounds.left, targetX, progress)
                val currentY = lerpFloat(sourceBounds.top, targetY, progress)
                val currentW = lerpFloat(sourceBounds.width, targetW.toFloat(), progress)
                    .roundToInt()
                    .coerceAtLeast(1)
                val currentH = lerpFloat(sourceBounds.height, targetH.toFloat(), progress)
                    .roundToInt()
                    .coerceAtLeast(1)

                val borderColor = lerp(colors.borderPrimary, colors.borderSubtle, progress)
                val contentAlpha = ((progress - 0.08f) / 0.55f).coerceIn(0f, 1f) * alpha
                val contentScale = lerpFloat(0.96f, 1f, progress)

                val cardPlaceables = subcompose("card") {
                    Surface(
                        shape = RoundedCornerShape(BimaMotion.RadiusLg),
                        color = colors.surfaceElevated,
                        border = BorderStroke(1.dp, borderColor),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { this.alpha = alpha }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .requiredSize(
                                        width = with(density) { targetW.toDp() },
                                        height = with(density) { targetH.toDp() }
                                    )
                                    .graphicsLayer {
                                        this.alpha = contentAlpha
                                        scaleX = contentScale
                                        scaleY = contentScale
                                    }
                            ) {
                                cardContent()
                            }
                        }
                    }
                }.map {
                    it.measure(Constraints.fixed(currentW, currentH))
                }

                layout(constraints.maxWidth, constraints.maxHeight) {
                    cardPlaceables.forEach {
                        it.placeRelative(currentX.roundToInt(), currentY.roundToInt())
                    }
                }
            } else {
                val scale = if (sourceBounds == null || alpha < 1f) {
                    lerpFloat(0.94f, 1f, alpha)
                } else {
                    1f
                }

                val cardPlaceables = subcompose("card") {
                    Surface(
                        shape = RoundedCornerShape(BimaMotion.RadiusLg),
                        color = colors.surfaceElevated,
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                this.alpha = alpha
                                scaleX = scale
                                scaleY = scale
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                    ) {
                        cardContent()
                    }
                }.map {
                    it.measure(
                        Constraints(
                            minWidth = availableWidth,
                            maxWidth = availableWidth,
                            minHeight = 0,
                            maxHeight = availableHeight
                        )
                    )
                }

                val targetW = cardPlaceables.maxOfOrNull { it.width } ?: availableWidth
                val targetH = cardPlaceables.maxOfOrNull { it.height } ?: availableHeight
                val targetX = leftPad + (availableWidth - targetW) / 2
                val targetY = topPad + (availableHeight - targetH) / 2

                layout(constraints.maxWidth, constraints.maxHeight) {
                    cardPlaceables.forEach { it.placeRelative(targetX, targetY) }
                }
            }
        }
    }
}

@Composable
private fun AddSchoolDialogCardContent(
    strings: AppStrings,
    isEditing: Boolean,
    name: String,
    url: String,
    customUserAgent: String,
    examKey: String,
    customAppSignature: String,
    nameError: String?,
    urlError: String?,
    onNameChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onCustomUserAgentChange: (String) -> Unit,
    onExamKeyChange: (String) -> Unit,
    onCustomAppSignatureChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val colors = BimaTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(22.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isEditing) {
                    strings.dialogEditTitle
                } else {
                    strings.dialogAddTitle
                },
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_akar_cross),
                    contentDescription = strings.buttonCancel,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        BimaFormField(
            value = name,
            onValueChange = onNameChange,
            label = strings.fieldSchoolName,
            placeholder = strings.placeholderSchoolName,
            errorText = nameError,
            imeAction = ImeAction.Next
        )

        Spacer(modifier = Modifier.height(12.dp))

        BimaFormField(
            value = url,
            onValueChange = onUrlChange,
            label = strings.fieldWebsiteUrl,
            placeholder = strings.placeholderWebsiteUrl,
            leadingIconRes = R.drawable.ic_akar_globe,
            errorText = urlError,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next
        )

        Spacer(modifier = Modifier.height(12.dp))

        BimaFormField(
            value = customUserAgent,
            onValueChange = onCustomUserAgentChange,
            label = strings.fieldCustomUserAgent,
            placeholder = strings.placeholderCustomUserAgent,
            leadingIconRes = R.drawable.ic_akar_link,
            imeAction = ImeAction.Next
        )

        Spacer(modifier = Modifier.height(12.dp))

        BimaFormField(
            value = examKey,
            onValueChange = onExamKeyChange,
            label = strings.fieldExamKey,
            placeholder = strings.placeholderExamKey,
            leadingIconRes = R.drawable.ic_akar_link,
            imeAction = ImeAction.Next
        )

        Spacer(modifier = Modifier.height(12.dp))

        BimaFormField(
            value = customAppSignature,
            onValueChange = onCustomAppSignatureChange,
            label = strings.fieldCustomAppSignature,
            placeholder = strings.placeholderCustomAppSignature,
            leadingIconRes = R.drawable.ic_akar_shield,
            imeAction = ImeAction.Done,
            onDone = onSubmit
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, colors.borderPrimary),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colors.textPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(
                    text = strings.buttonCancel,
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Button(
                onClick = onSubmit,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(
                    text = strings.buttonSave,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float {
    return start + (stop - start) * fraction
}

@Composable
private fun BimaFormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    @DrawableRes leadingIconRes: Int? = null,
    errorText: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null
) {
    val colors = BimaTheme.colors
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderColor = when {
        errorText != null -> colors.error
        isFocused -> colors.borderPrimary
        else -> colors.borderSubtle
    }
    val labelColor = when {
        errorText != null -> colors.error
        isFocused -> colors.textPrimary
        else -> colors.textSecondary
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = labelColor
        )
        Spacer(modifier = Modifier.height(5.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(FieldShape)
                .background(colors.surfaceCard.copy(alpha = 0.45f))
                .border(width = 1.dp, color = borderColor, shape = FieldShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null
                ) {
                    focusRequester.requestFocus()
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIconRes != null) {
                Icon(
                    painter = painterResource(id = leadingIconRes),
                    contentDescription = null,
                    tint = if (isFocused) colors.primary else colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
            }

            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.primary),
                interactionSource = interactionSource,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    onDone = {
                        focusManager.clearFocus()
                        onDone?.invoke()
                    }
                ),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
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

        if (errorText != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error
            )
        }
    }
}
