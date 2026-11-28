package com.ren42377.bimalaunch.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaTheme

/**
 * Settings tab container prepared for upcoming user-configured settings items.
 */
@Composable
fun SettingsScreen(
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = strings.settingsTitle,
            style = MaterialTheme.typography.displayLarge,
            color = colors.textPrimary
        )
    }
}
