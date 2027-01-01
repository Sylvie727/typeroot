package dev.typeroot.app.font

enum class FontFormat(val extension: String, val label: String) {
    TTF("ttf", "TTF"),
    OTF("otf", "OTF")
}

data class FontMetadata(
    val format: FontFormat,
    val familyName: String,
    val subfamilyName: String,
    val fullName: String,
    val postScriptName: String,
    val versionString: String,
    val weightClass: Int,
    val isItalic: Boolean,
    val isVariable: Boolean,
    val fileSizeBytes: Long
)

data class ImportedFont(
    val id: String,
    val fileName: String,
    val storedPath: String,
    val sha256: String,
    val metadata: FontMetadata,
    val importedAtMs: Long
) {
    val displayName: String
        get() = metadata.familyName.ifBlank {
            fileName.substringBeforeLast('.')
        }

    val styleLabel: String
        get() = buildString {
            append(metadata.subfamilyName.ifBlank { "Regular" })
            if (metadata.isVariable && !contains("Variable", ignoreCase = true)) {
                append(" • Variable")
            }
        }
}

enum class FontSlot(
    val id: String,
    val label: String,
    val description: String,
    val required: Boolean = false
) {
    REGULAR("regular", "Regular", "Primary body & UI text", required = true),
    MEDIUM("medium", "Medium", "Subheadings, tabs, buttons"),
    BOLD("bold", "Bold", "Titles, emphasis, strong labels"),
    LIGHT("light", "Light / Thin", "Subtle display text"),
    ITALIC("italic", "Italic", "Slanted body emphasis"),
    BOLD_ITALIC("bold_italic", "Bold Italic", "Strong slanted text"),
    MONOSPACE("monospace", "Monospace", "Code blocks & terminal text")
}

data class FontApplyConfig(
    val quickMode: Boolean = true,
    val quickFontId: String? = null,
    val slotAssignments: Map<FontSlot, String> = emptyMap(),
    val includeSystemUi: Boolean = true,
    val includeOemBrandFonts: Boolean = true,
    val includeMonospace: Boolean = false,
    val includeLockClock: Boolean = false
)
