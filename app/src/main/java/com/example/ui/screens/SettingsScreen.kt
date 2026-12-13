package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.UserPreferences
import com.example.model.AccentPalette
import com.example.model.RowDensity
import com.example.model.ThemeMode
import com.example.model.ViewMode
import com.example.ui.theme.MonoSmallStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    hasAllFilesAccess: Boolean,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectAccentPalette: (AccentPalette) -> Unit,
    onSelectRowDensity: (RowDensity) -> Unit,
    onSelectViewMode: (ViewMode) -> Unit,
    onToggleFoldersFirst: (Boolean) -> Unit,
    onToggleShowHidden: (Boolean) -> Unit,
    onToggleUseTrashBin: (Boolean) -> Unit,
    onToggleConfirmDelete: (Boolean) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            title = { Text("Settings", style = MaterialTheme.typography.headlineSmall) }
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Appearance & Density
            item {
                SettingsGroupCard(title = "Appearance & Density") {
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.themeMode == mode,
                                onClick = { onSelectTheme(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Accent palette", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccentPalette.entries.forEach { palette ->
                            FilterChip(
                                selected = preferences.accentPalette == palette,
                                onClick = { onSelectAccentPalette(palette) },
                                label = { Text(palette.label) },
                                modifier = Modifier.testTag("palette_${palette.name.lowercase()}")
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Row density", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RowDensity.entries.forEach { density ->
                            FilterChip(
                                selected = preferences.rowDensity == density,
                                onClick = { onSelectRowDensity(density) },
                                label = { Text(density.label) },
                                modifier = Modifier.testTag("density_${density.name.lowercase()}")
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Default browser layout", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.viewMode == mode,
                                onClick = { onSelectViewMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("layout_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Behavior
            item {
                SettingsGroupCard(title = "File Manager Behavior") {
                    SettingsSwitchRow(
                        title = "Use Recycle Bin",
                        subtitle = "Move deleted items to Ferrox Recycle Bin for 1-tap restore",
                        checked = preferences.useTrashBin,
                        onCheckedChange = onToggleUseTrashBin
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingsSwitchRow(
                        title = "Keep folders first",
                        subtitle = "Always pin directories above files when sorting",
                        checked = preferences.foldersFirst,
                        onCheckedChange = onToggleFoldersFirst
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingsSwitchRow(
                        title = "Show hidden files",
                        subtitle = "Display dotfiles such as .gitignore or .nomedia",
                        checked = preferences.showHiddenFiles,
                        onCheckedChange = onToggleShowHidden
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingsSwitchRow(
                        title = "Confirm before deleting",
                        subtitle = "Show a confirmation prompt before removing files",
                        checked = preferences.confirmBeforeDelete,
                        onCheckedChange = onToggleConfirmDelete
                    )
                }
            }

            // Storage access
            item {
                SettingsGroupCard(title = "Storage Access") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (hasAllFilesAccess) Icons.Filled.Security else Icons.Filled.Storage,
                            contentDescription = null,
                            tint = if (hasAllFilesAccess) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasAllFilesAccess) "All Files Access Granted" else "Workspace & SAF Mode",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (hasAllFilesAccess) "Direct browsing of /storage/emulated/0 is enabled."
                                else "Grant Android All Files Access to browse Downloads, Documents, and DCIM.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!hasAllFilesAccess) {
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onRequestAllFilesAccess,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("settings_all_files_button")
                        ) {
                            Text("Open System Storage Permission")
                        }
                    }
                }
            }

            // Privacy & About
            item {
                SettingsGroupCard(title = "Privacy & About") {
                    Text(
                        text = "Private & Local-First",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Ferrox collects zero analytics or telemetry, shows zero ads, and never connects to cloud servers. Network access is used exclusively when you manually start Local Wi-Fi Transfer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Ferrox v${BuildConfig.VERSION_NAME}",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Fast file manager & archive utility supporting ZIP, 7Z, RAR, TAR, GZ, BZ2, XZ, and ZSTD.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
