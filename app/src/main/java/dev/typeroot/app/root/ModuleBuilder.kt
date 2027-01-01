package dev.typeroot.app.root

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed class ApplyResult {
    data class Success(val replacedCount: Int, val message: String) : ApplyResult()
    data class Failure(val reason: String) : ApplyResult()
}

object ModuleBuilder {

    const val MODULE_VERSION = "1.0.0"
    const val MODULE_VERSION_CODE = "1"

    fun buildModuleProp(fontName: String, fileCount: Int): String = buildString {
        appendLine("id=${RootShell.MODULE_ID}")
        appendLine("name=TypeRoot Font ($fontName)")
        appendLine("version=v$MODULE_VERSION")
        appendLine("versionCode=$MODULE_VERSION_CODE")
        appendLine("author=TypeRoot")
        appendLine("description=Systemless custom font ($fontName) replacing $fileCount system font target(s). Disable or remove in TypeRoot or your root manager to restore stock fonts.")
    }

    fun buildCustomizeSh(): String = """
        #!/system/bin/sh
        ui_print "Installing TypeRoot custom font module..."
        set_perm_recursive "${'$'}MODPATH/system" 0 0 0755 0644
        chcon -R u:object_r:system_file:s0 "${'$'}MODPATH/system" 2>/dev/null || true
        ui_print "Done! Reboot your device to apply the new font."
    """.trimIndent() + "\n"

    fun buildUninstallSh(): String = """
        #!/system/bin/sh
        rm -f ${RootShell.ACTIVE_STATE_PATH}
    """.trimIndent() + "\n"

    fun buildServiceSh(): String = """
        #!/system/bin/sh
        MODDIR=${'$'}{0%/*}
        rm -f "${'$'}MODDIR/.pending_reboot"
    """.trimIndent() + "\n"

    /**
     * Standard Magisk/KernelSU/APatch flashable update-binary wrapper.
     */
    fun buildUpdateBinary(): String = """
        #!/sbin/sh
        OUTFD=${'$'}2
        ZIPFILE=${'$'}3
        ui_print() { echo "ui_print ${'$'}1" > /proc/self/fd/${'$'}OUTFD; echo "ui_print" > /proc/self/fd/${'$'}OUTFD; }
        require_new_magisk() {
          ui_print "Please install this ZIP from Magisk, KernelSU, or APatch Manager."
          exit 1
        }
        [ -f /data/adb/magisk/util_functions.sh ] || require_new_magisk
        . /data/adb/magisk/util_functions.sh
        install_module
        exit 0
    """.trimIndent() + "\n"

    /**
     * Writes a flashable Magisk / KernelSU / APatch module ZIP to the given OutputStream.
     */
    fun writeModuleZip(
        outputStream: OutputStream,
        fontName: String,
        replacements: List<PlannedReplacement>
    ) {
        ZipOutputStream(outputStream.buffered()).use { zip ->
            zip.setLevel(Deflater.DEFAULT_COMPRESSION)

            fun addTextEntry(path: String, text: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            addTextEntry("META-INF/com/google/android/update-binary", buildUpdateBinary())
            addTextEntry("META-INF/com/google/android/updater-script", "#MAGISK\n")
            addTextEntry("module.prop", buildModuleProp(fontName, replacements.size))
            addTextEntry("customize.sh", buildCustomizeSh())
            addTextEntry("service.sh", buildServiceSh())
            addTextEntry("uninstall.sh", buildUninstallSh())

            val addedPaths = HashSet<String>()
            for (item in replacements) {
                val entryPath = item.target.moduleRelativePath
                if (!addedPaths.add(entryPath)) continue
                val src = File(item.sourceFilePath)
                if (!src.exists()) continue
                zip.putNextEntry(ZipEntry(entryPath))
                src.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Installs the font module directly under /data/adb/modules/typeroot_font/ atomically
     * with backup manifest creation, 0755/0644 permissions, and SELinux context restoration.
     */
    suspend fun installSystemlessly(
        context: Context,
        environment: RootEnvironment,
        fontName: String,
        modeLabel: String,
        replacements: List<PlannedReplacement>
    ): ApplyResult = withContext(Dispatchers.IO) {
        if (!environment.hasRoot) {
            return@withContext ApplyResult.Failure("Root access is required to install directly.")
        }
        if (replacements.isEmpty()) {
            return@withContext ApplyResult.Failure("No matching system font targets were selected.")
        }

        // Copy module metadata files to app cache so root shell can read them cleanly
        val stageDir = File(context.cacheDir, "module_stage").apply {
            deleteRecursively()
            mkdirs()
        }

        return@withContext try {
            val modulePropFile = File(stageDir, "module.prop").apply {
                writeText(buildModuleProp(fontName, replacements.size))
            }
            val customizeFile = File(stageDir, "customize.sh").apply {
                writeText(buildCustomizeSh())
            }
            val uninstallFile = File(stageDir, "uninstall.sh").apply {
                writeText(buildUninstallSh())
            }
            val serviceFile = File(stageDir, "service.sh").apply {
                writeText(buildServiceSh())
            }

            val now = System.currentTimeMillis()
            val backupManifest = JSONObject().apply {
                put("createdAtMs", now)
                put("androidVersion", environment.androidVersion)
                put("deviceModel", environment.deviceModel)
                put("fontsXmlBackedUp", true)
                put("systemFontCount", environment.detectedFontFiles.size)
                put("oemFontFamily", FontTargetPlanner.detectOemLabel(environment.detectedFontFiles) ?: "")
                put("replacedTargets", JSONArray(replacements.map { it.target.absoluteSystemPath }))
            }
            val backupManifestFile = File(stageDir, "backup_manifest.json").apply {
                writeText(backupManifest.toString(2))
            }

            val activeState = JSONObject().apply {
                put("fontName", fontName)
                put("appliedAtMs", now)
                put("fileCount", replacements.size)
                put("modeLabel", modeLabel)
            }
            val activeStateFile = File(stageDir, "active_state.json").apply {
                writeText(activeState.toString(2))
            }

            val script = buildString {
                appendLine("set -e")
                appendLine("mkdir -p ${ShellEscape.quote(RootShell.BACKUP_DIR)}")
                appendLine("chmod 0755 ${ShellEscape.quote(RootShell.BACKUP_DIR)}")
                // Backup original fonts.xml only once so stock snapshot is preserved
                appendLine(
                    "if [ ! -f ${ShellEscape.quote(RootShell.BACKUP_FONTS_XML_PATH)} ] && [ -f /system/etc/fonts.xml ]; then " +
                        "cp -f /system/etc/fonts.xml ${ShellEscape.quote(RootShell.BACKUP_FONTS_XML_PATH)}; " +
                        "chmod 0644 ${ShellEscape.quote(RootShell.BACKUP_FONTS_XML_PATH)}; fi"
                )
                appendLine(
                    "if [ ! -f ${ShellEscape.quote(RootShell.BACKUP_MANIFEST_PATH)} ]; then " +
                        "cp -f ${ShellEscape.quote(backupManifestFile.absolutePath)} ${ShellEscape.quote(RootShell.BACKUP_MANIFEST_PATH)}; " +
                        "chmod 0644 ${ShellEscape.quote(RootShell.BACKUP_MANIFEST_PATH)}; fi"
                )

                // Clean staging dir under /data/adb/modules/
                appendLine("mkdir -p /data/adb/modules")
                appendLine("rm -rf ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)}")
                appendLine("mkdir -p ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)}")

                appendLine("cp -f ${ShellEscape.quote(modulePropFile.absolutePath)} ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/module.prop")}")
                appendLine("cp -f ${ShellEscape.quote(customizeFile.absolutePath)} ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/customize.sh")}")
                appendLine("cp -f ${ShellEscape.quote(uninstallFile.absolutePath)} ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/uninstall.sh")}")
                appendLine("cp -f ${ShellEscape.quote(serviceFile.absolutePath)} ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/service.sh")}")
                appendLine("chmod 0644 ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/module.prop")}")
                appendLine("chmod 0755 ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/customize.sh")} ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/service.sh")} ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/uninstall.sh")}")

                val createdDirs = HashSet<String>()
                var copiedCount = 0
                for (item in replacements) {
                    val srcFile = File(item.sourceFilePath)
                    if (!srcFile.exists()) continue
                    val dstDir = "${RootShell.MODULE_TMP_DIR}/${item.target.partition.moduleSubDir}"
                    if (createdDirs.add(dstDir)) {
                        appendLine("mkdir -p ${ShellEscape.quote(dstDir)}")
                    }
                    val dstPath = "$dstDir/${item.target.fileName}"
                    appendLine("cp -f ${ShellEscape.quote(srcFile.absolutePath)} ${ShellEscape.quote(dstPath)}")
                    appendLine("chmod 0644 ${ShellEscape.quote(dstPath)}")
                    copiedCount++
                }
                if (copiedCount == 0) {
                    return@withContext ApplyResult.Failure("No valid source font files were found in your library.")
                }

                // Set ownership, permissions, and SELinux context for Android zygote/system_server
                appendLine("chown -R 0:0 ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)}")
                appendLine("find ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)}/system -type d -exec chmod 0755 {} +")
                appendLine("find ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)}/system -type f -exec chmod 0644 {} +")
                appendLine("chcon -R u:object_r:system_file:s0 ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)}/system 2>/dev/null || true")

                // Mark pending reboot until next boot confirms it's active (cleared lazily or user-verified)
                appendLine("touch ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/.pending_reboot")}")
                appendLine("chmod 0644 ${ShellEscape.quote("${RootShell.MODULE_TMP_DIR}/.pending_reboot")}")

                // Swap module directory atomically
                appendLine("rm -rf ${ShellEscape.quote(RootShell.MODULE_DIR)}")
                appendLine("mv ${ShellEscape.quote(RootShell.MODULE_TMP_DIR)} ${ShellEscape.quote(RootShell.MODULE_DIR)}")

                // Record active state
                appendLine("cp -f ${ShellEscape.quote(activeStateFile.absolutePath)} ${ShellEscape.quote(RootShell.ACTIVE_STATE_PATH)}")
                appendLine("chmod 0644 ${ShellEscape.quote(RootShell.ACTIVE_STATE_PATH)}")
                appendLine("sync")
                appendLine("echo OK_COUNT=$copiedCount")
            }

            val result = RootShell.run(script, timeoutSeconds = 60)
            if (!result.isSuccess) {
                return@withContext ApplyResult.Failure(
                    "Root install failed (exit ${result.exitCode}): ${result.stderr.ifBlank { result.stdout }}"
                )
            }

            val match = Regex("OK_COUNT=(\\d+)").find(result.stdout)
            val count = match?.groupValues?.get(1)?.toIntOrNull() ?: replacements.size
            ApplyResult.Success(
                replacedCount = count,
                message = "Installed $fontName across $count font target(s). Reboot to apply."
            )
        } catch (e: Exception) {
            ApplyResult.Failure("Failed to install module: ${e.message ?: "Unknown error"}")
        } finally {
            stageDir.deleteRecursively()
        }
    }
}
