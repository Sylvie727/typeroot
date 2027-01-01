package dev.typeroot.app.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object BackupAndRestoreManager {

    suspend fun setModuleEnabled(enabled: Boolean): ApplyResult = withContext(Dispatchers.IO) {
        val disablePath = ShellEscape.quote("${RootShell.MODULE_DIR}/disable")
        val cmd = if (enabled) {
            "if [ -d ${ShellEscape.quote(RootShell.MODULE_DIR)} ]; then rm -f $disablePath && sync && echo OK; else echo MISSING; fi"
        } else {
            "if [ -d ${ShellEscape.quote(RootShell.MODULE_DIR)} ]; then touch $disablePath && chmod 0644 $disablePath && sync && echo OK; else echo MISSING; fi"
        }
        val res = RootShell.run(cmd)
        when {
            !res.isSuccess -> ApplyResult.Failure("Could not update module state: ${res.stderr}")
            res.stdout.contains("MISSING") -> ApplyResult.Failure("No TypeRoot module is currently installed.")
            enabled -> ApplyResult.Success(0, "Font module enabled. Reboot to apply.")
            else -> ApplyResult.Success(0, "Font module disabled. Reboot to revert to stock fonts.")
        }
    }

    suspend fun restoreStockFonts(): ApplyResult = withContext(Dispatchers.IO) {
        val cmd = """
            set -e
            if [ -d ${ShellEscape.quote(RootShell.MODULE_DIR)} ]; then
              touch ${ShellEscape.quote("${RootShell.MODULE_DIR}/remove")}
              rm -rf ${ShellEscape.quote(RootShell.MODULE_DIR)}
            fi
            rm -rf ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)}
            rm -f ${ShellEscape.quote(RootShell.ACTIVE_STATE_PATH)}
            sync
            echo OK
        """.trimIndent()
        val res = RootShell.run(cmd)
        if (!res.isSuccess) {
            ApplyResult.Failure("Failed to restore stock fonts: ${res.stderr.ifBlank { res.stdout }}")
        } else {
            ApplyResult.Success(0, "TypeRoot module removed. Reboot your device to restore stock system fonts.")
        }
    }

    suspend fun rebootDevice(soft: Boolean = false): ApplyResult = withContext(Dispatchers.IO) {
        val cmd = if (soft) {
            "setprop ctl.restart zygote"
        } else {
            "svc power reboot || reboot"
        }
        val res = RootShell.run(cmd, timeoutSeconds = 10)
        if (res.isSuccess) {
            ApplyResult.Success(0, if (soft) "Soft reboot triggered." else "Rebooting device...")
        } else {
            ApplyResult.Failure("Reboot command failed: ${res.stderr.ifBlank { "Please reboot manually." }}")
        }
    }
}
