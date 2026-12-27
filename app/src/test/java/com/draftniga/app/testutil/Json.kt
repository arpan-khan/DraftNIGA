package com.draftniga.app.testutil





class JsonParser(private val s: String) {
    private var i = 0

    fun parse(): Any? {
        ws()
        val v = value()
        ws()
        return v
    }

    private fun ws() {
        while (i < s.length && s[i].isWhitespace()) i++
    }

    private fun value(): Any? {
        ws()
        if (i >= s.length) error("unexpected end of JSON")
        return when (s[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> str()
            't' -> {
                expect("true")
                true
            }
            'f' -> {
                expect("false")
                false
            }
            'n' -> {
                expect("null")
                null
            }
            else -> num()
        }
    }

    private fun expect(lit: String) {
        if (!s.startsWith(lit, i)) error("bad literal at $i")
        i += lit.length
    }

    private fun obj(): Map<String, Any?> {
        i++
        val m = LinkedHashMap<String, Any?>()
        ws()
        if (s[i] == '}') {
            i++
            return m
        }
        while (true) {
            ws()
            val k = str()
            ws()
            if (s[i] != ':') error("expected ':' at $i")
            i++
            m[k] = value()
            ws()
            when (s[i]) {
                ',' -> i++
                '}' -> {
                    i++
                    return m
                }
                else -> error("bad object at $i")
            }
        }
    }

    private fun arr(): List<Any?> {
        i++
        val a = ArrayList<Any?>()
        ws()
        if (s[i] == ']') {
            i++
            return a
        }
        while (true) {
            a.add(value())
            ws()
            when (s[i]) {
                ',' -> i++
                ']' -> {
                    i++
                    return a
                }
                else -> error("bad array at $i")
            }
        }
    }

    private fun str(): String {
        if (s[i] != '"') error("expected string at $i")
        i++
        val start = i
        while (i < s.length) {
            val c = s[i]
            if (c == '"') {
                val out = s.substring(start, i)
                i++
                return out
            }
            if (c == '\\') break
            i++
        }
        if (i >= s.length) error("unterminated string")
        val sb = StringBuilder(s.substring(start, i))
        while (i < s.length) {
            val c = s[i++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    val e = s[i++]
                    when (e) {
                        '"', '\\', '/' -> sb.append(e)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = s.substring(i, i + 4)
                            i += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> error("bad escape \\$e")
                    }
                }
                else -> sb.append(c)
            }
        }
        error("unterminated string")
    }

    private fun num(): Double {
        val start = i
        if (s[i] == '-') i++
        while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
        return s.substring(start, i).toDouble()
    }
}
