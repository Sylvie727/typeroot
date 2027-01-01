package dev.typeroot.app.font

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

sealed class FontParseResult {
    data class Valid(val metadata: FontMetadata) : FontParseResult()
    data class Invalid(val reason: String) : FontParseResult()
}

/**
 * Validates and extracts metadata from OpenType/TrueType (.ttf, .otf) font binaries
 * without invoking native rendering APIs, so it is safe to run on untrusted files and in JVM tests.
 */
object FontParser {
    private const val MAX_FONT_BYTES = 40L * 1024L * 1024L // 40 MB safety cap
    private const val MIN_FONT_BYTES = 128L

    private const val SFNT_TTF_1 = 0x00010000
    private const val SFNT_TRUE = 0x74727565 // 'true'
    private const val SFNT_OTTO = 0x4F54544F // 'OTTO'
    private const val SFNT_TYP1 = 0x74797031 // 'typ1'
    private const val SIG_TTCF = 0x74746366  // 'ttcf'
    private const val SIG_WOFF = 0x774F4646  // 'wOFF'
    private const val SIG_WOFF2 = 0x774F4632 // 'wOF2'

    private data class TableRecord(val tag: String, val offset: Int, val length: Int)

    fun parse(file: File, fallbackName: String = file.name): FontParseResult {
        if (!file.exists() || !file.isFile) {
            return FontParseResult.Invalid("Font file does not exist.")
        }
        val size = file.length()
        if (size < MIN_FONT_BYTES) {
            return FontParseResult.Invalid("File is too small to be a valid font (${size} bytes).")
        }
        if (size > MAX_FONT_BYTES) {
            return FontParseResult.Invalid("Font file exceeds the 40 MB safety limit.")
        }
        val bytes = try {
            file.readBytes()
        } catch (e: Exception) {
            return FontParseResult.Invalid("Unable to read font file: ${e.message}")
        }
        return parseBytes(bytes, fallbackName)
    }

    fun parseBytes(bytes: ByteArray, fallbackName: String = "ImportedFont.ttf"): FontParseResult {
        val size = bytes.size.toLong()
        if (size < MIN_FONT_BYTES) {
            return FontParseResult.Invalid("File is too small to be a valid font (${size} bytes).")
        }
        if (size > MAX_FONT_BYTES) {
            return FontParseResult.Invalid("Font file exceeds the 40 MB safety limit.")
        }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val sfnt = buf.getInt(0)

        val format = when (sfnt) {
            SFNT_TTF_1, SFNT_TRUE, SFNT_TYP1 -> FontFormat.TTF
            SFNT_OTTO -> FontFormat.OTF
            SIG_TTCF -> return FontParseResult.Invalid(
                "Font collection (.ttc) files are not directly supported. Extract a single .ttf or .otf face first."
            )
            SIG_WOFF, SIG_WOFF2 -> return FontParseResult.Invalid(
                "Web fonts (.woff / .woff2) cannot be used directly by Android. Convert it to .ttf or .otf first."
            )
            else -> return FontParseResult.Invalid(
                "Unrecognized font header. Please select a valid .ttf or .otf font file."
            )
        }

        val numTables = readU16(buf, 4)
        if (numTables == 0 || numTables > 128) {
            return FontParseResult.Invalid("Font table directory is invalid ($numTables tables).")
        }
        val dirEnd = 12 + numTables * 16
        if (dirEnd > bytes.size) {
            return FontParseResult.Invalid("Font file is truncated in its table directory.")
        }

        val tables = HashMap<String, TableRecord>(numTables)
        for (i in 0 until numTables) {
            val base = 12 + i * 16
            val tag = String(bytes, base, 4, StandardCharsets.US_ASCII)
            val offset = buf.getInt(base + 8)
            val length = buf.getInt(base + 12)
            if (offset < 0 || length < 0 || offset.toLong() + length.toLong() > bytes.size.toLong()) {
                return FontParseResult.Invalid("Font table '$tag' is out of bounds (corrupted file).")
            }
            tables[tag] = TableRecord(tag, offset, length)
        }

        val requiredTables = listOf("head", "name", "cmap")
        for (req in requiredTables) {
            val record = tables[req]
                ?: return FontParseResult.Invalid("Font is missing required OpenType table '$req'.")
            if (record.length < 16) {
                return FontParseResult.Invalid("Required font table '$req' is truncated.")
            }
        }

        val names = parseNameTable(bytes, buf, tables["name"]!!)
        val baseFallback = fallbackName.substringBeforeLast('.').replace('_', ' ').trim()
            .ifBlank { "Imported Font" }

        val family = names[16]?.takeIf { it.isNotBlank() }
            ?: names[1]?.takeIf { it.isNotBlank() }
            ?: baseFallback
        val subfamily = names[17]?.takeIf { it.isNotBlank() }
            ?: names[2]?.takeIf { it.isNotBlank() }
            ?: "Regular"
        val fullName = names[4]?.takeIf { it.isNotBlank() } ?: "$family $subfamily".trim()
        val postScriptName = names[6]?.takeIf { it.isNotBlank() } ?: family.replace(" ", "")
        val version = names[5]?.takeIf { it.isNotBlank() } ?: "Unknown"

        val headTable = tables["head"]!!
        val headMacStyle = if (headTable.length >= 46) {
            readU16(buf, headTable.offset + 44)
        } else 0

        val os2Table = tables["OS/2"]
        val weightClass = if (os2Table != null && os2Table.length >= 6) {
            readU16(buf, os2Table.offset + 4).coerceIn(100, 900)
        } else 400
        val os2FsSelection = if (os2Table != null && os2Table.length >= 64) {
            readU16(buf, os2Table.offset + 62)
        } else 0

        val isItalic = (os2FsSelection and 0x01) != 0 ||
            (headMacStyle and 0x02) != 0 ||
            subfamily.contains("italic", ignoreCase = true) ||
            subfamily.contains("oblique", ignoreCase = true)

        val isVariable = tables.containsKey("fvar")

        return FontParseResult.Valid(
            FontMetadata(
                format = format,
                familyName = family,
                subfamilyName = subfamily,
                fullName = fullName,
                postScriptName = postScriptName,
                versionString = version,
                weightClass = weightClass,
                isItalic = isItalic,
                isVariable = isVariable,
                fileSizeBytes = size
            )
        )
    }

    private fun parseNameTable(bytes: ByteArray, buf: ByteBuffer, table: TableRecord): Map<Int, String> {
        val result = HashMap<Int, String>()
        if (table.length < 6) return result

        val count = readU16(buf, table.offset + 2)
        val stringOffset = readU16(buf, table.offset + 4)
        val storageStart = table.offset + stringOffset
        if (storageStart >= table.offset + table.length) return result

        val priority = HashMap<Int, Int>()
        val maxRecords = minOf(count, (table.length - 6) / 12)
        for (i in 0 until maxRecords) {
            val recBase = table.offset + 6 + i * 12
            val platformId = readU16(buf, recBase)
            val encodingId = readU16(buf, recBase + 2)
            val languageId = readU16(buf, recBase + 4)
            val nameId = readU16(buf, recBase + 6)
            val strLen = readU16(buf, recBase + 8)
            val strOff = readU16(buf, recBase + 10)

            if (nameId !in setOf(1, 2, 4, 5, 6, 16, 17)) continue
            val absStart = storageStart + strOff
            val absEnd = absStart + strLen
            if (absStart < table.offset || absEnd > table.offset + table.length || strLen == 0) continue

            val score = when {
                platformId == 3 && (encodingId == 1 || encodingId == 10) && languageId == 0x0409 -> 4
                platformId == 3 && (encodingId == 1 || encodingId == 10) -> 3
                platformId == 0 -> 2
                platformId == 1 && encodingId == 0 && languageId == 0 -> 2
                platformId == 1 && encodingId == 0 -> 1
                else -> 0
            }
            if (score == 0 || score <= (priority[nameId] ?: -1)) continue

            val decoded = when (platformId) {
                0, 3 -> String(bytes, absStart, strLen, StandardCharsets.UTF_16BE)
                else -> String(bytes, absStart, strLen, StandardCharsets.ISO_8859_1)
            }.replace("\u0000", "").trim()

            if (decoded.isNotEmpty()) {
                result[nameId] = decoded
                priority[nameId] = score
            }
        }
        return result
    }

    private fun readU16(buf: ByteBuffer, offset: Int): Int {
        return buf.getShort(offset).toInt() and 0xFFFF
    }
}
