package com.mitu.akash.engine

/**
 * Tiny dependency-free JSON reader. Supports the subset needed by Akash:
 * objects, arrays, strings (with escapes), numbers, booleans and null.
 * Deliberately avoids org.json so JVM unit tests need no Android stubs.
 */
object JsonLite {
    fun parse(text: String): Any? {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        require(parser.atEnd()) { "Unexpected trailing content at ${parser.position()}" }
        return value
    }

    @Suppress("UNCHECKED_CAST")
    fun objectOf(value: Any?): Map<String, Any?> = value as? Map<String, Any?> ?: emptyMap()

    @Suppress("UNCHECKED_CAST")
    fun arrayOf(value: Any?): List<Any?> = value as? List<Any?> ?: emptyList()

    fun number(value: Any?): Double? = when (value) {
        is Number -> value.toDouble()
        is String -> value.toDoubleOrNull()
        else -> null
    }

    private class Parser(private val source: String) {
        private var index = 0

        fun position() = index
        fun atEnd() = index >= source.length

        fun skipWhitespace() {
            while (index < source.length && source[index].isWhitespace()) index++
        }

        private fun expect(c: Char) {
            skipWhitespace()
            require(index < source.length && source[index] == c) {
                "Expected '$c' at $index"
            }
            index++
        }

        private fun consumeLiteral(literal: String) {
            require(source.startsWith(literal, index)) { "Invalid JSON literal at $index" }
            index += literal.length
        }

        fun parseValue(): Any? {
            skipWhitespace()
            require(index < source.length) { "Unexpected end of JSON" }
            return when (source[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { consumeLiteral("true"); true }
                'f' -> { consumeLiteral("false"); false }
                'n' -> { consumeLiteral("null"); null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (index < source.length && source[index] == '}') {
                index++
                return result
            }
            while (true) {
                val key = parseString()
                expect(':')
                result[key] = parseValue()
                skipWhitespace()
                if (index >= source.length) throw IllegalArgumentException("Unterminated object")
                if (source[index] == ',') {
                    index++
                    continue
                }
                expect('}')
                return result
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (index < source.length && source[index] == ']') {
                index++
                return result
            }
            while (true) {
                result.add(parseValue())
                skipWhitespace()
                if (index >= source.length) throw IllegalArgumentException("Unterminated array")
                if (source[index] == ',') {
                    index++
                    continue
                }
                expect(']')
                return result
            }
        }

        private fun parseString(): String {
            expect('"')
            val builder = StringBuilder()
            while (index < source.length) {
                val c = source[index++]
                if (c == '"') return builder.toString()
                if (c != '\\') {
                    builder.append(c)
                    continue
                }
                require(index < source.length) { "Dangling escape at $index" }
                when (val escaped = source[index++]) {
                    '"' -> builder.append('"')
                    '\\' -> builder.append('\\')
                    '/' -> builder.append('/')
                    'b' -> builder.append('\b')
                    'f' -> builder.append('\u000C')
                    'n' -> builder.append('\n')
                    'r' -> builder.append('\r')
                    't' -> builder.append('\t')
                    'u' -> {
                        require(index + 4 <= source.length) { "Truncated unicode escape" }
                        builder.append(source.substring(index, index + 4).toInt(16).toChar())
                        index += 4
                    }
                    else -> throw IllegalArgumentException("Bad escape \\$escaped at $index")
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Double {
            val start = index
            if (index < source.length && (source[index] == '-' || source[index] == '+')) index++
            while (index < source.length && source[index].isDigit()) index++
            if (index < source.length && source[index] == '.') {
                index++
                while (index < source.length && source[index].isDigit()) index++
            }
            if (index < source.length && (source[index] == 'e' || source[index] == 'E')) {
                index++
                if (index < source.length && (source[index] == '-' || source[index] == '+')) index++
                while (index < source.length && source[index].isDigit()) index++
            }
            require(index > start) { "Invalid number at $start" }
            return source.substring(start, index).toDouble()
        }
    }
}
