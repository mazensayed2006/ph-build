package com.devicehealth.app.crypto

/*
 * OURS. Just enough JSON to talk to the worker's key routes, and no more.
 *
 * The app cannot use `org.json` here for the same reason `Recovery` cannot: the JVM harness runs this
 * code exactly as the phone does, and `org.json` on the runner is a stub. The project has hand-written
 * JSON in two other places for the same reason; this is the third, and it is the smallest one that can
 * read the shapes `/v1/keys` answers.
 *
 * It reads: objects, arrays, strings (with the six standard escapes and \uXXXX), numbers, true, false
 * and null. It does not build objects - the caller writes the three request bodies it needs by hand,
 * which is what `RecoveryHttpServer` does too, and it is why a field can never be silently dropped.
 */
object PhJson {

    fun parse(text: String): Any? {
        val reader = Reader(text)
        reader.skipSpace()
        val value = reader.value()
        reader.skipSpace()
        require(reader.done()) { "trailing bytes after the JSON value" }
        return value
    }

    /** The string at [key] in an object, or null when it is absent, null or not an object. */
    fun string(node: Any?, key: String): String? {
        val map = node as? Map<*, *> ?: return null
        val value = map[key] ?: return null
        return value as? String
    }

    fun long(node: Any?, key: String): Long? {
        val map = node as? Map<*, *> ?: return null
        val value = map[key] ?: return null
        if (value is Long) return value
        if (value is Double) return value.toLong()
        if (value is String) return value.toLongOrNull()
        return null
    }

    fun array(node: Any?, key: String): List<Any?> {
        val map = node as? Map<*, *> ?: return emptyList()
        val value = map[key] as? List<*> ?: return emptyList()
        return value
    }

    fun quote(text: String): String {
        val out = StringBuilder(text.length + 2)
        out.append('"')
        for (c in text) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append(String.format("\\u%04x", c.code)) else out.append(c)
            }
        }
        out.append('"')
        return out.toString()
    }

    private class Reader(private val text: String) {
        private var at = 0

        fun done(): Boolean = at >= text.length

        fun skipSpace() {
            while (at < text.length && text[at].isWhitespace()) at++
        }

        fun value(): Any? {
            skipSpace()
            require(at < text.length) { "unexpected end of JSON" }
            return when (val c = text[at]) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> stringValue()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) numberValue() else throw IllegalArgumentException("unexpected '$c' at $at")
            }
        }

        private fun objectValue(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipSpace()
            if (peek() == '}') {
                at++
                return out
            }
            while (true) {
                skipSpace()
                val key = stringValue()
                skipSpace()
                expect(':')
                out[key] = value()
                skipSpace()
                when (peek()) {
                    ',' -> at++
                    '}' -> { at++; return out }
                    else -> throw IllegalArgumentException("expected ',' or '}' at $at")
                }
            }
        }

        private fun arrayValue(): List<Any?> {
            expect('[')
            val out = ArrayList<Any?>()
            skipSpace()
            if (peek() == ']') {
                at++
                return out
            }
            while (true) {
                out.add(value())
                skipSpace()
                when (peek()) {
                    ',' -> at++
                    ']' -> { at++; return out }
                    else -> throw IllegalArgumentException("expected ',' or ']' at $at")
                }
            }
        }

        private fun stringValue(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                require(at < text.length) { "unterminated string" }
                val c = text[at++]
                when {
                    c == '"' -> return out.toString()
                    c == '\\' -> {
                        require(at < text.length) { "unterminated escape" }
                        when (val e = text[at++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000c')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                require(at + 4 <= text.length) { "short \\u escape" }
                                out.append(text.substring(at, at + 4).toInt(16).toChar())
                                at += 4
                            }
                            else -> throw IllegalArgumentException("unknown escape \\$e")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun numberValue(): Any {
            val from = at
            if (peek() == '-') at++
            while (at < text.length && text[at].isDigit()) at++
            var fractional = false
            if (at < text.length && text[at] == '.') {
                fractional = true
                at++
                while (at < text.length && text[at].isDigit()) at++
            }
            if (at < text.length && (text[at] == 'e' || text[at] == 'E')) {
                fractional = true
                at++
                if (at < text.length && (text[at] == '+' || text[at] == '-')) at++
                while (at < text.length && text[at].isDigit()) at++
            }
            val raw = text.substring(from, at)
            return if (fractional) raw.toDouble() else (raw.toLongOrNull() ?: raw.toDouble())
        }

        private fun literal(word: String, value: Any?): Any? {
            require(text.startsWith(word, at)) { "expected $word at $at" }
            at += word.length
            return value
        }

        private fun peek(): Char {
            require(at < text.length) { "unexpected end of JSON" }
            return text[at]
        }

        private fun expect(c: Char) {
            require(peek() == c) { "expected '$c' at $at" }
            at++
        }
    }
}
