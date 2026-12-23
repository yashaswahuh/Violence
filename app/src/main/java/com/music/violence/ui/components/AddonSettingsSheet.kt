package com.music.violence.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.music.violence.ui.eglass.OutlinedTextField
import androidx.compose.material3.Text
import com.music.violence.ui.eglass.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.violence.data.sources.addon.AddonManifest

/**
 * Renders per-addon settings declared in [AddonManifest.settings] (selects, toggles, text)
 * while letting users keep zero-config defaults untouched unless they want customization.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddonSettingsSheet(
    title: String,
    manifest: AddonManifest,
    initialValues: Map<String, String>,
    onSave: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val values = remember(manifest.id, initialValues) {
        mutableStateMapOf<String, String>().apply {
            manifest.settings.forEach { s ->
                val initial = initialValues[s.key] ?: s.defaultValue.orEmpty()
                if (s.key.isNotBlank()) put(s.key, initial)
            }
        }
    }

    GlassBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$title · Settings",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                TextButton(
                    onClick = {
                        values.clear()
                        manifest.settings.forEach { s ->
                            if (s.key.isNotBlank()) values[s.key] = s.defaultValue.orEmpty()
                        }
                    },
                ) {
                    Text("Reset")
                }
            }

            Spacer(Modifier.height(8.dp))

            manifest.settings.forEach { setting ->
                if (setting.key.isBlank()) return@forEach
                val current = values[setting.key] ?: setting.defaultValue.orEmpty()
                val isToggle = setting.type.equals("toggle", ignoreCase = true) ||
                    (setting.options.isEmpty() && (current.equals("true", true) || current.equals("false", true)))

                if (isToggle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = setting.displayLabel,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            if (setting.help.isNotBlank()) {
                                Text(
                                    text = setting.help,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IosSwitch(
                            checked = current.equals("true", true) || current == "1",
                            onCheckedChange = { values[setting.key] = if (it) "true" else "false" },
                        )
                    }
                } else if (setting.options.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(
                            text = setting.displayLabel,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        if (setting.help.isNotBlank()) {
                            Text(
                                text = setting.help,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        setting.options.forEach { opt ->
                            val optVal = opt.stringValue ?: return@forEach
                            val selected = current.equals(optVal, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { values[setting.key] = optVal }
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = opt.displayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        OutlinedTextField(
                            value = current,
                            onValueChange = { values[setting.key] = it },
                            label = { Text(setting.displayLabel) },
                            supportingText = setting.help.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(
                    onClick = {
                        onSave(values.filterValues { it.isNotBlank() }.toMap())
                        onDismiss()
                    },
                ) {
                    Text("Save")
                }
            }
        }
    }
}
