package com.draftniga.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.draftniga.app.AppViewModel
import com.draftniga.app.BuildConfig
import com.draftniga.app.data.BundleUpdater
import com.draftniga.app.data.TierListSource
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Field
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.ListRow
import com.draftniga.app.ui.components.LocalBundle
import com.draftniga.app.ui.components.TextChoice
import com.draftniga.app.ui.components.Toggle
import com.draftniga.app.ui.components.ageLabel
import com.draftniga.app.ui.components.statsAgeDays
import com.draftniga.app.ui.components.dateLabel
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import com.draftniga.app.update.UpdateCheckResult
import com.draftniga.app.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    overlayGranted: Boolean,
    onRequestOverlay: () -> Unit,
    onTestBubble: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val bundle = LocalBundle.current ?: return
    val theme by vm.theme.collectAsStateWithLifecycle()
    val reduced by vm.reducedMotion.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val prefs = vm.prefs
    var tierUrl by rememberSaveable { mutableStateOf(prefs.tierListUrl) }
    var autoEnabled by rememberSaveable { mutableStateOf(prefs.autoUpdateEnabled) }
    var autoDays by rememberSaveable { mutableIntStateOf(prefs.autoUpdateDays) }
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun checkForUpdates() {
        if (updateChecking) return
        updateChecking = true
        updateResult = null
        scope.launch {
            updateResult = withContext(Dispatchers.IO) {
                UpdateChecker.check(BuildConfig.VERSION_NAME)
            }
            updateChecking = false
        }
    }

    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    val canRollback = remember(sync.running, sync.lastSyncAt) {
        BundleUpdater.hasRollback(vm.getApplication())
    }
    val statsAge = statsAgeDays(bundle.stats)
    val tierPatch = bundle.tierlist.meta.patch.ifBlank { "-" }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = Sizes.maxContentWidth),
            contentPadding = PaddingValues(vertical = Space.s8),
        ) {
            item {
                SettingsGroup("appearance") {
                    SettingsRow(
                        label = "Theme",
                        trailing = {
                            TextChoice(
                                items = listOf("dark", "light", "system"),
                                selected = theme,
                                onSelect = vm::setTheme,
                            )
                        },
                    )
                    SettingsRow(
                        label = "Reduced motion",
                        trailing = {
                            Toggle(checked = reduced, onChange = vm::setReducedMotion)
                        },
                    )
                }
            }

            item {
                SettingsGroup("data") {
                    SettingsRow(
                        label = "Update data",
                        value = if (sync.running) "Updating" else "patch $tierPatch · ${ageLabel(statsAge)}",
                        valueColor = if (sync.running) Ink.c.accentInk else Ink.c.ink3,
                        onClick = { if (!sync.running) vm.syncNow() },
                    )
                    SettingsRow(
                        label = "Re-download images",
                        value = if (sync.running) "Working" else "All hero art",
                        enabled = !sync.running,
                        onClick = { vm.redownloadImages() },
                    )
                    if (sync.logs.isNotEmpty()) {
                        ListRow(showHairline = true) {
                            Column(
                                modifier = Modifier.weight(1f).padding(vertical = Space.s8),
                                verticalArrangement = Arrangement.spacedBy(Space.s4),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Label(
                                        text = if (sync.running) "update log · live" else "update log",
                                        color = if (sync.running) Ink.c.accentInk else Ink.c.ink3,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    if (sync.running && sync.progress > 0f) {
                                        Label(
                                            text = "${(sync.progress * 100f).toInt().coerceIn(0, 100)}%",
                                            color = Ink.c.accentInk,
                                        )
                                    }
                                }
                                val lines = sync.logs.takeLast(10)
                                lines.forEachIndexed { index, line ->
                                    Text(
                                        text = line,
                                        style = T.numM,
                                        color = when {
                                            sync.running && index == lines.lastIndex -> Ink.c.accentInk
                                            sync.running -> Ink.c.ink2
                                            else -> Ink.c.ink3
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    val message = sync.message
                    if (message != null) {
                        ListRow(showHairline = true) {
                            Text(
                                text = message,
                                style = T.small,
                                color = if (sync.ok) Ink.c.accentInk else Ink.c.ember,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    SettingsRow(
                        label = "Auto-update",
                        trailing = {
                            Toggle(
                                checked = autoEnabled,
                                onChange = {
                                    autoEnabled = it
                                    vm.setAutoUpdate(it, autoDays)
                                },
                            )
                        },
                    )
                    ListRow(showHairline = true) {
                        Label("every")
                        TextChoice(
                            items = listOf(1, 2, 3, 7, 14, 30).map { "${it}d" },
                            selected = "${autoDays}d",
                            onSelect = { label ->
                                val days = label.dropLast(1).toIntOrNull()
                                if (days != null) {
                                    autoDays = days
                                    vm.setAutoUpdate(autoEnabled, days)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    SettingsRow(
                        label = "Roll back",
                        enabled = canRollback && !sync.running,
                        onClick = { vm.rollback() },
                    )
                    SettingsRow(
                        label = "Advanced",
                        onClick = { advancedOpen = !advancedOpen },
                        trailing = { Chevron(advancedOpen) },
                    )
                    if (advancedOpen) {
                        AdvancedContent(
                            tierUrl = tierUrl,
                            onTierUrl = { tierUrl = it },
                            running = sync.running,
                            onSave = {
                                vm.setTierListUrl(tierUrl)
                                vm.syncNow()
                            },
                            onReset = {
                                tierUrl = TierListSource.RAW_URL
                                vm.setTierListUrl(tierUrl)
                                vm.syncNow()
                            },
                        )
                    }
                    SettingsRow(
                        label = "Details",
                        onClick = { detailsOpen = !detailsOpen },
                        trailing = { Chevron(detailsOpen) },
                    )
                    if (detailsOpen) {
                        DetailsContent(
                            bundle = bundle,
                            statsAge = statsAge,
                            tierPatch = tierPatch,
                            lastSyncAt = prefs.lastSyncAt,
                            officialCheckedAt = prefs.officialCheckedAt,
                            lastSyncError = prefs.lastSyncError,
                            failedImages = prefs.failedImages,
                        )
                    }
                }
            }

            item {
                SettingsGroup("overlay") {
                    SettingsRow(
                        label = "Permission",
                        value = if (overlayGranted) "granted" else "Open settings",
                        valueColor = if (overlayGranted) Ink.c.accentInk else Ink.c.ember,
                        onClick = if (overlayGranted) null else onOpenSettings,
                    )
                    SettingsRow(label = "Open panel", onClick = onRequestOverlay)
                    SettingsRow(label = "Show bubble", onClick = onTestBubble)
                }
            }

            item {
                SettingsGroup("updates") {
                    val result = updateResult
                    SettingsRow(
                        label = "Check for updates",
                        value = when {
                            updateChecking -> "Checking"
                            result is UpdateCheckResult.Available -> "v${result.version} available"
                            result is UpdateCheckResult.UpToDate -> "Up to date"
                            result is UpdateCheckResult.Failed -> "Check failed"
                            else -> "GitHub release"
                        },
                        valueColor = when {
                            updateChecking -> Ink.c.accentInk
                            result is UpdateCheckResult.Available -> Ink.c.accentInk
                            result is UpdateCheckResult.Failed -> Ink.c.ember
                            else -> Ink.c.ink3
                        },
                        enabled = !updateChecking,
                        onClick = { checkForUpdates() },
                    )
                    if (result is UpdateCheckResult.Available) {
                        SettingsRow(
                            label = "Download v${result.version}",
                            value = "Open",
                            valueColor = Ink.c.accentInk,
                            onClick = { openUrl(result.downloadUrl) },
                        )
                    }
                    if (result is UpdateCheckResult.Failed) {
                        ListRow(showHairline = true) {
                            Text(
                                text = result.message,
                                style = T.small,
                                color = Ink.c.ember,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            item {
                SettingsGroup("about") {
                    ListRow(showHairline = true) {
                        Text(
                            text = "DraftNIGA ${BuildConfig.VERSION_NAME}",
                            style = T.body,
                            color = Ink.c.ink,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    SettingsRow(
                        label = "Licences",
                        value = "Archivo, JetBrains Mono · SIL OFL 1.1",
                        showHairline = false,
                    )
                }
            }

            item { Spacer(Modifier.height(Space.s24)) }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = T.label,
            color = Ink.c.ink3,
            modifier = Modifier.padding(
                start = Space.screenH,
                end = Space.screenH,
                top = Space.s16,
                bottom = Space.s8,
            ),
        )
        content()
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String? = null,
    valueColor: Color = Ink.c.ink3,
    enabled: Boolean = true,
    showHairline: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListRow(onClick = if (enabled) onClick else null, showHairline = showHairline) {
        Text(
            text = label,
            style = T.body,
            color = if (enabled) Ink.c.ink else Ink.c.ink3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(
                text = value,
                style = T.label,
                color = if (enabled) valueColor else Ink.c.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun Chevron(open: Boolean) {
    Icon(
        imageVector = Icn.ChevronDown,
        contentDescription = if (open) "Collapse" else "Expand",
        tint = Ink.c.ink3,
        modifier = Modifier.size(Sizes.rankCol).rotate(if (open) 180f else 0f),
    )
}

@Composable
private fun AdvancedContent(
    tierUrl: String,
    onTierUrl: (String) -> Unit,
    running: Boolean,
    onSave: () -> Unit,
    onReset: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.screenH)) {
        Spacer(Modifier.height(Space.s12))
        Field(
            value = tierUrl,
            onValueChange = onTierUrl,
            hint = "tier list url",
            leadingIcon = null,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.s12))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                kind = ButtonKind.Primary,
                text = if (running) "Working" else "Save",
                onClick = onSave,
                enabled = !running,
                compact = true,
            )
            Spacer(Modifier.width(Space.s8))
            Button(
                kind = ButtonKind.Text,
                text = "Reset to GitHub",
                onClick = onReset,
                enabled = !running,
                compact = true,
            )
        }
        Spacer(Modifier.height(Space.s12))
        Hairline()
    }
}

@Composable
private fun DetailsContent(
    bundle: com.draftniga.app.data.BundleData,
    statsAge: Int?,
    tierPatch: String,
    lastSyncAt: Long,
    officialCheckedAt: Long,
    lastSyncError: String,
    failedImages: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.screenH, vertical = Space.s8),
    ) {
        DetailLine("bundle", bundle.bundleHash)
        DetailLine("source", "downloaded")
        DetailLine("generated", dateLabel(bundle.stats.generatedAt))
        DetailLine("stats age", ageLabel(statsAge))
        DetailLine("tier patch", tierPatch)
        DetailLine("tier date", dateLabel(bundle.tierlist.meta.date))
        DetailLine("reviewed", dateLabel(bundle.tierlist.meta.reviewedAt))
        DetailLine("editorial", if (bundle.editorialOverride) "remote override" else "in pack")
        DetailLine("heroes", "${bundle.version.counts.heroes}")
        DetailLine("images", "${bundle.version.counts.images}")
        DetailLine("counter edges", "${bundle.version.counts.counterEdges}")
        DetailLine("synergy edges", "${bundle.version.counts.synergyEdges}")
        DetailLine("periods", "${bundle.stats.periods.size}")
        DetailLine("brackets", "${bundle.stats.brackets.size}")
        DetailLine("records", "${bundle.stats.records}")
        DetailLine("schema", bundle.tierlist.meta.schema.ifBlank { "-" })
        DetailLine("placements", "${bundle.tierlist.placements.size}")
        DetailLine("last sync", timeLabel(lastSyncAt))
        DetailLine("last check", timeLabel(officialCheckedAt))
        if (lastSyncError.isNotBlank()) {
            DetailLine("last error", lastSyncError, Ink.c.ember)
        }
        if (failedImages.isNotBlank()) {
            DetailLine("images to retry", failedImages, Ink.c.ember)
        }
        Spacer(Modifier.height(Space.s4))
    }
}

@Composable
private fun DetailLine(label: String, value: String, color: Color = Ink.c.ink2) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.s4), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.width(Sizes.detailLabel))
        Text(
            text = value,
            style = T.numM,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val syncTimeFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US).withZone(ZoneId.systemDefault())

private fun timeLabel(ms: Long): String =
    if (ms > 0) syncTimeFormat.format(Instant.ofEpochMilli(ms)) else "-"
