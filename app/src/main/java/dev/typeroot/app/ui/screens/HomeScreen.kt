package dev.typeroot.app.ui.screens

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.typeroot.app.font.FontSlot
import dev.typeroot.app.font.ImportedFont
import dev.typeroot.app.root.ModuleStatus
import dev.typeroot.app.root.TargetCategory
import dev.typeroot.app.ui.MainUiState
import dev.typeroot.app.ui.MainViewModel
import dev.typeroot.app.ui.components.FontPreviewCard
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showApplyConfirm by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showRebootConfirm by remember { mutableStateOf(false) }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importFontUri(uri, state.pendingSlotImport)
        } else {
            viewModel.setPendingSlotImport(null)
        }
    }

    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportModuleZip(uri)
        }
    }

    LaunchedEffect(state.snackMessage) {
        val msg = state.snackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissMessages()
    }

    val launchFontPicker: (FontSlot?) -> Unit = { slot ->
        viewModel.setPendingSlotImport(slot)
        fontPickerLauncher.launch(arrayOf("*/*"))
    }

    val launchZipExport: () -> Unit = {
        val safeName = (state.selectedFont?.displayName ?: "CustomFont")
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .take(32)
        zipExportLauncher.launch("TypeRoot_${safeName}_Module.zip")
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("TypeRoot", fontWeight = FontWeight.Bold)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (state.environment.hasRoot) state.environment.manager.label else "No Root",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.environment.hasRoot) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshRootEnvironment() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh root status")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.FontDownload, contentDescription = null) },
                    label = { Text("Fonts") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    label = { Text("Apply") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
                    label = { Text("Backup") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> FontsTab(
                    state = state,
                    onImportClick = { launchFontPicker(null) },
                    onSelectFont = { viewModel.selectFont(it) },
                    onDeleteFont = { viewModel.deleteFont(it) },
                    onSampleTextChange = { viewModel.updatePreviewText(it) },
                    onSampleSizeChange = { viewModel.updatePreviewSize(it) },
                    onGoToApply = { selectedTab = 1 }
                )
                1 -> ApplyTab(
                    state = state,
                    onQuickModeChange = { viewModel.setQuickMode(it) },
                    onSelectQuickFont = { viewModel.selectFont(it) },
                    onAssignSlot = { slot, fontId -> viewModel.assignSlotFont(slot, fontId) },
                    onImportForSlot = { slot -> launchFontPicker(slot) },
                    onScopeChange = { sys, oem, mono, clock ->
                        viewModel.updateScope(sys, oem, mono, clock)
                    },
                    onApplyClick = { showApplyConfirm = true },
                    onExportZipClick = launchZipExport
                )
                2 -> BackupTab(
                    state = state,
                    onToggleEnabled = { viewModel.toggleModuleEnabled(it) },
                    onRestoreClick = { showRestoreConfirm = true },
                    onRebootClick = { showRebootConfirm = true }
                )
            }

            if (state.isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = state.busyMessage.ifBlank { "Working..." },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.errorMessage != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissMessages() },
            title = { Text("Notice") },
            text = { Text(state.errorMessage.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissMessages() }) { Text("OK") }
            }
        )
    }

    if (showApplyConfirm) {
        val count = state.plannedReplacements.size
        AlertDialog(
            onDismissRequest = { showApplyConfirm = false },
            icon = { Icon(Icons.Rounded.Security, contentDescription = null) },
            title = { Text("Apply systemless font?") },
            text = {
                Text(
                    "TypeRoot will create or update a systemless module at /data/adb/modules/typeroot_font/ covering $count font file(s) without modifying /system directly.\n\n" +
                        "Your stock fonts.xml metadata is backed up first. A reboot is required for the new font to appear system-wide."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showApplyConfirm = false
                    viewModel.applySystemlessly()
                }) {
                    Text("Install Module")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApplyConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (state.showRebootPrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissRebootPrompt() },
            icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            title = { Text("Reboot to finish?") },
            text = { Text("Your font module changes will take effect after rebooting your device.") },
            confirmButton = {
                Button(onClick = { viewModel.rebootDevice(soft = false) }) {
                    Text("Reboot Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissRebootPrompt() }) {
                    Text("Later")
                }
            }
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            icon = { Icon(Icons.Rounded.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Restore stock fonts?") },
            text = { Text("This removes the TypeRoot systemless module from /data/adb/modules/typeroot_font/. Your imported fonts stay saved in the app library.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showRestoreConfirm = false
                        viewModel.restoreStockFonts()
                    }
                ) {
                    Text("Restore Stock")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showRebootConfirm) {
        AlertDialog(
            onDismissRequest = { showRebootConfirm = false },
            title = { Text("Reboot device?") },
            text = { Text("Choose a full reboot (recommended for Magisk, KernelSU, and APatch) to cleanly reload system fonts.") },
            confirmButton = {
                Button(onClick = {
                    showRebootConfirm = false
                    viewModel.rebootDevice(soft = false)
                }) { Text("Full Reboot") }
            },
            dismissButton = {
                TextButton(onClick = { showRebootConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FontsTab(
    state: MainUiState,
    onImportClick: () -> Unit,
    onSelectFont: (String) -> Unit,
    onDeleteFont: (String) -> Unit,
    onSampleTextChange: (String) -> Unit,
    onSampleSizeChange: (Float) -> Unit,
    onGoToApply: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            StatusBanner(state)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onImportClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import .ttf / .otf")
                }
                if (state.selectedFont != null) {
                    OutlinedButton(
                        onClick = onGoToApply,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(50.dp)
                    ) {
                        Text("Apply")
                    }
                }
            }
        }

        item {
            FontPreviewCard(
                font = state.selectedFont,
                sampleText = state.previewText,
                sampleSizeSp = state.previewSizeSp,
                onSampleTextChange = onSampleTextChange,
                onSampleSizeChange = onSampleSizeChange
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved Library (${state.fonts.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (state.fonts.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.FontDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Text("No fonts imported yet", fontWeight = FontWeight.Medium)
                        Text(
                            "Tap Import .ttf / .otf above to pick a font from your downloads or cloud storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.fonts, key = { it.id }) { font ->
                FontLibraryItemCard(
                    font = font,
                    selected = font.id == state.selectedFont?.id,
                    onClick = { onSelectFont(font.id) },
                    onDelete = { onDeleteFont(font.id) }
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun StatusBanner(state: MainUiState) {
    val env = state.environment
    val isOk = env.hasRoot
    val containerColor = if (isOk) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (state.isLoadingRoot) {
                        "Checking root environment..."
                    } else if (isOk) {
                        "${env.manager.label} • ${env.moduleStatus.label}"
                    } else {
                        "Root access not detected"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (isOk) {
                        buildString {
                            append("Android ${env.androidVersion}")
                            if (env.managerVersion.isNotBlank()) append(" • ${env.managerVersion}")
                            if (env.detectedFontFiles.isNotEmpty()) {
                                append(" • ${env.detectedFontFiles.size} targets")
                            }
                        }
                    } else {
                        "Preview fonts or export a flashable Magisk / KernelSU / APatch ZIP."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FontLibraryItemCard(
    font: ImportedFont,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val family = remember(font.storedPath) {
        runCatching { FontFamily(Typeface.createFromFile(File(font.storedPath))) }
            .getOrDefault(FontFamily.Default)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Aa",
                    fontFamily = family,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = font.displayName,
                    fontFamily = family,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${font.styleLabel} • ${font.metadata.format.label} • ${formatBytes(font.metadata.fileSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete font",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ApplyTab(
    state: MainUiState,
    onQuickModeChange: (Boolean) -> Unit,
    onSelectQuickFont: (String) -> Unit,
    onAssignSlot: (FontSlot, String?) -> Unit,
    onImportForSlot: (FontSlot) -> Unit,
    onScopeChange: (Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onApplyClick: () -> Unit,
    onExportZipClick: () -> Unit
) {
    val cfg = state.applyConfig
    val targetsByCategory = remember(state.availableTargets) {
        state.availableTargets.groupBy { it.category }
    }
    val plannedCount = state.plannedReplacements.size

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Mapping Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = cfg.quickMode,
                            onClick = { onQuickModeChange(true) },
                            label = { Text("Quick (Single Font)") }
                        )
                        FilterChip(
                            selected = !cfg.quickMode,
                            onClick = { onQuickModeChange(false) },
                            label = { Text("Weight Slots") }
                        )
                    }
                    Text(
                        text = if (cfg.quickMode) {
                            "Applies one imported font across all enabled system font weights cleanly."
                        } else {
                            "Assign distinct .ttf/.otf faces per weight. Unassigned slots fall back to Regular."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (cfg.quickMode) {
            item {
                SlotAssignmentCard(
                    slot = FontSlot.REGULAR,
                    assignedFont = state.fonts.firstOrNull { it.id == cfg.quickFontId },
                    allFonts = state.fonts,
                    onPickFont = { font -> onAssignSlot(FontSlot.REGULAR, font?.id) },
                    onQuickSelectOverride = { font ->
                        if (font != null) onSelectQuickFont(font.id)
                    },
                    onImport = { onImportForSlot(FontSlot.REGULAR) },
                    labelOverride = "Selected System Font"
                )
            }
        } else {
            items(FontSlot.entries) { slot ->
                val assigned = state.fonts.firstOrNull { it.id == cfg.slotAssignments[slot] }
                SlotAssignmentCard(
                    slot = slot,
                    assignedFont = assigned,
                    allFonts = state.fonts,
                    onPickFont = { font -> onAssignSlot(slot, font?.id) },
                    onQuickSelectOverride = null,
                    onImport = { onImportForSlot(slot) }
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Target Scope", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    ScopeToggleRow(
                        title = "System UI (Roboto / Sans-serif)",
                        subtitle = "${targetsByCategory[TargetCategory.SYSTEM_UI]?.size ?: 0} font file(s)",
                        checked = cfg.includeSystemUi,
                        onCheckedChange = { onScopeChange(it, null, null, null) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ScopeToggleRow(
                        title = state.oemFamilyLabel ?: "OEM Brand Fonts",
                        subtitle = "${targetsByCategory[TargetCategory.OEM_BRAND]?.size ?: 0} file(s) • Pixel / HyperOS / OneUI / OxygenOS",
                        checked = cfg.includeOemBrandFonts,
                        onCheckedChange = { onScopeChange(null, it, null, null) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ScopeToggleRow(
                        title = "Monospace",
                        subtitle = "${targetsByCategory[TargetCategory.MONOSPACE]?.size ?: 0} code/terminal font file(s)",
                        checked = cfg.includeMonospace,
                        onCheckedChange = { onScopeChange(null, null, it, null) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ScopeToggleRow(
                        title = "Lock Screen Clock",
                        subtitle = "${targetsByCategory[TargetCategory.LOCK_CLOCK]?.size ?: 0} file(s) • Optional",
                        checked = cfg.includeLockClock,
                        onCheckedChange = { onScopeChange(null, null, null, it) }
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Emoji and CJK fallback fonts are always preserved to prevent missing icons or tofu characters.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onApplyClick,
                    enabled = state.environment.hasRoot && plannedCount > 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (!state.environment.hasRoot) "Root Required for Direct Install"
                        else "Apply Systemlessly ($plannedCount targets)"
                    )
                }

                OutlinedButton(
                    onClick = onExportZipClick,
                    enabled = plannedCount > 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Export Flashable Module ZIP")
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SlotAssignmentCard(
    slot: FontSlot,
    assignedFont: ImportedFont?,
    allFonts: List<ImportedFont>,
    onPickFont: (ImportedFont?) -> Unit,
    onQuickSelectOverride: ((ImportedFont?) -> Unit)?,
    onImport: () -> Unit,
    labelOverride: String? = null
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = labelOverride ?: slot.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = assignedFont?.let { "${it.displayName} (${it.metadata.subfamilyName})" }
                        ?: if (slot.required) "Tap to choose a font" else "Fallback to Regular",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                TextButton(onClick = {
                    if (allFonts.isEmpty()) onImport() else expanded = true
                }) {
                    Text(if (allFonts.isEmpty()) "Import" else "Change")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    allFonts.forEach { font ->
                        DropdownMenuItem(
                            text = { Text("${font.displayName} (${font.metadata.subfamilyName})") },
                            onClick = {
                                expanded = false
                                (onQuickSelectOverride ?: onPickFont)(font)
                            }
                        )
                    }
                    if (!slot.required && assignedFont != null && labelOverride == null) {
                        DropdownMenuItem(
                            text = { Text("Reset to Regular fallback") },
                            onClick = {
                                expanded = false
                                onPickFont(null)
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("+ Import new .ttf / .otf") },
                        onClick = {
                            expanded = false
                            onImport()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScopeToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BackupTab(
    state: MainUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onRestoreClick: () -> Unit,
    onRebootClick: () -> Unit
) {
    val env = state.environment
    val active = env.activeModule
    val installed = env.moduleStatus != ModuleStatus.NOT_INSTALLED
    val enabled = env.moduleStatus == ModuleStatus.ACTIVE || env.moduleStatus == ModuleStatus.PENDING_REBOOT

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Active Systemless Module", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    DetailLine("Root Manager", if (env.hasRoot) "${env.manager.label} ${env.managerVersion}".trim() else "Not granted")
                    DetailLine("Module Status", env.moduleStatus.label)
                    DetailLine("Module Path", "/data/adb/modules/typeroot_font")
                    if (active != null) {
                        DetailLine("Font", active.fontName)
                        DetailLine("Mode", active.modeLabel)
                        if (active.fileCount > 0) DetailLine("Replaced Targets", "${active.fileCount} files")
                        if (active.appliedAtMs > 0L) {
                            DetailLine(
                                "Applied",
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                    .format(Date(active.appliedAtMs))
                            )
                        }
                    }

                    if (installed && env.hasRoot) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Module", fontWeight = FontWeight.Medium)
                                Text(
                                    "Turn off to revert to stock without deleting your module",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = enabled, onCheckedChange = onToggleEnabled)
                        }
                    }
                }
            }
        }

        if (env.backupManifest != null) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Stock Backup Snapshot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        DetailLine("Device", env.backupManifest.deviceModel)
                        DetailLine("Android", env.backupManifest.androidVersion)
                        DetailLine("fonts.xml Snapshot", if (env.backupManifest.fontsXmlBackedUp) "/data/adb/typeroot/fonts.xml.bak" else "Missing")
                        env.backupManifest.oemFontFamily?.let { DetailLine("Detected OEM Font", it) }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onRestoreClick,
                    enabled = env.hasRoot && installed,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = if (installed) 0.7f else 0.25f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Restore Stock System Fonts")
                }

                Button(
                    onClick = onRebootClick,
                    enabled = env.hasRoot,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Reboot Device")
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Safety & Bootloop Recovery", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "TypeRoot never writes directly to /system or /product. Every change lives inside a standard Magisk / KernelSU / APatch module.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "If a broken font ever prevents booting: boot into Android Safe Mode (Magisk/KernelSU auto-disables modules) or delete /data/adb/modules/typeroot_font from recovery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
