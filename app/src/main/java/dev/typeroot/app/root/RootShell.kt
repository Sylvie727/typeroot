package dev.typeroot.app.root

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object RootShell {
    const val MODULE_ID = "typeroot_font"
    const val MODULE_DIR = "/data/adb/modules/$MODULE_ID"
    const val MODULE_TMP_DIR = "/data/adb/modules/${MODULE_ID}.tmp"
    const val BACKUP_DIR = "/data/adb/typeroot"
    const val BACKUP_MANIFEST_PATH = "$BACKUP_DIR/backup_manifest.json"
    const val BACKUP_FONTS_XML_PATH = "$BACKUP_DIR/fonts.xml.bak"
    const val ACTIVE_STATE_PATH = "$BACKUP_DIR/active_state.json"

    @Volatile
    private var cachedSuArgs: List<String>? = null

    fun run(command: String, timeoutSeconds: Long = 20): ShellResult {
        val suVariants = listOfNotNull(
            cachedSuArgs,
            listOf("su", "-mm", "-c", "sh"),
            listOf("su", "-c", "sh"),
            listOf("su")
        ).distinct()

        var lastError = ShellResult(-1, "", "Root binary (su) not found.")
        for (args in suVariants) {
            try {
                val cmd = if (args.last() == "sh") args else listOf("su")
                val process = ProcessBuilder(cmd).start()

                val stdoutBuf = ByteArrayOutputStream()
                val stderrBuf = ByteArrayOutputStream()
                val outThread = Thread {
                    runCatching { process.inputStream.copyTo(stdoutBuf) }
                }.apply { isDaemon = true; start() }
                val errThread = Thread {
                    runCatching { process.errorStream.copyTo(stderrBuf) }
                }.apply { isDaemon = true; start() }

                process.outputStream.bufferedWriter().use { writer ->
                    writer.write(command)
                    writer.newLine()
                    writer.write("exit $?")
                    writer.newLine()
                    writer.flush()
                }

                val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    return ShellResult(-1, "", "Root command timed out after ${timeoutSeconds}s.")
                }
                outThread.join(1000)
                errThread.join(1000)

                val result = ShellResult(
                    exitCode = process.exitValue(),
                    stdout = stdoutBuf.toString(Charsets.UTF_8.name()).trim(),
                    stderr = stderrBuf.toString(Charsets.UTF_8.name()).trim()
                )
                val unsupportedFlag = result.exitCode != 0 && (
                    result.stderr.contains("invalid option", ignoreCase = true) ||
                        result.stderr.contains("unknown option", ignoreCase = true) ||
                        result.stderr.contains("unrecognized option", ignoreCase = true) ||
                        result.stderr.contains("usage:", ignoreCase = true)
                    )
                if (unsupportedFlag) {
                    lastError = result
                    continue
                }
                if (cachedSuArgs == null && cmd.size >= 2) {
                    cachedSuArgs = cmd
                }
                return result
            } catch (e: Exception) {
                lastError = ShellResult(-1, "", e.message ?: "Failed to execute su.")
            }
        }
        return lastError
    }

    suspend fun detectEnvironment(): RootEnvironment = withContext(Dispatchers.IO) {
        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val androidVersion = Build.VERSION.RELEASE ?: "Unknown"
        val sdkInt = Build.VERSION.SDK_INT

        val idResult = run("id -u", timeoutSeconds = 10)
        val hasRoot = idResult.isSuccess && idResult.stdout.lineSequence().firstOrNull()?.trim() == "0"
        if (!hasRoot) {
            return@withContext RootEnvironment(
                hasRoot = false,
                manager = RootManager.NONE,
                managerVersion = "",
                androidVersion = androidVersion,
                sdkInt = sdkInt,
                deviceModel = deviceModel,
                moduleStatus = ModuleStatus.NOT_INSTALLED,
                diagnosticMessage = idResult.stderr.ifBlank {
                    "Grant root access in Magisk, KernelSU, or APatch to apply fonts directly. You can still preview fonts and export a flashable ZIP."
                }
            )
        }

        val (manager, version) = detectManager()
        val status = readModuleStatus()
        val activeModule = readActiveModuleInfo(status)
        val backupManifest = readBackupManifest()
        val discoveredTargets = discoverDeviceFontTargets()

        RootEnvironment(
            hasRoot = true,
            manager = manager,
            managerVersion = version,
            androidVersion = androidVersion,
            sdkInt = sdkInt,
            deviceModel = deviceModel,
            moduleStatus = status,
            activeModule = activeModule,
            backupManifest = backupManifest,
            detectedFontFiles = discoveredTargets
        )
    }

    private fun detectManager(): Pair<RootManager, String> {
        val magisk = run("magisk -v 2>/dev/null || true")
        if (magisk.isSuccess && magisk.stdout.isNotBlank()) {
            return RootManager.MAGISK to magisk.stdout.lineSequence().first().trim()
        }

        val ksu = run("if [ -x /data/adb/ksud ]; then /data/adb/ksud -V; elif command -v ksud >/dev/null 2>&1; then ksud -V; fi 2>/dev/null || true")
        if (ksu.isSuccess && ksu.stdout.isNotBlank()) {
            return RootManager.KERNELSU to ksu.stdout.lineSequence().first().trim()
        }

        val apatch = run("if [ -x /data/adb/apd ]; then /data/adb/apd -V; elif command -v apd >/dev/null 2>&1; then apd -V; fi 2>/dev/null || true")
        if (apatch.isSuccess && apatch.stdout.isNotBlank()) {
            return RootManager.APATCH to apatch.stdout.lineSequence().first().trim()
        }

        return RootManager.GENERIC_SU to "Root granted"
    }

    private fun readModuleStatus(): ModuleStatus {
        val cmd = """
            if [ ! -d ${ShellEscape.quote(MODULE_DIR)} ]; then
              echo "NOT_INSTALLED"
            elif [ -f ${ShellEscape.quote("$MODULE_DIR/remove")} ]; then
              echo "PENDING_REMOVAL"
            elif [ -f ${ShellEscape.quote("$MODULE_DIR/disable")} ]; then
              echo "DISABLED"
            elif [ -f ${ShellEscape.quote("$MODULE_DIR/.pending_reboot")} ]; then
              echo "PENDING_REBOOT"
            else
              echo "ACTIVE"
            fi
        """.trimIndent()
        val res = run(cmd)
        return when (res.stdout.lineSequence().firstOrNull()?.trim()) {
            "ACTIVE" -> ModuleStatus.ACTIVE
            "DISABLED" -> ModuleStatus.DISABLED
            "PENDING_REMOVAL" -> ModuleStatus.PENDING_REMOVAL
            "PENDING_REBOOT" -> ModuleStatus.PENDING_REBOOT
            else -> ModuleStatus.NOT_INSTALLED
        }
    }

    private fun readActiveModuleInfo(status: ModuleStatus): ActiveModuleInfo? {
        if (status == ModuleStatus.NOT_INSTALLED) return null
        val res = run("cat ${ShellEscape.quote(ACTIVE_STATE_PATH)} 2>/dev/null || true")
        if (!res.isSuccess || res.stdout.isBlank()) {
            return ActiveModuleInfo(
                fontName = "Custom Font Module",
                appliedAtMs = 0L,
                fileCount = 0,
                modeLabel = "Systemless",
                status = status
            )
        }
        return try {
            val obj = JSONObject(res.stdout)
            ActiveModuleInfo(
                fontName = obj.optString("fontName", "Custom Font"),
                appliedAtMs = obj.optLong("appliedAtMs", 0L),
                fileCount = obj.optInt("fileCount", 0),
                modeLabel = obj.optString("modeLabel", "Quick Mode"),
                status = status
            )
        } catch (_: Exception) {
            ActiveModuleInfo("Custom Font", 0L, 0, "Systemless", status)
        }
    }

    private fun readBackupManifest(): BackupManifest? {
        val res = run("cat ${ShellEscape.quote(BACKUP_MANIFEST_PATH)} 2>/dev/null || true")
        if (!res.isSuccess || res.stdout.isBlank()) return null
        return try {
            val obj = JSONObject(res.stdout)
            BackupManifest(
                createdAtMs = obj.optLong("createdAtMs", 0L),
                androidVersion = obj.optString("androidVersion", ""),
                deviceModel = obj.optString("deviceModel", ""),
                fontsXmlBackedUp = obj.optBoolean("fontsXmlBackedUp", false),
                systemFontCount = obj.optInt("systemFontCount", 0),
                oemFontFamily = obj.optString("oemFontFamily").takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun discoverDeviceFontTargets(): List<FontTarget> {
        val cmd = """
            echo "===SYSTEM==="
            ls -1 /system/fonts 2>/dev/null || true
            echo "===PRODUCT==="
            ls -1 /product/fonts 2>/dev/null || true
        """.trimIndent()
        val res = run(cmd)
        if (!res.isSuccess) return emptyList()

        val systemFiles = mutableListOf<String>()
        val productFiles = mutableListOf<String>()
        var current = ""
        res.stdout.lineSequence().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed == "===SYSTEM===" -> current = "SYSTEM"
                trimmed == "===PRODUCT===" -> current = "PRODUCT"
                trimmed.isEmpty() -> Unit
                current == "SYSTEM" -> systemFiles.add(trimmed)
                current == "PRODUCT" -> productFiles.add(trimmed)
            }
        }
        return FontTargetPlanner.classifyDiscoveredFiles(systemFiles, productFiles)
    }
}
