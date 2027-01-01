package dev.typeroot.app.root

import dev.typeroot.app.font.FontSlot

enum class RootManager(val label: String) {
    MAGISK("Magisk"),
    KERNELSU("KernelSU"),
    APATCH("APatch"),
    GENERIC_SU("Root (su)"),
    NONE("No Root")
}

enum class ModuleStatus(val label: String) {
    NOT_INSTALLED("Stock / Not Installed"),
    ACTIVE("Active"),
    DISABLED("Disabled (Stock)"),
    PENDING_REMOVAL("Pending Removal (Reboot)"),
    PENDING_REBOOT("Installed (Reboot to Apply)")
}

data class ActiveModuleInfo(
    val fontName: String,
    val appliedAtMs: Long,
    val fileCount: Int,
    val modeLabel: String,
    val status: ModuleStatus
)

data class BackupManifest(
    val createdAtMs: Long,
    val androidVersion: String,
    val deviceModel: String,
    val fontsXmlBackedUp: Boolean,
    val systemFontCount: Int,
    val oemFontFamily: String?
)

data class RootEnvironment(
    val hasRoot: Boolean,
    val manager: RootManager,
    val managerVersion: String,
    val androidVersion: String,
    val sdkInt: Int,
    val deviceModel: String,
    val moduleStatus: ModuleStatus,
    val activeModule: ActiveModuleInfo? = null,
    val backupManifest: BackupManifest? = null,
    val detectedFontFiles: List<FontTarget> = emptyList(),
    val diagnosticMessage: String = ""
)

enum class TargetPartition(val moduleSubDir: String, val systemDir: String) {
    SYSTEM("system/fonts", "/system/fonts"),
    PRODUCT("system/product/fonts", "/product/fonts")
}

enum class TargetCategory(val label: String) {
    SYSTEM_UI("System UI"),
    OEM_BRAND("OEM Brand"),
    MONOSPACE("Monospace"),
    LOCK_CLOCK("Lock Clock")
}

data class FontTarget(
    val fileName: String,
    val partition: TargetPartition,
    val category: TargetCategory,
    val preferredSlot: FontSlot
) {
    val moduleRelativePath: String
        get() = "${partition.moduleSubDir}/$fileName"

    val absoluteSystemPath: String
        get() = "${partition.systemDir}/$fileName"
}

data class PlannedReplacement(
    val target: FontTarget,
    val sourceFilePath: String,
    val sourceDisplayName: String
)

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}
