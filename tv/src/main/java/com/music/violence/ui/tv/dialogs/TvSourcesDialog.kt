package com.music.violence.ui.tv.dialogs

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.music.violence.data.sources.AddonSource
import com.music.violence.data.sources.SourceConfig
import com.music.violence.data.sources.SourceHealth
import com.music.violence.data.sources.SourceKind
import com.music.violence.data.sources.SourceRegistry
import com.music.violence.data.sources.addon.AddonManifest
import com.music.violence.ui.tv.auth.TvAuthServer
import com.music.violence.ui.tv.auth.TvQrCodeView
import com.music.violence.ui.tv.components.TvDialog
import com.music.violence.ui.tv.components.TvDialogButton
import com.music.violence.ui.tv.components.TvListRow
import com.music.violence.ui.tv.components.TvTextField
import com.music.violence.ui.tv.components.tvInitialFocus
import com.music.violence.ui.tv.theme.TvGlass
import com.music.violence.ui.tv.theme.TvType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TvAddonAddMode { NONE, QR_FROM_PHONE, TYPE_URL }

@Composable
fun TvSourcesDialog(onDismiss: () -> Unit) {
    val configs by SourceRegistry.configs.collectAsState()
    val scope = rememberCoroutineScope()
    val health = remember { mutableStateMapOf<String, SourceHealth>() }

    var addMode by remember { mutableStateOf(TvAddonAddMode.NONE) }
    var inspecting by remember { mutableStateOf<SourceConfig?>(null) }
    var editingSettingsFor by remember { mutableStateOf<Pair<SourceConfig, AddonManifest>?>(null) }

    LaunchedEffect(configs) {
        configs.filter { it.kind.needsServer && it.isComplete && !it.awaitsLosslessOutput }.forEach { cfg ->
            val src = SourceRegistry.instance(cfg.id) ?: return@forEach
            health[cfg.id] = withContext(Dispatchers.IO) {
                runCatching { src.health() }.getOrElse { SourceHealth.Unreachable(it.message ?: "Failed") }
            }
        }
    }

    when {
        editingSettingsFor != null -> {
            val (cfg, manifest) = editingSettingsFor!!
            TvAddonSettingsSubDialog(
                config = cfg,
                manifest = manifest,
                onDismiss = { editingSettingsFor = null },
            )
        }

        inspecting != null -> {
            val cfg = SourceRegistry.config(inspecting!!.id) ?: inspecting!!
            var manifest by remember(cfg.id) { mutableStateOf<AddonManifest?>(null) }
            LaunchedEffect(cfg.id) {
                if (cfg.kind == SourceKind.ADDON) {
                    val src = SourceRegistry.instance(cfg.id) as? AddonSource
                    manifest = withContext(Dispatchers.IO) { runCatching { src?.manifestOrNull() }.getOrNull() }
                }
            }
            TvDialog(
                title = cfg.displayName,
                message = cfg.baseUrl.ifBlank { cfg.kind.detail },
                width = 480.dp,
                onDismissRequest = { inspecting = null },
            ) {
                if (cfg.kind != SourceKind.YOUTUBE) {
                    TvDialogButton(
                        text = if (cfg.enabled) "Disable Source" else "Enable Source",
                        initialFocus = true,
                        onClick = { SourceRegistry.setEnabled(cfg.id, !cfg.enabled) },
                    )
                }
                val loadedManifest = manifest
                if (loadedManifest != null && loadedManifest.settings.isNotEmpty()) {
                    TvDialogButton(
                        text = "Addon Settings",
                        onClick = {
                            inspecting = null
                            editingSettingsFor = cfg to loadedManifest
                        },
                    )
                }
                if (cfg.kind.isUserAdded) {
                    TvDialogButton(
                        text = "Remove Addon",
                        onClick = {
                            SourceRegistry.remove(cfg.id)
                            inspecting = null
                        },
                    )
                }
                TvDialogButton(text = "Back", onClick = { inspecting = null })
            }
        }

        addMode == TvAddonAddMode.QR_FROM_PHONE -> {
            TvAddAddonFromPhoneDialog(
                onAdded = { addMode = TvAddonAddMode.NONE },
                onDismiss = { addMode = TvAddonAddMode.NONE },
            )
        }

        addMode == TvAddonAddMode.TYPE_URL -> {
            TvAddAddonByUrlDialog(
                onAdded = { addMode = TvAddonAddMode.NONE },
                onDismiss = { addMode = TvAddonAddMode.NONE },
            )
        }

        else -> {
            val addons = configs.filter { it.kind.isUserAdded }
            val fixed = configs.filterNot { it.kind.isUserAdded }.sortedBy { it.kind.rank }
            val ordered = addons + fixed

            TvDialog(
                title = "Sources & Addons",
                message = "Sources are tried top-to-bottom. Press Left/Right on your addons to reorder them.",
                width = 560.dp,
                onDismissRequest = onDismiss,
            ) {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 310.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(ordered, key = { _, item -> item.id }) { index, cfg ->
                        val h = health[cfg.id]
                        val sub = when {
                            !cfg.enabled -> "Off"
                            h is SourceHealth.Ok -> h.detail ?: "Connected"
                            h is SourceHealth.Rejected -> h.reason
                            h is SourceHealth.Unreachable -> "Unreachable: ${h.reason}"
                            cfg.kind.needsServer -> "Checking…"
                            else -> cfg.kind.labels.take(3).joinToString(" · ")
                        }
                        TvListRow(
                            title = cfg.displayName,
                            subtitle = sub,
                            value = "${index + 1}",
                            leadingIcon = if (cfg.enabled) Icons.Rounded.Check else Icons.Rounded.Close,
                            modifier = Modifier
                                .tvInitialFocus(enabled = index == 0)
                                .onKeyEvent { event ->
                                    if (!cfg.kind.isUserAdded || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                                    val addonIdx = addons.indexOfFirst { it.id == cfg.id }
                                    val target = when (event.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> addonIdx - 1
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> addonIdx + 1
                                        else -> return@onKeyEvent false
                                    }
                                    if (addonIdx >= 0 && target in addons.indices) {
                                        val mutable = addons.map { it.id }.toMutableList()
                                        mutable.add(target, mutable.removeAt(addonIdx))
                                        SourceRegistry.reorderAddons(mutable)
                                    }
                                    true
                                },
                            onClick = {
                                if (cfg.kind.isUserAdded) {
                                    inspecting = cfg
                                } else if (cfg.kind != SourceKind.YOUTUBE) {
                                    SourceRegistry.setEnabled(cfg.id, !cfg.enabled)
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TvDialogButton(
                        text = "Add via Phone QR",
                        modifier = Modifier.weight(1f),
                        onClick = { addMode = TvAddonAddMode.QR_FROM_PHONE },
                    )
                    TvDialogButton(
                        text = "Enter URL",
                        modifier = Modifier.weight(1f),
                        onClick = { addMode = TvAddonAddMode.TYPE_URL },
                    )
                }
                Spacer(Modifier.height(6.dp))
                TvDialogButton(text = "Done", onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun TvAddAddonFromPhoneDialog(
    onAdded: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var serverUrl by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Scan with your phone on the same Wi-Fi to paste an addon link.") }

    DisposableEffect(Unit) {
        TvAuthServer.onAddonSubmitted = { url, jsName, jsCode ->
            when {
                !url.isNullOrBlank() -> {
                    val identified = withContext(Dispatchers.IO) { SourceRegistry.identify(url) }
                    identified.map { candidate ->
                        val dup = SourceRegistry.duplicateOf(candidate.baseUrl)
                        if (dup != null) {
                            status = "Already added: ${dup.displayName}"
                            "Already added as ${dup.displayName}"
                        } else {
                            SourceRegistry.add(candidate)
                            status = "Added ${candidate.displayName}!"
                            scope.launch { onAdded() }
                            "Added ${candidate.displayName} to Violence TV!"
                        }
                    }
                }
                !jsCode.isNullOrBlank() -> {
                    SourceRegistry.importLocalJs(jsName ?: "TV Module", jsCode).map { cfg ->
                        status = "Imported ${cfg.displayName}!"
                        scope.launch { onAdded() }
                        "Imported ${cfg.displayName} to Violence TV!"
                    }
                }
                else -> Result.failure(IllegalArgumentException("Enter an addon URL or pick a .js file."))
            }
        }
        val job = scope.launch {
            val started = TvAuthServer.start()
            if (started != null) {
                val (port, ip) = started
                serverUrl = "http://$ip:$port/addon"
            } else {
                status = "Could not start local Wi-Fi receiver."
            }
        }
        onDispose {
            job.cancel()
            TvAuthServer.onAddonSubmitted = null
            TvAuthServer.stop()
        }
    }

    TvDialog(
        title = "Add Addon from Phone",
        message = status,
        width = 480.dp,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val url = serverUrl
            if (url != null) {
                TvQrCodeView(content = url, size = 168.dp)
                Spacer(Modifier.height(10.dp))
                Text(text = url, style = TvType.Caption, color = TvGlass.TextSecondary)
            }
            Spacer(Modifier.height(14.dp))
            TvDialogButton(text = "Cancel", initialFocus = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun TvAddAddonByUrlDialog(
    onAdded: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var urlText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    TvDialog(
        title = "Add Addon URL",
        message = status ?: "Paste your addon URL (root or /manifest.json).",
        width = 500.dp,
        onDismissRequest = { if (!busy) onDismiss() },
    ) {
        TvTextField(
            value = urlText,
            onValueChange = { urlText = it; status = null },
            placeholder = "https://your-addon.example.com",
            modifier = Modifier.fillMaxWidth().tvInitialFocus(),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TvDialogButton(
                text = if (busy) "Checking…" else "Test & Add",
                enabled = urlText.isNotBlank() && !busy,
                modifier = Modifier.weight(1f),
                onClick = {
                    busy = true
                    status = null
                    scope.launch {
                        val identified = withContext(Dispatchers.IO) { SourceRegistry.identify(urlText.trim()) }
                        busy = false
                        identified.fold(
                            onSuccess = { candidate ->
                                val dup = SourceRegistry.duplicateOf(candidate.baseUrl)
                                if (dup != null) {
                                    status = "Already added as ${dup.displayName}"
                                } else {
                                    SourceRegistry.add(candidate)
                                    onAdded()
                                }
                            },
                            onFailure = { err -> status = err.message ?: "Could not reach addon" },
                        )
                    }
                },
            )
            TvDialogButton(
                text = "Cancel",
                enabled = !busy,
                modifier = Modifier.weight(1f),
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun TvAddonSettingsSubDialog(
    config: SourceConfig,
    manifest: AddonManifest,
    onDismiss: () -> Unit,
) {
    val values = remember(config.id) {
        mutableStateMapOf<String, String>().apply {
            manifest.settings.forEach { s ->
                val v = config.userSettings[s.key] ?: s.defaultValue.orEmpty()
                if (s.key.isNotBlank()) put(s.key, v)
            }
        }
    }

    TvDialog(
        title = "${config.displayName} · Settings",
        message = "Select an option to cycle its value.",
        width = 500.dp,
        onDismissRequest = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier.heightIn(max = 280.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            itemsIndexed(manifest.settings.filter { it.key.isNotBlank() }) { index, setting ->
                val current = values[setting.key] ?: setting.defaultValue.orEmpty()
                val opts = setting.options.mapNotNull { it.stringValue }
                val isToggle = setting.type.equals("toggle", ignoreCase = true) ||
                    (opts.isEmpty() && (current.equals("true", true) || current.equals("false", true)))
                TvListRow(
                    title = setting.displayLabel,
                    subtitle = setting.help.takeIf { it.isNotBlank() },
                    value = current,
                    modifier = Modifier.tvInitialFocus(enabled = index == 0),
                    onClick = {
                        when {
                            isToggle -> {
                                values[setting.key] = if (current.equals("true", true) || current == "1") "false" else "true"
                            }
                            opts.isNotEmpty() -> {
                                val nextIdx = (opts.indexOfFirst { it.equals(current, true) } + 1) % opts.size
                                values[setting.key] = opts[nextIdx]
                            }
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvDialogButton(
                text = "Save",
                modifier = Modifier.weight(1f),
                onClick = {
                    SourceRegistry.updateSettings(config.id, values.filterValues { it.isNotBlank() }.toMap())
                    onDismiss()
                },
            )
            TvDialogButton(text = "Cancel", modifier = Modifier.weight(1f), onClick = onDismiss)
        }
    }
}
