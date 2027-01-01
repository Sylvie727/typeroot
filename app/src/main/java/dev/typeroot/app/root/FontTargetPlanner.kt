package dev.typeroot.app.root

import dev.typeroot.app.font.FontApplyConfig
import dev.typeroot.app.font.FontSlot
import dev.typeroot.app.font.ImportedFont

object FontTargetPlanner {

    private val coreSystemUiNames = setOf(
        "Roboto-Regular.ttf",
        "RobotoStatic-Regular.ttf",
        "RobotoFlex-Regular.ttf",
        "Roboto-Thin.ttf",
        "Roboto-ThinItalic.ttf",
        "Roboto-Light.ttf",
        "Roboto-LightItalic.ttf",
        "Roboto-Italic.ttf",
        "Roboto-Medium.ttf",
        "Roboto-MediumItalic.ttf",
        "Roboto-Bold.ttf",
        "Roboto-BoldItalic.ttf",
        "Roboto-Black.ttf",
        "Roboto-BlackItalic.ttf",
        "DroidSans.ttf",
        "DroidSans-Bold.ttf"
    )

    private val monospaceNames = setOf(
        "DroidSansMono.ttf",
        "CutiveMono.ttf",
        "RobotoMono-Regular.ttf",
        "RobotoMono-Medium.ttf",
        "RobotoMono-Bold.ttf"
    )

    private val oemPrefixes = listOf(
        "GoogleSans",
        "MiSans",
        "MILanPro",
        "Miui",
        "OneUISans",
        "SECRoboto",
        "OPSans",
        "OnePlusSans",
        "SysFont"
    )

    private val lockClockPrefixes = listOf(
        "AndroidClock",
        "GoogleSansClock",
        "RobotoNum",
        "Clock"
    )

    private val neverReplaceSubstrings = listOf(
        "emoji",
        "symbol",
        "noto",
        "color",
        "cjk",
        "han",
        "bengali",
        "arabic",
        "hebrew",
        "thai",
        "devanagari"
    )

    fun classifyDiscoveredFiles(
        systemFiles: List<String>,
        productFiles: List<String>
    ): List<FontTarget> {
        val targets = mutableListOf<FontTarget>()
        val seen = HashSet<String>()

        fun process(list: List<String>, partition: TargetPartition) {
            for (raw in list) {
                val name = raw.trim()
                if (!ShellEscape.isSafeFontFileName(name)) continue
                val key = "${partition.name}:$name"
                if (!seen.add(key)) continue

                val lower = name.lowercase()
                if (neverReplaceSubstrings.any { lower.contains(it) }) continue

                val category = classifyCategory(name) ?: continue
                targets.add(
                    FontTarget(
                        fileName = name,
                        partition = partition,
                        category = category,
                        preferredSlot = inferSlot(name, category)
                    )
                )
            }
        }

        process(systemFiles, TargetPartition.SYSTEM)
        process(productFiles, TargetPartition.PRODUCT)

        return targets.sortedWith(compareBy({ it.category.ordinal }, { it.partition.ordinal }, { it.fileName }))
    }

    /**
     * Fallback list used when exporting a module ZIP without granted root access.
     */
    fun fallbackTargets(): List<FontTarget> {
        return classifyDiscoveredFiles(
            systemFiles = coreSystemUiNames.toList() + listOf("DroidSansMono.ttf", "AndroidClock.ttf"),
            productFiles = listOf(
                "GoogleSans-Regular.ttf",
                "GoogleSans-Medium.ttf",
                "GoogleSans-Bold.ttf",
                "GoogleSans-Italic.ttf",
                "GoogleSans-BoldItalic.ttf",
                "GoogleSansText-Regular.ttf",
                "GoogleSansText-Medium.ttf",
                "GoogleSansText-Bold.ttf",
                "GoogleSansText-Italic.ttf",
                "GoogleSansText-BoldItalic.ttf"
            )
        )
    }

    fun detectOemLabel(targets: List<FontTarget>): String? {
        val oem = targets.filter { it.category == TargetCategory.OEM_BRAND }.map { it.fileName }
        return when {
            oem.any { it.startsWith("GoogleSans", true) } -> "Google Sans (Pixel)"
            oem.any { it.startsWith("MiSans", true) || it.startsWith("MILanPro", true) } -> "MiSans (HyperOS / MIUI)"
            oem.any { it.startsWith("OneUISans", true) || it.startsWith("SECRoboto", true) } -> "One UI Sans (Samsung)"
            oem.any { it.startsWith("OPSans", true) || it.startsWith("OnePlusSans", true) || it.startsWith("SysFont", true) } -> "OnePlus / ColorOS Sans"
            oem.isNotEmpty() -> "OEM Brand Fonts"
            else -> null
        }
    }

    fun planReplacements(
        config: FontApplyConfig,
        library: List<ImportedFont>,
        availableTargets: List<FontTarget>
    ): List<PlannedReplacement> {
        val fontById = library.associateBy { it.id }
        val targets = filterTargets(availableTargets, config)
        if (targets.isEmpty()) return emptyList()

        val primaryFont = if (config.quickMode) {
            config.quickFontId?.let(fontById::get)
        } else {
            config.slotAssignments[FontSlot.REGULAR]?.let(fontById::get)
        } ?: return emptyList()

        return targets.mapNotNull { target ->
            val resolved = if (config.quickMode) {
                primaryFont
            } else {
                resolveSlotFont(target.preferredSlot, config.slotAssignments, fontById, primaryFont)
            }
            if (resolved.storedPath.isBlank()) return@mapNotNull null
            PlannedReplacement(
                target = target,
                sourceFilePath = resolved.storedPath,
                sourceDisplayName = resolved.displayName
            )
        }
    }

    fun filterTargets(availableTargets: List<FontTarget>, config: FontApplyConfig): List<FontTarget> {
        return availableTargets.filter { target ->
            when (target.category) {
                TargetCategory.SYSTEM_UI -> config.includeSystemUi
                TargetCategory.OEM_BRAND -> config.includeOemBrandFonts
                TargetCategory.MONOSPACE -> config.includeMonospace
                TargetCategory.LOCK_CLOCK -> config.includeLockClock
            }
        }
    }

    private fun resolveSlotFont(
        preferred: FontSlot,
        assignments: Map<FontSlot, String>,
        fontById: Map<String, ImportedFont>,
        fallbackRegular: ImportedFont
    ): ImportedFont {
        assignments[preferred]?.let(fontById::get)?.let { return it }
        return when (preferred) {
            FontSlot.BOLD_ITALIC ->
                assignments[FontSlot.BOLD]?.let(fontById::get)
                    ?: assignments[FontSlot.ITALIC]?.let(fontById::get)
                    ?: fallbackRegular
            FontSlot.MEDIUM ->
                assignments[FontSlot.REGULAR]?.let(fontById::get) ?: fallbackRegular
            FontSlot.LIGHT ->
                assignments[FontSlot.REGULAR]?.let(fontById::get) ?: fallbackRegular
            FontSlot.BOLD, FontSlot.ITALIC, FontSlot.MONOSPACE, FontSlot.REGULAR ->
                fallbackRegular
        }
    }

    private fun classifyCategory(name: String): TargetCategory? {
        if (name in coreSystemUiNames) return TargetCategory.SYSTEM_UI
        if (name in monospaceNames || name.contains("Mono", ignoreCase = true)) {
            return TargetCategory.MONOSPACE
        }
        if (lockClockPrefixes.any { name.startsWith(it, ignoreCase = true) }) {
            return TargetCategory.LOCK_CLOCK
        }
        if (oemPrefixes.any { name.startsWith(it, ignoreCase = true) }) {
            return TargetCategory.OEM_BRAND
        }
        return null
    }

    private fun inferSlot(name: String, category: TargetCategory): FontSlot {
        if (category == TargetCategory.MONOSPACE) return FontSlot.MONOSPACE
        val lower = name.lowercase()
        val hasBold = lower.contains("bold") || lower.contains("black") || lower.contains("heavy") || lower.contains("semibold")
        val hasItalic = lower.contains("italic") || lower.contains("oblique")
        return when {
            hasBold && hasItalic -> FontSlot.BOLD_ITALIC
            hasBold -> FontSlot.BOLD
            hasItalic -> FontSlot.ITALIC
            lower.contains("medium") -> FontSlot.MEDIUM
            lower.contains("light") || lower.contains("thin") -> FontSlot.LIGHT
            else -> FontSlot.REGULAR
        }
    }
}
