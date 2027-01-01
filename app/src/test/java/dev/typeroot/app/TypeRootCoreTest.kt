package dev.typeroot.app

import dev.typeroot.app.font.FontApplyConfig
import dev.typeroot.app.font.FontFormat
import dev.typeroot.app.font.FontMetadata
import dev.typeroot.app.font.FontParseResult
import dev.typeroot.app.font.FontParser
import dev.typeroot.app.font.FontSlot
import dev.typeroot.app.font.ImportedFont
import dev.typeroot.app.root.FontTargetPlanner
import dev.typeroot.app.root.ModuleBuilder
import dev.typeroot.app.root.ShellEscape
import dev.typeroot.app.root.TargetCategory
import dev.typeroot.app.root.TargetPartition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

class TypeRootCoreTest {

    @Test
    fun shellEscapeQuotesSingleQuotesSafely() {
        assertEquals("'hello world'", ShellEscape.quote("hello world"))
        assertEquals("'it'\\''s safe'", ShellEscape.quote("it's safe"))
        assertTrue(ShellEscape.isSafeFontFileName("Roboto-Regular.ttf"))
        assertTrue(ShellEscape.isSafeFontFileName("GoogleSans_Bold.otf"))
        assertFalse(ShellEscape.isSafeFontFileName("../evil.ttf"))
        assertFalse(ShellEscape.isSafeFontFileName("font.sh"))
    }

    @Test
    fun fontParserRejectsWoff2AndTtc() {
        val woff2 = ByteArray(256)
        ByteBuffer.wrap(woff2).order(ByteOrder.BIG_ENDIAN).putInt(0, 0x774F4632)
        val resWoff2 = FontParser.parseBytes(woff2)
        assertTrue(resWoff2 is FontParseResult.Invalid)

        val ttc = ByteArray(256)
        ByteBuffer.wrap(ttc).order(ByteOrder.BIG_ENDIAN).putInt(0, 0x74746366)
        val resTtc = FontParser.parseBytes(ttc)
        assertTrue(resTtc is FontParseResult.Invalid)
    }

    @Test
    fun fontParserExtractsSyntheticTtfMetadataAndVariableFlag() {
        val bytes = buildSyntheticSfnt(
            sfntVersion = 0x00010000,
            family = "Test Sans",
            subfamily = "Bold",
            weightClass = 700,
            includeFvar = true
        )
        val result = FontParser.parseBytes(bytes)
        assertTrue("Expected valid parse result, got $result", result is FontParseResult.Valid)
        val meta = (result as FontParseResult.Valid).metadata
        assertEquals(FontFormat.TTF, meta.format)
        assertEquals("Test Sans", meta.familyName)
        assertEquals("Bold", meta.subfamilyName)
        assertEquals(700, meta.weightClass)
        assertTrue(meta.isVariable)
    }

    @Test
    fun targetPlannerClassifiesOemAndExcludesEmoji() {
        val targets = FontTargetPlanner.classifyDiscoveredFiles(
            systemFiles = listOf(
                "Roboto-Regular.ttf",
                "Roboto-Bold.ttf",
                "NotoColorEmoji.ttf",
                "DroidSansMono.ttf",
                "AndroidClock.ttf"
            ),
            productFiles = listOf(
                "GoogleSans-Regular.ttf",
                "GoogleSans-BoldItalic.ttf"
            )
        )
        assertFalse(targets.any { it.fileName.contains("Emoji") })
        assertTrue(targets.any { it.fileName == "Roboto-Regular.ttf" && it.category == TargetCategory.SYSTEM_UI })
        assertTrue(targets.any { it.fileName == "GoogleSans-Regular.ttf" && it.partition == TargetPartition.PRODUCT && it.category == TargetCategory.OEM_BRAND })
        assertTrue(targets.any { it.fileName == "DroidSansMono.ttf" && it.category == TargetCategory.MONOSPACE })
        assertTrue(targets.any { it.fileName == "AndroidClock.ttf" && it.category == TargetCategory.LOCK_CLOCK })
        assertEquals("Google Sans (Pixel)", FontTargetPlanner.detectOemLabel(targets))
    }

    @Test
    fun moduleZipContainsMagiskStructureAndFontFiles() {
        val tmpFont = File.createTempFile("typeroot_test_", ".ttf")
        tmpFont.writeBytes(buildSyntheticSfnt(0x00010000, "DemoFont", "Regular", 400, false))
        try {
            val font = ImportedFont(
                id = "abc123",
                fileName = "DemoFont.ttf",
                storedPath = tmpFont.absolutePath,
                sha256 = "00",
                metadata = FontMetadata(FontFormat.TTF, "DemoFont", "Regular", "DemoFont Regular", "DemoFont", "1.0", 400, false, false, tmpFont.length()),
                importedAtMs = 1L
            )
            val targets = FontTargetPlanner.classifyDiscoveredFiles(listOf("Roboto-Regular.ttf"), emptyList())
            val replacements = FontTargetPlanner.planReplacements(
                FontApplyConfig(quickMode = true, quickFontId = font.id),
                listOf(font),
                targets
            )
            val out = ByteArrayOutputStream()
            ModuleBuilder.writeModuleZip(out, "DemoFont", replacements)

            val entries = HashSet<String>()
            ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entries.add(entry.name)
                }
            }
            assertTrue(entries.contains("META-INF/com/google/android/update-binary"))
            assertTrue(entries.contains("META-INF/com/google/android/updater-script"))
            assertTrue(entries.contains("module.prop"))
            assertTrue(entries.contains("customize.sh"))
            assertTrue(entries.contains("service.sh"))
            assertTrue(entries.contains("uninstall.sh"))
            assertTrue(entries.contains("system/fonts/Roboto-Regular.ttf"))
        } finally {
            tmpFont.delete()
        }
    }

    private fun buildSyntheticSfnt(
        sfntVersion: Int,
        family: String,
        subfamily: String,
        weightClass: Int,
        includeFvar: Boolean
    ): ByteArray {
        val head = ByteArray(54)
        val cmap = ByteArray(20)
        val os2 = ByteArray(68).also {
            val b = ByteBuffer.wrap(it).order(ByteOrder.BIG_ENDIAN)
            b.putShort(4, weightClass.toShort())
        }
        val nameBytes = buildNameTable(mapOf(1 to family, 2 to subfamily, 4 to "$family $subfamily"))

        val tablePairs = mutableListOf(
            "OS/2" to os2,
            "cmap" to cmap,
            "head" to head,
            "name" to nameBytes
        )
        if (includeFvar) {
            tablePairs.add("fvar" to ByteArray(16))
        }
        tablePairs.sortBy { it.first }

        val dirSize = 12 + tablePairs.size * 16
        val totalSize = dirSize + tablePairs.sumOf { it.second.size }
        val out = ByteArray(totalSize)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)

        buf.putInt(0, sfntVersion)
        buf.putShort(4, tablePairs.size.toShort())

        var dataOffset = dirSize
        tablePairs.forEachIndexed { idx, (tag, data) ->
            val rec = 12 + idx * 16
            tag.toByteArray(Charsets.US_ASCII).copyInto(out, rec)
            buf.putInt(rec + 8, dataOffset)
            buf.putInt(rec + 12, data.size)
            data.copyInto(out, dataOffset)
            dataOffset += data.size
        }
        return out
    }

    private fun buildNameTable(names: Map<Int, String>): ByteArray {
        val encoded = names.entries.map { (id, text) -> id to text.toByteArray(Charsets.UTF_16BE) }
        val headerSize = 6 + encoded.size * 12
        val strSize = encoded.sumOf { it.second.size }
        val out = ByteArray(headerSize + strSize)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)

        buf.putShort(0, 0)
        buf.putShort(2, encoded.size.toShort())
        buf.putShort(4, headerSize.toShort())

        var strOff = 0
        encoded.forEachIndexed { idx, (nameId, bytes) ->
            val rec = 6 + idx * 12
            buf.putShort(rec, 3)       // Windows platform
            buf.putShort(rec + 2, 1)   // Unicode BMP
            buf.putShort(rec + 4, 0x0409) // en-US
            buf.putShort(rec + 6, nameId.toShort())
            buf.putShort(rec + 8, bytes.size.toShort())
            buf.putShort(rec + 10, strOff.toShort())
            bytes.copyInto(out, headerSize + strOff)
            strOff += bytes.size
        }
        return out
    }
}
