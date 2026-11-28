package com.ren42377.bimalaunch.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme

/**
 * Dialog for adding or editing a school Bimasoft portal.
 * All fields start empty without default values when adding a new portal.
 */
@Composable
fun AddSchoolDialog(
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

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.borderPrimary,
        unfocusedBorderColor = colors.borderSubtle,
        errorBorderColor = colors.error,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedLabelColor = colors.textPrimary,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.primary
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(BimaMotion.RadiusLg),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.borderSubtle),
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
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

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = null
                    },
                    label = { Text(strings.fieldSchoolName) },
                    placeholder = { Text(strings.placeholderSchoolName) },
                    isError = nameError != null,
                    supportingText = nameError?.let { msg ->
                        { Text(msg, color = colors.error) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(BimaMotion.RadiusMd),
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        urlError = null
                    },
                    label = { Text(strings.fieldWebsiteUrl) },
                    placeholder = { Text(strings.placeholderWebsiteUrl) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_akar_globe),
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    isError = urlError != null,
                    supportingText = urlError?.let { msg ->
                        { Text(msg, color = colors.error) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(BimaMotion.RadiusMd),
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = customUserAgent,
                    onValueChange = { customUserAgent = it },
                    label = { Text(strings.fieldCustomUserAgent) },
                    placeholder = { Text(strings.placeholderCustomUserAgent) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_akar_link),
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(BimaMotion.RadiusMd),
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = examKey,
                    onValueChange = { examKey = it },
                    label = { Text(strings.fieldExamKey) },
                    placeholder = { Text(strings.placeholderExamKey) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_akar_link),
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(BimaMotion.RadiusMd),
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = customAppSignature,
                    onValueChange = { customAppSignature = it },
                    label = { Text(strings.fieldCustomAppSignature) },
                    placeholder = { Text(strings.placeholderCustomAppSignature) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_akar_shield),
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(BimaMotion.RadiusMd),
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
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
                        onClick = {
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
                        },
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
}
