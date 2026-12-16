package com.baer.hado.almondia

/**
 * Parser for the Almondia description format: header lines `Key: value` at the top, one blank
 * line, then free-form notes. A header key matches `^[A-Z][A-Za-z-]*: `. If the first line is
 * not a header line the whole description is notes.
 *
 * Parsing keeps the exact line terminators and the separator, so composing an unchanged
 * [ParsedMeta] returns the original text byte for byte.
 */
object AlmondiaMeta {

    private val HEADER_LINE = Regex("^([A-Z][A-Za-z-]*): (.*)$", RegexOption.DOT_MATCHES_ALL)

    fun parse(description: String?): ParsedMeta {
        val text = description ?: ""
        val headers = mutableListOf<Header>()
        var pos = 0
        while (pos < text.length) {
            val nl = text.indexOf('\n', pos)
            val lineEnd = if (nl < 0) text.length else nl
            val crlf = nl > pos && text[nl - 1] == '\r'
            val contentEnd = if (crlf) lineEnd - 1 else lineEnd
            val content = text.substring(pos, contentEnd)
            val match = HEADER_LINE.matchEntire(content) ?: break
            val eol = if (nl < 0) "" else if (crlf) "\r\n" else "\n"
            headers += Header(match.groupValues[1], match.groupValues[2], eol)
            pos = if (nl < 0) text.length else nl + 1
        }
        if (headers.isEmpty()) return ParsedMeta(emptyList(), text, text)
        return ParsedMeta(headers, notesOf(headers, text.substring(pos)), text.substring(pos))
    }

    /** Standard form: headers, one blank line, notes. Use [ParsedMeta.withNotes] to keep exact formatting. */
    fun compose(headers: List<Pair<String, String>>, notes: String, eol: String = "\n"): String {
        val head = headers.joinToString(eol) { (k, v) -> "$k: $v" }
        return when {
            headers.isEmpty() -> notes
            notes.isEmpty() -> head
            else -> head + eol + eol + notes
        }
    }

    fun compose(meta: ParsedMeta): String = meta.toText()

    private fun notesOf(headers: List<Header>, rest: String): String {
        if (headers.last().eol.isEmpty()) return ""
        return when {
            rest.startsWith("\r\n") -> rest.substring(2)
            rest.startsWith("\n") -> rest.substring(1)
            else -> rest
        }
    }

    data class Header(val key: String, val value: String, val eol: String)

    class ParsedMeta internal constructor(
        private val headerLines: List<Header>,
        /** Everything after the header block's blank separator line (or the whole text when there are no headers). */
        val notes: String,
        private val rest: String
    ) {
        /** Header pairs in original order, unknown keys included. */
        val headers: List<Pair<String, String>> get() = headerLines.map { it.key to it.value }

        val hasHeaders: Boolean get() = headerLines.isNotEmpty()

        /** First value for [key] (exact case), trimmed. */
        operator fun get(key: String): String? =
            headerLines.firstOrNull { it.key == key }?.value?.trim()

        fun toText(): String = headerLines.joinToString("") { it.key + ": " + it.value + it.eol } + rest

        /** New text with [newNotes] and every header kept as is. Unchanged notes return the original text. */
        fun withNotes(newNotes: String): String {
            if (newNotes == notes) return toText()
            if (headerLines.isEmpty()) return newNotes
            val eol = headerLines.first().eol.ifEmpty { "\n" }
            return compose(headers, newNotes, eol)
        }

        /**
         * New text with the header lines replaced by [newHeaders] and the notes by [newNotes].
         * Unchanged headers and notes return the original text. When only headers change, the
         * separator and the notes after them are kept byte for byte. Removing every header leaves
         * the notes alone.
         */
        fun withHeaders(newHeaders: List<Pair<String, String>>, newNotes: String = notes): String {
            if (newHeaders == headers) return withNotes(newNotes)
            if (newHeaders.isEmpty()) return newNotes
            if (headerLines.isEmpty()) return compose(newHeaders, newNotes)
            val eol = headerLines.first().eol.ifEmpty { "\n" }
            if (newNotes != notes) return compose(newHeaders, newNotes, eol)
            val lastEol = headerLines.last().eol
            val head = newHeaders.withIndex().joinToString("") { (i, kv) ->
                kv.first + ": " + kv.second + (if (i == newHeaders.lastIndex) lastEol else eol)
            }
            return head + rest
        }
    }
}
