package dev.typeroot.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.typeroot.app.font.FontApplyConfig
import dev.typeroot.app.font.FontLibraryStore
import dev.typeroot.app.font.FontSlot
import dev.typeroot.app.font.ImportResult
import dev.typeroot.app.font.ImportedFont
import dev.typeroot.app.root.ApplyResult
import dev.typeroot.app.root.BackupAndRestoreManager
import dev.typeroot.app.root.FontTarget
import dev.typeroot.app.root.FontTargetPlanner
import dev.typeroot.app.root.ModuleBuilder
import dev.typeroot.app.root.PlannedReplacement
import dev.typeroot.app.root.RootEnvironment
import dev.typeroot.app.root.RootManager
import dev.typeroot.app.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainUiState(
    val isLoadingRoot: Boolean = true,
    val isBusy: Boolean = false,
    val busyMessage: String = "",
    val environment: RootEnvironment = RootEnvironment(
        hasRoot = false,
        manager = RootManager.NONE,
        managerVersion = "",
        androidVersion = "",
        sdkInt = 0,
        deviceModel = "",
        moduleStatus = dev.typeroot.app.root.ModuleStatus.NOT_INSTALLED
    ),
    val fonts: List<ImportedFont> = emptyList(),
    val selectedFontId: String? = null,
    val applyConfig: FontApplyConfig = FontApplyConfig(),
    val previewText: String = "The quick brown fox jumps over the lazy dog. 0123456789",
    val previewSizeSp: Float = 20f,
    val snackMessage: String? = null,
    val errorMessage: String? = null,
    val showRebootPrompt: Boolean = false,
    val pendingSlotImport: FontSlot? = null
) {
    val selectedFont: ImportedFont?
        get() = fonts.firstOrNull { it.id == selectedFontId } ?: fonts.firstOrNull()

    val availableTargets: List<FontTarget>
        get() = environment.detectedFontFiles.ifEmpty { FontTargetPlanner.fallbackTargets() }

    val plannedReplacements: List<PlannedReplacement>
        get() = FontTargetPlanner.planReplacements(applyConfig, fonts, availableTargets)

    val oemFamilyLabel: String?
        get() = FontTargetPlanner.detectOemLabel(availableTargets)
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = FontLibraryStore(application)
    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    init {
        loadFonts()
        refreshRootEnvironment()
    }

    private fun loadFonts() {
        val loaded = store.loadAll()
        val firstId = loaded.firstOrNull()?.id
        _state.update { current ->
            current.copy(
                fonts = loaded,
                selectedFontId = current.selectedFontId?.takeIf { id -> loaded.any { it.id == id } } ?: firstId,
                applyConfig = current.applyConfig.copy(
                    quickFontId = current.applyConfig.quickFontId?.takeIf { id -> loaded.any { it.id == id } } ?: firstId,
                    slotAssignments = current.applyConfig.slotAssignments.filterValues { id -> loaded.any { it.id == id } }
                        .let { filtered ->
                            if (filtered.isEmpty() && firstId != null) {
                                mapOf(FontSlot.REGULAR to firstId)
                            } else filtered
                        }
                )
            )
        }
    }

    fun refreshRootEnvironment() {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingRoot = true) }
            val env = RootShell.detectEnvironment()
            _state.update { it.copy(isLoadingRoot = false, environment = env) }
        }
    }

    fun importFontUri(uri: Uri, assignToSlot: FontSlot? = null) {
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, busyMessage = "Validating font file...") }
            val result = withContext(Dispatchers.IO) { store.importFromUri(uri) }
            when (result) {
                is ImportResult.Success -> {
                    val refreshed = store.loadAll()
                    val font = result.font
                    _state.update { current ->
                        val updatedSlots = current.applyConfig.slotAssignments.toMutableMap()
                        if (assignToSlot != null) {
                            updatedSlots[assignToSlot] = font.id
                        } else if (updatedSlots[FontSlot.REGULAR] == null) {
                            updatedSlots[FontSlot.REGULAR] = font.id
                        }
                        current.copy(
                            isBusy = false,
                            busyMessage = "",
                            fonts = refreshed,
                            selectedFontId = font.id,
                            pendingSlotImport = null,
                            applyConfig = current.applyConfig.copy(
                                quickFontId = font.id,
                                slotAssignments = updatedSlots
                            ),
                            snackMessage = if (result.alreadyExisted) {
                                "Already in library — selected ${font.displayName}"
                            } else {
                                "Imported ${font.displayName} (${font.metadata.format.label})"
                            }
                        )
                    }
                }
                is ImportResult.Failure -> {
                    _state.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            pendingSlotImport = null,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun setPendingSlotImport(slot: FontSlot?) {
        _state.update { it.copy(pendingSlotImport = slot) }
    }

    fun selectFont(fontId: String) {
        _state.update { current ->
            current.copy(
                selectedFontId = fontId,
                applyConfig = current.applyConfig.copy(
                    quickFontId = fontId,
                    slotAssignments = if (current.applyConfig.slotAssignments.isEmpty()) {
                        mapOf(FontSlot.REGULAR to fontId)
                    } else current.applyConfig.slotAssignments
                )
            )
        }
    }

    fun deleteFont(fontId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { store.deleteFont(fontId) }
            val nextId = updated.firstOrNull()?.id
            _state.update { current ->
                current.copy(
                    fonts = updated,
                    selectedFontId = if (current.selectedFontId == fontId) nextId else current.selectedFontId,
                    applyConfig = current.applyConfig.copy(
                        quickFontId = if (current.applyConfig.quickFontId == fontId) nextId else current.applyConfig.quickFontId,
                        slotAssignments = current.applyConfig.slotAssignments.filterValues { it != fontId }
                    ),
                    snackMessage = "Removed font from library"
                )
            }
        }
    }

    fun updatePreviewText(text: String) {
        _state.update { it.copy(previewText = text) }
    }

    fun updatePreviewSize(sizeSp: Float) {
        _state.update { it.copy(previewSizeSp = sizeSp.coerceIn(12f, 40f)) }
    }

    fun setQuickMode(quickMode: Boolean) {
        _state.update { current ->
            val fallbackId = current.selectedFont?.id
            val slots = if (!quickMode && current.applyConfig.slotAssignments.isEmpty() && fallbackId != null) {
                mapOf(FontSlot.REGULAR to fallbackId)
            } else {
                current.applyConfig.slotAssignments
            }
            current.copy(
                applyConfig = current.applyConfig.copy(
                    quickMode = quickMode,
                    quickFontId = current.applyConfig.quickFontId ?: fallbackId,
                    slotAssignments = slots
                )
            )
        }
    }

    fun assignSlotFont(slot: FontSlot, fontId: String?) {
        _state.update { current ->
            val map = current.applyConfig.slotAssignments.toMutableMap()
            if (fontId == null) map.remove(slot) else map[slot] = fontId
            current.copy(applyConfig = current.applyConfig.copy(slotAssignments = map))
        }
    }

    fun updateScope(
        includeSystemUi: Boolean? = null,
        includeOemBrandFonts: Boolean? = null,
        includeMonospace: Boolean? = null,
        includeLockClock: Boolean? = null
    ) {
        _state.update { current ->
            current.copy(
                applyConfig = current.applyConfig.copy(
                    includeSystemUi = includeSystemUi ?: current.applyConfig.includeSystemUi,
                    includeOemBrandFonts = includeOemBrandFonts ?: current.applyConfig.includeOemBrandFonts,
                    includeMonospace = includeMonospace ?: current.applyConfig.includeMonospace,
                    includeLockClock = includeLockClock ?: current.applyConfig.includeLockClock
                )
            )
        }
    }

    fun applySystemlessly() {
        val snapshot = _state.value
        val replacements = snapshot.plannedReplacements
        if (replacements.isEmpty()) {
            _state.update { it.copy(errorMessage = "Select a font and at least one target category first.") }
            return
        }
        val activeFontName = if (snapshot.applyConfig.quickMode) {
            snapshot.fonts.firstOrNull { it.id == snapshot.applyConfig.quickFontId }?.displayName ?: "Custom Font"
        } else {
            snapshot.fonts.firstOrNull { it.id == snapshot.applyConfig.slotAssignments[FontSlot.REGULAR] }?.displayName
                ?: "Custom Font Mix"
        }
        val modeLabel = if (snapshot.applyConfig.quickMode) "Quick Mode" else "Weight Slots"

        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, busyMessage = "Installing systemless font module...") }
            val result = ModuleBuilder.installSystemlessly(
                context = getApplication(),
                environment = snapshot.environment,
                fontName = activeFontName,
                modeLabel = modeLabel,
                replacements = replacements
            )
            when (result) {
                is ApplyResult.Success -> {
                    val env = RootShell.detectEnvironment()
                    _state.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            environment = env,
                            snackMessage = result.message,
                            showRebootPrompt = true
                        )
                    }
                }
                is ApplyResult.Failure -> {
                    _state.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            errorMessage = result.reason
                        )
                    }
                }
            }
        }
    }

    fun exportModuleZip(outputUri: Uri) {
        val snapshot = _state.value
        val replacements = snapshot.plannedReplacements
        if (replacements.isEmpty()) {
            _state.update { it.copy(errorMessage = "Import and select a font before exporting a module ZIP.") }
            return
        }
        val fontName = if (snapshot.applyConfig.quickMode) {
            snapshot.fonts.firstOrNull { it.id == snapshot.applyConfig.quickFontId }?.displayName ?: "CustomFont"
        } else {
            snapshot.fonts.firstOrNull { it.id == snapshot.applyConfig.slotAssignments[FontSlot.REGULAR] }?.displayName
                ?: "CustomFontMix"
        }

        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, busyMessage = "Building flashable module ZIP...") }
            val err = withContext(Dispatchers.IO) {
                try {
                    val stream = getApplication<Application>().contentResolver.openOutputStream(outputUri)
                        ?: return@withContext "Could not open destination file for writing."
                    stream.use { out ->
                        ModuleBuilder.writeModuleZip(out, fontName, replacements)
                    }
                    null
                } catch (e: Exception) {
                    "Export failed: ${e.message ?: "Unknown error"}"
                }
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    busyMessage = "",
                    snackMessage = if (err == null) "Saved flashable module ZIP (${replacements.size} font files)." else null,
                    errorMessage = err
                )
            }
        }
    }

    fun toggleModuleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, busyMessage = if (enabled) "Enabling module..." else "Disabling module...") }
            val res = BackupAndRestoreManager.setModuleEnabled(enabled)
            val env = RootShell.detectEnvironment()
            _state.update {
                it.copy(
                    isBusy = false,
                    busyMessage = "",
                    environment = env,
                    snackMessage = (res as? ApplyResult.Success)?.message,
                    errorMessage = (res as? ApplyResult.Failure)?.reason,
                    showRebootPrompt = res is ApplyResult.Success
                )
            }
        }
    }

    fun restoreStockFonts() {
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, busyMessage = "Removing TypeRoot module...") }
            val res = BackupAndRestoreManager.restoreStockFonts()
            val env = RootShell.detectEnvironment()
            _state.update {
                it.copy(
                    isBusy = false,
                    busyMessage = "",
                    environment = env,
                    snackMessage = (res as? ApplyResult.Success)?.message,
                    errorMessage = (res as? ApplyResult.Failure)?.reason,
                    showRebootPrompt = res is ApplyResult.Success
                )
            }
        }
    }

    fun rebootDevice(soft: Boolean = false) {
        viewModelScope.launch {
            _state.update { it.copy(showRebootPrompt = false, isBusy = true, busyMessage = "Rebooting...") }
            val res = BackupAndRestoreManager.rebootDevice(soft)
            if (res is ApplyResult.Failure) {
                _state.update { it.copy(isBusy = false, busyMessage = "", errorMessage = res.reason) }
            }
        }
    }

    fun dismissMessages() {
        _state.update { it.copy(snackMessage = null, errorMessage = null) }
    }

    fun dismissRebootPrompt() {
        _state.update { it.copy(showRebootPrompt = false) }
    }
}
