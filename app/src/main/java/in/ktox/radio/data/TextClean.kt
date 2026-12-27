package `in`.ktox.radio.data

/**
 * Pure-Kotlin cleanup for text coming from Icecast (status-json.xsl and in-stream ICY metadata).
 *
 * - Icecast's XSLT emits non-ASCII characters as HTML numeric entities (e.g. "&#27744;" for 池).
 * - Metadata pushed to an MP3 mount without charset=UTF-8 is read by Icecast as ISO-8859-1, so UTF-8
 *   bytes come back double-encoded ("Ǧ" -> "Ç¦"); [repairMojibake] reverses that when it is unambiguous.
 * - RDS/ICY noise can contain control characters that render as boxes; they are removed.
 *
 * No Android APIs are used, so it runs unchanged in JVM unit tests.
 */
object TextClean {

    private val ENTITY = Regex("&(#[0-9]{1,8}|#[xX][0-9a-fA-F]{1,7}|[A-Za-z][A-Za-z0-9]{1,31});")

    private val NAMED: Map<String, String> = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
        "ndash" to "\u2013", "mdash" to "\u2014", "hellip" to "\u2026", "lsquo" to "\u2018", "rsquo" to "\u2019",
        "sbquo" to "\u201A", "ldquo" to "\u201C", "rdquo" to "\u201D", "bdquo" to "\u201E", "laquo" to "\u00AB",
        "raquo" to "\u00BB", "lsaquo" to "\u2039", "rsaquo" to "\u203A", "bull" to "\u2022", "middot" to "\u00B7",
        "copy" to "\u00A9", "reg" to "\u00AE", "trade" to "\u2122", "deg" to "\u00B0", "plusmn" to "\u00B1",
        "times" to "\u00D7", "divide" to "\u00F7", "frac12" to "\u00BD", "frac14" to "\u00BC", "frac34" to "\u00BE",
        "sup2" to "\u00B2", "sup3" to "\u00B3", "micro" to "\u00B5", "para" to "\u00B6", "sect" to "\u00A7",
        "cent" to "\u00A2", "pound" to "\u00A3", "euro" to "\u20AC", "yen" to "\u00A5", "iexcl" to "\u00A1",
        "iquest" to "\u00BF", "shy" to "\u00AD", "dagger" to "\u2020", "Dagger" to "\u2021", "prime" to "\u2032",
        "hearts" to "\u2665", "star" to "\u2606",
        "Agrave" to "\u00C0", "Aacute" to "\u00C1", "Acirc" to "\u00C2", "Atilde" to "\u00C3", "Auml" to "\u00C4",
        "Aring" to "\u00C5", "AElig" to "\u00C6", "Ccedil" to "\u00C7", "Egrave" to "\u00C8", "Eacute" to "\u00C9",
        "Ecirc" to "\u00CA", "Euml" to "\u00CB", "Igrave" to "\u00CC", "Iacute" to "\u00CD", "Icirc" to "\u00CE",
        "Iuml" to "\u00CF", "Ntilde" to "\u00D1", "Ograve" to "\u00D2", "Oacute" to "\u00D3", "Ocirc" to "\u00D4",
        "Otilde" to "\u00D5", "Ouml" to "\u00D6", "Oslash" to "\u00D8", "Ugrave" to "\u00D9", "Uacute" to "\u00DA",
        "Ucirc" to "\u00DB", "Uuml" to "\u00DC", "Yacute" to "\u00DD", "szlig" to "\u00DF",
        "agrave" to "\u00E0", "aacute" to "\u00E1", "acirc" to "\u00E2", "atilde" to "\u00E3", "auml" to "\u00E4",
        "aring" to "\u00E5", "aelig" to "\u00E6", "ccedil" to "\u00E7", "egrave" to "\u00E8", "eacute" to "\u00E9",
        "ecirc" to "\u00EA", "euml" to "\u00EB", "igrave" to "\u00EC", "iacute" to "\u00ED", "icirc" to "\u00EE",
        "iuml" to "\u00EF", "ntilde" to "\u00F1", "ograve" to "\u00F2", "oacute" to "\u00F3", "ocirc" to "\u00F4",
        "otilde" to "\u00F5", "ouml" to "\u00F6", "oslash" to "\u00F8", "ugrave" to "\u00F9", "uacute" to "\u00FA",
        "ucirc" to "\u00FB", "uuml" to "\u00FC", "yacute" to "\u00FD", "yuml" to "\u00FF",
    )

    /** Decodes decimal, hex and common named HTML entities. Malformed or unknown entities are left as-is. */
    fun decodeEntities(input: String): String {
        if (input.indexOf('&') < 0) return input
        return ENTITY.replace(input) { m ->
            val body = m.groupValues[1]
            if (body[0] == '#') {
                val cp = if (body.length > 1 && (body[1] == 'x' || body[1] == 'X')) {
                    body.substring(2).toIntOrNull(16)
                } else {
                    body.substring(1).toIntOrNull(10)
                }
                if (cp != null && isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
            } else {
                NAMED[body] ?: m.value
            }
        }
    }

    private fun isValidCodePoint(cp: Int): Boolean =
        cp in 1..0x10FFFF && cp !in 0xD800..0xDFFF

    /**
     * If the text looks like UTF-8 that was mis-read as ISO-8859-1 (every char <= U+00FF, at least one >= U+0080,
     * and the Latin-1 bytes form *strictly valid* UTF-8), return the properly decoded text. Otherwise unchanged,
     * so genuine Latin-1 text such as "Café" is never touched.
     */
    fun repairMojibake(input: String): String {
        var high = false
        for (c in input) {
            if (c.code > 0xFF) return input
            if (c.code >= 0x80) high = true
        }
        if (!high) return input
        val bytes = ByteArray(input.length) { input[it].code.toByte() }
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            input
        }
    }

    /** Removes C0/C1 control characters (shown as boxes) and collapses runs of whitespace. */
    fun stripControls(input: String): String {
        val sb = StringBuilder(input.length)
        var lastSpace = false
        for (c in input) {
            val ch = if (c == '\t' || c == '\n' || c == '\r' || c == '\u00A0') ' ' else c
            if (Character.getType(ch) == Character.CONTROL.toInt()) continue
            if (ch == ' ') {
                if (lastSpace) continue
                lastSpace = true
            } else {
                lastSpace = false
            }
            sb.append(ch)
        }
        return sb.toString().trim()
    }

    /** Full pipeline for anything shown to the user. Returns null for blank results. */
    fun clean(input: CharSequence?): String? {
        if (input == null) return null
        val s = stripControls(repairMojibake(decodeEntities(input.toString())))
        return s.ifEmpty { null }
    }
}
