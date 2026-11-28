package com.ren42377.bimalaunch.ui.home

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme

private val FieldShape = RoundedCornerShape(BimaMotion.RadiusMd)

/**
 * In-window modal overlay for adding or editing a school Bimasoft portal.
 * Uses an animated overlay instead of an OS Dialog window and lightweight BasicTextFields
 * so opening and typing remain responsive even in debug builds.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun AddSchoolDialog(
    visible: Boolean,
    strings: AppStrings,
    editingPortal: SchoolPortal?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String,
        customAppSignature: String
    ) -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = tween(durationMillis = 160, easing = BimaMotion.EaseOutSnappy)
        ),
        exit = fadeOut(
            animationSpec = tween(durationMillis = 120, easing = BimaMotion.EaseOutSnappy)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.animateEnterExit(
                    enter = scaleIn(
                        initialScale = 0.94f,
                        animationSpec = tween(durationMillis = 200, easing = BimaMotion.EaseOutSnappy)
                    ),
                    exit = scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(durationMillis = 120, easing = BimaMotion.EaseOutSnappy)
                    )
                )
            ) {
                AddSchoolDialogCard(
                    strings = strings,
                    editingPortal = editingPortal,
                    onDismiss = onDismiss,
                    onSave = onSave
                )
            }
        }
    }
}

@Composable
private fun AddSchoolDialogCard(
    strings: AppStrings,
    editingPortal: SchoolPortal?,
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

    var name by remember(editingPortal) { mutableStateOf(editingPortal?.name ?: "") }
    var url by remember(editingPortal) { mutableStateOf(editingPortal?.url ?: "") }
    var customUserAgent by remember(editingPortal) {
        mutableStateOf(editingPortal?.customUserAgent ?: "")
    }
    var examKey by remember(editingPortal) { mutableStateOf(editingPortal?.examKey ?: "") }
    var customAppSignature by remember(editingPortal) {
        mutableStateOf(editingPortal?.customAppSignature ?: "")
    }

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

    Surface(
        shape = RoundedCornerShape(BimaMotion.RadiusLg),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.borderSubtle),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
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
                    text = if (editingPortal == null) {
                        strings.dialogAddTitle
                    } else {
                        strings.dialogEditTitle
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
                onValueChange = {
                    name = it
                    nameError = null
                },
                label = strings.fieldSchoolName,
                placeholder = strings.placeholderSchoolName,
                errorText = nameError,
                imeAction = ImeAction.Next
            )

            Spacer(modifier = Modifier.height(12.dp))

            BimaFormField(
                value = url,
                onValueChange = {
                    url = it
                    urlError = null
                },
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
                onValueChange = { customUserAgent = it },
                label = strings.fieldCustomUserAgent,
                placeholder = strings.placeholderCustomUserAgent,
                leadingIconRes = R.drawable.ic_akar_link,
                imeAction = ImeAction.Next
            )

            Spacer(modifier = Modifier.height(12.dp))

            BimaFormField(
                value = examKey,
                onValueChange = { examKey = it },
                label = strings.fieldExamKey,
                placeholder = strings.placeholderExamKey,
                leadingIconRes = R.drawable.ic_akar_link,
                imeAction = ImeAction.Next
            )

            Spacer(modifier = Modifier.height(12.dp))

            BimaFormField(
                value = customAppSignature,
                onValueChange = { customAppSignature = it },
                label = strings.fieldCustomAppSignature,
                placeholder = strings.placeholderCustomAppSignature,
                leadingIconRes = R.drawable.ic_akar_shield,
                imeAction = ImeAction.Done,
                onDone = submitForm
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
                    onClick = submitForm,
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
