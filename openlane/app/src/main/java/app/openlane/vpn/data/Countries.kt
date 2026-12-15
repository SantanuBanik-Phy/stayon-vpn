package app.openlane.vpn.data

import java.util.Locale

object Countries {
    fun flag(code: String): String {
        val cc = code.uppercase(Locale.ROOT)
        if (cc.length != 2 || !cc.all { it in 'A'..'Z' }) return "🌐" // globe
        val first = Character.toChars(0x1F1E6 + (cc[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (cc[1] - 'A'))
        return String(first) + String(second)
    }

    fun name(code: String, fallback: String = code): String {
        if (code.length != 2) return fallback
        val n = Locale("", code.uppercase(Locale.ROOT)).getDisplayCountry(Locale.getDefault())
        return if (n.isNullOrBlank() || n.equals(code, ignoreCase = true)) fallback else n
    }

    private val SHORT = mapOf("US" to "USA", "GB" to "UK", "AE" to "UAE", "KR" to "S. Korea", "RU" to "Russia", "HK" to "Hong Kong")

    /** Short name for small tiles. */
    fun shortName(code: String): String = SHORT[code.uppercase(Locale.ROOT)] ?: name(code)
}
