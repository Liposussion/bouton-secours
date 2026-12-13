package fr.pmognolle.boutonsecours

/**
 * Splits a text into SMS parts without SmsManager.divideMessage().
 * GSM 7-bit alphabet: 160 characters (153 per part when split); otherwise UCS-2: 70 (67 per part).
 * Cuts at the last space before the limit so words stay whole.
 */
object SmsSplitter {

    // GSM 03.38 basic character set (extension characters such as € or [ are treated as non-GSM: safe side)
    private const val GSM_BASIC =
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?" +
            "¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"

    fun isGsm(text: String): Boolean = text.all { GSM_BASIC.indexOf(it) >= 0 }

    fun split(text: String): List<String> {
        val gsm = isGsm(text)
        val single = if (gsm) 160 else 70
        if (text.length <= single) return listOf(text)
        val perPart = if (gsm) 153 else 67

        val parts = mutableListOf<String>()
        var rest = text
        while (rest.length > perPart) {
            var cut = rest.lastIndexOf(' ', perPart)
            if (cut <= 0) cut = perPart
            // Never split a surrogate pair
            if (Character.isHighSurrogate(rest[cut - 1])) cut--
            parts += rest.substring(0, cut)
            rest = rest.substring(cut)
        }
        if (rest.isNotEmpty()) parts += rest
        return parts
    }
}
