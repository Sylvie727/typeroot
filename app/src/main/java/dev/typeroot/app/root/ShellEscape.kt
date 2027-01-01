package dev.typeroot.app.root

object ShellEscape {
    /**
     * Quotes an arbitrary string safely for POSIX sh by wrapping in single quotes
     * and escaping embedded single quotes.
     */
    fun quote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }

    fun isSafeFontFileName(name: String): Boolean {
        if (name.isBlank() || name.contains('/') || name.contains("..")) return false
        return name.matches(Regex("^[A-Za-z0-9._-]+\\.(ttf|otf)$", RegexOption.IGNORE_CASE))
    }
}
