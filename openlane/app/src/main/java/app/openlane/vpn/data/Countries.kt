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
        val n = Locale("", code.uppercase(Locale.ROOT)).getDisplayCountry(I18n.locale())
        return if (n.isNullOrBlank() || n.equals(code, ignoreCase = true)) fallback else n
    }

    private val SHORT = mapOf("US" to "USA", "GB" to "UK", "AE" to "UAE", "KR" to "S. Korea", "RU" to "Russia", "HK" to "Hong Kong")

    private val SHORT_BN = mapOf("US" to "যুক্তরাষ্ট্র", "GB" to "যুক্তরাজ্য", "AE" to "আমিরাত", "KR" to "দ. কোরিয়া", "HK" to "হংকং")

    /** Short name for small tiles. */
    fun shortName(code: String): String {
        val cc = code.uppercase(Locale.ROOT)
        return (if (I18n.isBangla) SHORT_BN[cc] else SHORT[cc]) ?: name(code)
    }
}
