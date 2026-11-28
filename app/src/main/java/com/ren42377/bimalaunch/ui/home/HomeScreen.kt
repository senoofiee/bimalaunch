package com.ren42377.bimalaunch.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.data.model.SchoolPortal
import com.ren42377.bimalaunch.security.UrlSanitizer
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme

/**
 * Main launcher tab matching the reference screen with Anthropic colors,
 * empty-by-default school dropdown with "Tambahkan +" dialog, and clickable developer links.
 */
@Composable
fun HomeScreen(
    uiState: MainUiState,
    strings: AppStrings,
    onEnterExam: (SchoolPortal) -> Unit,
    onSelectPortal: (String) -> Unit,
    onSavePortal: (
        editingPortalId: String?,
        name: String,
        url: String,
        customUserAgent: String,
        examKey: String
    ) -> Unit,
    onDeletePortal: (String) -> Unit,
    onOpenGithub: () -> Unit,
    onOpenWhatsapp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    var dropdownExpanded by remember { mutableStateOf(false) }
    var showPortalDialog by remember { mutableStateOf(false) }
    var editingPortal by remember { mutableStateOf<SchoolPortal?>(null) }

    val selectedPortal = uiState.selectedPortal

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(36.dp))

        Text(
            text = strings.homeGreeting,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = strings.homeHeadline,
            style = MaterialTheme.typography.displayLarge,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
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

            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { dropdownExpanded = true },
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

                SchoolDropdownMenu(
                    expanded = dropdownExpanded,
                    portals = uiState.portals,
                    selectedPortalId = uiState.selectedPortalId,
                    strings = strings,
                    onDismiss = { dropdownExpanded = false },
                    onSelectPortal = { portalId ->
                        dropdownExpanded = false
                        onSelectPortal(portalId)
                    },
                    onEditPortal = { portal ->
                        dropdownExpanded = false
                        editingPortal = portal
                        showPortalDialog = true
                    },
                    onDeletePortal = { portalId ->
                        onDeletePortal(portalId)
                    },
                    onAddClick = {
                        dropdownExpanded = false
                        editingPortal = null
                        showPortalDialog = true
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(48.dp))

        Text(
            text = strings.developerLabel,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(BimaMotion.RadiusLg),
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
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

    if (showPortalDialog) {
        AddSchoolDialog(
            strings = strings,
            editingPortal = editingPortal,
            onDismiss = {
                showPortalDialog = false
                editingPortal = null
            },
            onSave = { name, url, customUserAgent, examKey ->
                onSavePortal(editingPortal?.id, name, url, customUserAgent, examKey)
                showPortalDialog = false
                editingPortal = null
            }
        )
    }
}

@Composable
private fun SchoolDropdownMenu(
    expanded: Boolean,
    portals: List<SchoolPortal>,
    selectedPortalId: String?,
    strings: AppStrings,
    onDismiss: () -> Unit,
    onSelectPortal: (String) -> Unit,
    onEditPortal: (SchoolPortal) -> Unit,
    onDeletePortal: (String) -> Unit,
    onAddClick: () -> Unit
) {
    val colors = BimaTheme.colors

    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surfaceElevated)
    ) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier
                .widthIn(min = 240.dp, max = 300.dp)
                .background(colors.surfaceElevated)
        ) {
            if (portals.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = strings.dropdownEmptyMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    },
                    enabled = false,
                    onClick = {}
                )
            } else {
                portals.forEach { portal ->
                    val isSelected = portal.id == selectedPortalId
                    DropdownMenuItem(
                        text = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = portal.name,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = if (isSelected) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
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
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_akar_circle_check),
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onEditPortal(portal) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_akar_edit),
                                        contentDescription = strings.dialogEditTitle,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeletePortal(portal.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_akar_trash),
                                        contentDescription = null,
                                        tint = colors.error,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        },
                        onClick = { onSelectPortal(portal.id) }
                    )
                }
            }

            HorizontalDivider(
                color = colors.borderSubtle,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            DropdownMenuItem(
                text = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.dropdownAddButton,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary
                        )
                        Icon(
                            painter = painterResource(id = R.drawable.ic_akar_plus),
                            contentDescription = strings.dropdownAddButton,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                onClick = onAddClick
            )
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
