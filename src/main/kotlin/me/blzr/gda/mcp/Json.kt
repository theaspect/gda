package me.blzr.gda.mcp

/**
 * A small JSON reader and writer for the MCP server (D118): objects become `Map<String, Any?>` (insertion order kept),
 * arrays `List<Any?>`, numbers `Long` when integral and `Double` otherwise, plus `String`, `Boolean` and `null`.
 * Enough for JSON-RPC; no dependency.
 */
object Json {
    class ParseException(message: String) : RuntimeException(message)

    fun parse(text: String): Any? {
        val reader = Reader(text)
        reader.skipSpace()
        val value = reader.value()
        reader.skipSpace()
        if (!reader.atEnd()) throw ParseException("unexpected '${text[reader.at]}' at ${reader.at}")
        return value
    }

    fun write(value: Any?): String = buildString { write(value, this) }

    private fun write(value: Any?, out: StringBuilder) {
        when (value) {
            null -> out.append("null")
            is String -> string(value, out)
            is Boolean -> out.append(value)
            is Double, is Float -> {
                val d = (value as Number).toDouble()
                if (d.isNaN() || d.isInfinite()) out.append("null") else out.append(if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString() else d.toString())
            }
            is Number -> out.append(value.toLong())
            is Map<*, *> -> {
                out.append('{')
                value.entries.forEachIndexed { i, (k, v) ->
                    if (i > 0) out.append(',')
                    string(k.toString(), out)
                    out.append(':')
                    write(v, out)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                value.forEachIndexed { i, v ->
                    if (i > 0) out.append(',')
                    write(v, out)
                }
                out.append(']')
            }
            is Array<*> -> write(value.toList(), out)
            else -> string(value.toString(), out)
        }
    }

    private fun string(s: String, out: StringBuilder) {
        out.append('"')
        for (c in s) {
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c == '\b' -> out.append("\\b")
                c == '\u000C' -> out.append("\\f")
                c < ' ' || c == '\u2028' || c == '\u2029' -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        out.append('"')
    }

    private class Reader(val text: String) {
        var at = 0

        fun atEnd() = at >= text.length

        fun skipSpace() {
            while (!atEnd() && text[at] in " \t\r\n") at++
        }

        fun value(): Any? {
            if (atEnd()) throw ParseException("unexpected end")
            return when (val c = text[at]) {
                '{' -> obj()
                '[' -> array()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) number() else throw ParseException("unexpected '$c' at $at")
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!text.startsWith(word, at)) throw ParseException("bad literal at $at")
            at += word.length
            return value
        }

        private fun expect(c: Char) {
            if (atEnd() || text[at] != c) throw ParseException("expected '$c' at $at")
            at++
        }

        private fun obj(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipSpace()
            if (!atEnd() && text[at] == '}') { at++; return out }
            while (true) {
                skipSpace()
                val key = string()
                skipSpace()
                expect(':')
                skipSpace()
                out[key] = value()
                skipSpace()
                if (!atEnd() && text[at] == ',') { at++; continue }
                expect('}')
                return out
            }
        }

        private fun array(): List<Any?> {
            expect('[')
            val out = mutableListOf<Any?>()
            skipSpace()
            if (!atEnd() && text[at] == ']') { at++; return out }
            while (true) {
                skipSpace()
                out += value()
                skipSpace()
                if (!atEnd() && text[at] == ',') { at++; continue }
                expect(']')
                return out
            }
        }

        private fun string(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (atEnd()) throw ParseException("unterminated string")
                val c = text[at++]
                when {
                    c == '"' -> return out.toString()
                    c == '\\' -> {
                        if (atEnd()) throw ParseException("unterminated escape")
                        when (val e = text[at++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'u' -> {
                                if (at + 4 > text.length) throw ParseException("bad \\u escape at $at")
                                out.append(text.substring(at, at + 4).toIntOrNull(16)?.toChar() ?: throw ParseException("bad \\u escape at $at"))
                                at += 4
                            }
                            else -> throw ParseException("bad escape '\\$e' at $at")
                        }
                    }
                    c < ' ' -> throw ParseException("control character in string at ${at - 1}")
                    else -> out.append(c)
                }
            }
        }

        private fun number(): Number {
            val start = at
            if (text[at] == '-') at++
            while (!atEnd() && text[at].isDigit()) at++
            var integral = true
            if (!atEnd() && text[at] == '.') { integral = false; at++; while (!atEnd() && text[at].isDigit()) at++ }
            if (!atEnd() && (text[at] == 'e' || text[at] == 'E')) {
                integral = false
                at++
                if (!atEnd() && (text[at] == '+' || text[at] == '-')) at++
                while (!atEnd() && text[at].isDigit()) at++
            }
            val s = text.substring(start, at)
            if (s == "-" || s.isEmpty()) throw ParseException("bad number at $start")
            return if (integral) s.toLongOrNull() ?: s.toDouble() else s.toDouble()
        }
    }
}
