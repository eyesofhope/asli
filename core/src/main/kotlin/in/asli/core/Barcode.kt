package `in`.asli.core

sealed interface ScanResult {
    data class ProductCode(val gtin: String) : ScanResult
    data class Link(val url: String) : ScanResult
    data class Unsupported(val raw: String) : ScanResult
}

object Barcode {
    private val digitalLink = Regex("""/(?:01|gtin)/(\d{8,14})(?=[/?#]|$)""")
    private val elementString = Regex("""^(?:\(01\)|\]d201|01)(\d{14})""")

    fun isValidGtin(code: String): Boolean {
        if (code.length !in setOf(8, 12, 13, 14) || !code.all { it.isDigit() }) return false
        val sum = code.dropLast(1).reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return (10 - sum % 10) % 10 == code.last() - '0'
    }

    /** UPC-A is padded to 13 digits and a GTIN-14 with a leading zero is trimmed, matching Open Food Facts keys. */
    fun normalise(code: String): String = when {
        code.length == 12 -> "0$code"
        code.length == 14 && code.startsWith("0") -> code.substring(1)
        else -> code
    }

    /** Expands an 8-digit UPC-E (number system, six digits, check) to the UPC-A it abbreviates. */
    fun expandUpcE(code: String): String? {
        if (code.length != 8 || !code.all { it.isDigit() } || code[0] !in "01") return null
        val d = code.substring(1, 7)
        val body = when (val last = d[5]) {
            '0', '1', '2' -> d.take(2) + last + "0000" + d.substring(2, 5)
            '3' -> d.take(3) + "00000" + d.substring(3, 5)
            '4' -> d.take(4) + "00000" + d[4]
            else -> d.take(5) + "0000" + last
        }
        return (code[0] + body + code[7]).takeIf(::isValidGtin)
    }

    /** Interprets whatever a barcode or QR code contained. */
    fun parse(raw: String): ScanResult {
        val text = raw.trim()
        if (text.all { it.isDigit() } && isValidGtin(text)) return ScanResult.ProductCode(normalise(text))
        val gtin = digitalLink.find(text)?.groupValues?.get(1) ?: elementString.find(text)?.groupValues?.get(1)
        if (gtin != null && isValidGtin(gtin)) return ScanResult.ProductCode(normalise(gtin))
        if (text.startsWith("http://", true) || text.startsWith("https://", true)) return ScanResult.Link(text)
        return ScanResult.Unsupported(text)
    }
}
