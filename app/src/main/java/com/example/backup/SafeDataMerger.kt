package com.example.backup

/**
 * Strict, dependency-free RFC 8259 JSON parser and deterministic pretty-printer.
 * Works identically on Android runtime and pure-JVM unit tests (no org.json stubs).
 */
object PureJsonCodec {

    fun parse(raw: String): Result<Any> {
        val text = raw.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("JSON payload is empty."))
        }
        return try {
            val parser = Parser(text)
            val value = parser.parseValue()
            parser.skipWhitespace()
            if (!parser.isEof()) {
                return Result.failure(IllegalArgumentException("Corrupted JSON: unexpected trailing content at index ${parser.pos}."))
            }
            when (value) {
                is Map<*, *>, is List<*> -> Result.success(value)
                else -> Result.failure(IllegalArgumentException("Top-level JSON must be an object {} or array []."))
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid JSON syntax: ${e.message ?: "corrupted payload"}"))
        }
    }

    fun formatPretty(value: Any?, indent: Int = 0): String {
        val pad = "  ".repeat(indent)
        val innerPad = "  ".repeat(indent + 1)
        return when (value) {
            null -> "null"
            is Boolean -> value.toString()
            is Number -> formatNumber(value)
            is String -> quoteString(value)
            is Map<*, *> -> {
                if (value.isEmpty()) "{}"
                else buildString {
                    append("{\n")
                    val entries = value.entries.toList()
                    entries.forEachIndexed { idx, (k, v) ->
                        append(innerPad)
                        append(quoteString(k?.toString().orEmpty()))
                        append(": ")
                        append(formatPretty(v, indent + 1))
                        if (idx < entries.lastIndex) append(',')
                        append('\n')
                    }
                    append(pad).append('}')
                }
            }
            is List<*> -> {
                if (value.isEmpty()) "[]"
                else buildString {
                    append("[\n")
                    value.forEachIndexed { idx, item ->
                        append(innerPad)
                        append(formatPretty(item, indent + 1))
                        if (idx < value.lastIndex) append(',')
                        append('\n')
                    }
                    append(pad).append(']')
                }
            }
            else -> quoteString(value.toString())
        }
    }

    private fun formatNumber(n: Number): String {
        return when (n) {
            is Double -> {
                if (n.isNaN() || n.isInfinite()) "null"
                else if (n == Math.rint(n) && Math.abs(n) < 1e15) n.toLong().toString()
                else n.toString()
            }
            is Float -> {
                if (n.isNaN() || n.isInfinite()) "null"
                else n.toString()
            }
            else -> n.toString()
        }
    }

    private fun quoteString(s: String): String = buildString(s.length + 2) {
        append('"')
        for (ch in s) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch.code < 0x20) append("\\u%04x".format(ch.code))
                    else append(ch)
                }
            }
        }
        append('"')
    }

    private class Parser(private val src: String) {
        var pos = 0

        fun isEof(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (isEof()) throw IllegalArgumentException("Unexpected end of JSON input.")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expectLiteral("true", true)
                'f' -> expectLiteral("false", false)
                'n' -> expectLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at index $pos.")
            }
        }

        private fun parseObject(): LinkedHashMap<String, Any?> {
            expectChar('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (!isEof() && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (isEof() || src[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at index $pos.")
                }
                val key = parseString()
                skipWhitespace()
                expectChar(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (isEof()) throw IllegalArgumentException("Unterminated JSON object.")
                when (src[pos]) {
                    ',' -> {
                        pos++
                        skipWhitespace()
                        if (!isEof() && src[pos] == '}') {
                            throw IllegalArgumentException("Trailing comma in JSON object at index $pos.")
                        }
                    }
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos.")
                }
            }
        }

        private fun parseArray(): ArrayList<Any?> {
            expectChar('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (!isEof() && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                val value = parseValue()
                list.add(value)
                skipWhitespace()
                if (isEof()) throw IllegalArgumentException("Unterminated JSON array.")
                when (src[pos]) {
                    ',' -> {
                        pos++
                        skipWhitespace()
                        if (!isEof() && src[pos] == ']') {
                            throw IllegalArgumentException("Trailing comma in JSON array at index $pos.")
                        }
                    }
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos.")
                }
            }
        }

        private fun parseString(): String {
            expectChar('"')
            val out = StringBuilder()
            while (!isEof()) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (isEof()) throw IllegalArgumentException("Unterminated escape sequence.")
                        val esc = src[pos++]
                        when (esc) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape.")
                                val hex = src.substring(pos, pos + 4)
                                out.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'.")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) throw IllegalArgumentException("Unescaped control character in string.")
                        out.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string.")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            if (isEof() || !src[pos].isDigit()) throw IllegalArgumentException("Invalid number at index $start.")
            if (src[pos] == '0') {
                pos++
            } else {
                while (!isEof() && src[pos].isDigit()) pos++
            }
            var isFloat = false
            if (!isEof() && src[pos] == '.') {
                isFloat = true
                pos++
                if (isEof() || !src[pos].isDigit()) throw IllegalArgumentException("Invalid decimal fraction at index $pos.")
                while (!isEof() && src[pos].isDigit()) pos++
            }
            if (!isEof() && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (!isEof() && (src[pos] == '+' || src[pos] == '-')) pos++
                if (isEof() || !src[pos].isDigit()) throw IllegalArgumentException("Invalid exponent at index $pos.")
                while (!isEof() && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) {
                token.toDouble()
            } else {
                token.toLongOrNull() ?: token.toDouble()
            }
        }

        private fun expectChar(expected: Char) {
            if (isEof() || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at index $pos.")
            }
            pos++
        }

        private fun expectLiteral(literal: String, value: Any?): Any? {
            if (!src.startsWith(literal, pos)) {
                throw IllegalArgumentException("Expected '$literal' at index $pos.")
            }
            pos += literal.length
            return value
        }
    }
}

/**
 * Deterministic, pure-JVM JSON safe-merging & validation engine.
 * - Always defaults to `overwriteExistingRecords = false`.
 * - Detects duplicates using unique identifier / primary key fields.
 * - Never drops, overwrites, or corrupts existing records or fields.
 * - Validates input JSON before merging and output JSON after merging.
 */
object SafeDataMerger {

    fun validateJsonStructure(rawJson: String): Result<Any> = PureJsonCodec.parse(rawJson)

    fun countRecords(json: Any): Int = when (json) {
        is List<*> -> json.size
        is Map<*, *> -> {
            var listCount = 0
            var hasList = false
            json.values.forEach { v ->
                if (v is List<*>) {
                    hasList = true
                    listCount += v.size
                }
            }
            if (hasList) listCount else json.size
        }
        else -> 0
    }

    fun safeMerge(
        existingJsonText: String,
        incomingJsonText: String,
        options: SafeMergeOptions = SafeMergeOptions(overwriteExistingRecords = false)
    ): SafeMergeResult {
        val existingParsed = validateJsonStructure(existingJsonText).getOrElse { err ->
            return SafeMergeResult(
                success = false,
                mergedJson = existingJsonText,
                existingRecordCount = 0,
                incomingRecordCount = 0,
                addedCount = 0,
                preservedCount = 0,
                duplicateSkippedCount = 0,
                explicitlyUpdatedCount = 0,
                validationErrors = listOf("Existing data validation failed: ${err.message}"),
                summary = "Cancelled: existing data is invalid."
            )
        }
        val incomingParsed = validateJsonStructure(incomingJsonText).getOrElse { err ->
            return SafeMergeResult(
                success = false,
                mergedJson = existingJsonText,
                existingRecordCount = countRecords(existingParsed),
                incomingRecordCount = 0,
                addedCount = 0,
                preservedCount = countRecords(existingParsed),
                duplicateSkippedCount = 0,
                explicitlyUpdatedCount = 0,
                validationErrors = listOf("Incoming data validation failed: ${err.message}"),
                summary = "Cancelled: incoming file is corrupted or invalid JSON."
            )
        }

        val existingIsList = existingParsed is List<*>
        val incomingIsList = incomingParsed is List<*>
        if (existingIsList != incomingIsList) {
            return SafeMergeResult(
                success = false,
                mergedJson = existingJsonText,
                existingRecordCount = countRecords(existingParsed),
                incomingRecordCount = countRecords(incomingParsed),
                addedCount = 0,
                preservedCount = countRecords(existingParsed),
                duplicateSkippedCount = 0,
                explicitlyUpdatedCount = 0,
                validationErrors = listOf("Structure mismatch: cannot safely merge JSON array into JSON object or vice versa."),
                summary = "Cancelled: JSON structure mismatch."
            )
        }

        val stats = MergeStats()
        @Suppress("UNCHECKED_CAST")
        val mergedValue: Any = if (existingParsed is List<*> && incomingParsed is List<*>) {
            mergeArrays(existingParsed, incomingParsed, options, stats)
        } else {
            mergeObjects(
                existingParsed as Map<String, Any?>,
                incomingParsed as Map<String, Any?>,
                options,
                stats,
                isTopLevel = true
            )
        }

        val serialized = PureJsonCodec.formatPretty(mergedValue)
        val postCheck = validateJsonStructure(serialized)
        if (postCheck.isFailure) {
            return SafeMergeResult(
                success = false,
                mergedJson = existingJsonText,
                existingRecordCount = countRecords(existingParsed),
                incomingRecordCount = countRecords(incomingParsed),
                addedCount = 0,
                preservedCount = countRecords(existingParsed),
                duplicateSkippedCount = 0,
                explicitlyUpdatedCount = 0,
                validationErrors = listOf("Post-merge validation failed: ${postCheck.exceptionOrNull()?.message}"),
                summary = "Cancelled: post-merge validation failed; original retained."
            )
        }

        val existingCount = countRecords(existingParsed)
        val mergedCount = countRecords(postCheck.getOrThrow())
        if (mergedCount < existingCount) {
            return SafeMergeResult(
                success = false,
                mergedJson = existingJsonText,
                existingRecordCount = existingCount,
                incomingRecordCount = countRecords(incomingParsed),
                addedCount = 0,
                preservedCount = existingCount,
                duplicateSkippedCount = 0,
                explicitlyUpdatedCount = 0,
                validationErrors = listOf("Safety invariant violated: merged record count ($mergedCount) < existing ($existingCount)."),
                summary = "Cancelled: data loss guard triggered; original retained."
            )
        }

        return SafeMergeResult(
            success = true,
            mergedJson = serialized,
            existingRecordCount = existingCount,
            incomingRecordCount = countRecords(incomingParsed),
            addedCount = stats.added,
            preservedCount = existingCount - stats.updated,
            duplicateSkippedCount = stats.duplicatesSkipped,
            explicitlyUpdatedCount = stats.updated,
            validationErrors = emptyList(),
            summary = "Merged safely (overwriteExistingRecords=${options.overwriteExistingRecords}): " +
                "+${stats.added} added, ${stats.duplicatesSkipped} duplicate(s) skipped, " +
                "${existingCount - stats.updated} existing preserved."
        )
    }

    private class MergeStats {
        var added = 0
        var duplicatesSkipped = 0
        var updated = 0
    }

    @Suppress("UNCHECKED_CAST")
    private fun mergeObjects(
        existing: Map<String, Any?>,
        incoming: Map<String, Any?>,
        options: SafeMergeOptions,
        stats: MergeStats,
        isTopLevel: Boolean
    ): LinkedHashMap<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        existing.forEach { (k, v) -> result[k] = deepCopy(v) }

        incoming.forEach { (key, incomingVal) ->
            if (!result.containsKey(key) || result[key] == null) {
                result[key] = deepCopy(incomingVal)
                if (incomingVal is List<*>) {
                    stats.added += incomingVal.size
                } else {
                    stats.added += 1
                }
            } else {
                val existingVal = result[key]
                when {
                    existingVal is List<*> && incomingVal is List<*> -> {
                        result[key] = mergeArrays(existingVal, incomingVal, options, stats)
                    }
                    existingVal is Map<*, *> && incomingVal is Map<*, *> -> {
                        result[key] = mergeObjects(
                            existingVal as Map<String, Any?>,
                            incomingVal as Map<String, Any?>,
                            options,
                            stats,
                            isTopLevel = false
                        )
                    }
                    else -> {
                        if (existingVal?.toString() == incomingVal?.toString()) {
                            stats.duplicatesSkipped += 1
                        } else if (options.overwriteExistingRecords && isTopLevel && key in options.allowAuthorizedOverwriteKeys) {
                            result[key] = deepCopy(incomingVal)
                            stats.updated += 1
                        } else {
                            // Strictly preserve existing value when overwriteExistingRecords == false
                            stats.duplicatesSkipped += 1
                        }
                    }
                }
            }
        }
        return result
    }

    @Suppress("UNCHECKED_CAST")
    private fun mergeArrays(
        existing: List<Any?>,
        incoming: List<Any?>,
        options: SafeMergeOptions,
        stats: MergeStats
    ): ArrayList<Any?> {
        val result = ArrayList<Any?>()
        val indexByKey = LinkedHashMap<String, Int>()
        val primitiveSeen = LinkedHashSet<String>()

        existing.forEachIndexed { idx, rawItem ->
            val item = deepCopy(rawItem)
            result.add(item)
            if (item is Map<*, *>) {
                val key = extractRecordKey(item as Map<String, Any?>, options.primaryKeyCandidates)
                indexByKey[key] = idx
            } else {
                primitiveSeen.add(canonicalPrimitiveKey(item))
            }
        }

        incoming.forEach { rawItem ->
            val item = deepCopy(rawItem)
            if (item is Map<*, *>) {
                val mapItem = item as Map<String, Any?>
                val key = extractRecordKey(mapItem, options.primaryKeyCandidates)
                val existingIdx = indexByKey[key]
                if (existingIdx == null) {
                    indexByKey[key] = result.size
                    result.add(mapItem)
                    stats.added += 1
                } else if (options.overwriteExistingRecords && options.allowAuthorizedOverwriteKeys.isNotEmpty()) {
                    val existingObj = result[existingIdx] as? MutableMap<String, Any?>
                    if (existingObj != null) {
                        var changed = false
                        mapItem.forEach { (field, value) ->
                            if (field in options.allowAuthorizedOverwriteKeys) {
                                existingObj[field] = deepCopy(value)
                                changed = true
                            }
                        }
                        if (changed) stats.updated += 1 else stats.duplicatesSkipped += 1
                    } else {
                        stats.duplicatesSkipped += 1
                    }
                } else {
                    stats.duplicatesSkipped += 1
                }
            } else {
                val primKey = canonicalPrimitiveKey(item)
                if (primitiveSeen.add(primKey)) {
                    result.add(item)
                    stats.added += 1
                } else {
                    stats.duplicatesSkipped += 1
                }
            }
        }
        return result
    }

    private fun extractRecordKey(obj: Map<String, Any?>, candidates: List<String>): String {
        for (candidate in candidates) {
            val value = obj[candidate]
            if (value != null) {
                val s = value.toString().trim()
                if (s.isNotEmpty()) {
                    return "pk:$candidate=${s.lowercase()}"
                }
            }
        }
        val sorted = obj.keys.sorted()
        val canonical = sorted.joinToString(",", prefix = "{", postfix = "}") { k -> "$k=${obj[k]}" }
        return "hash:$canonical"
    }

    private fun canonicalPrimitiveKey(value: Any?): String = "${value?.javaClass?.simpleName}:${value?.toString()}"

    @Suppress("UNCHECKED_CAST")
    private fun deepCopy(value: Any?): Any? = when (value) {
        is Map<*, *> -> {
            val copy = LinkedHashMap<String, Any?>()
            (value as Map<String, Any?>).forEach { (k, v) -> copy[k] = deepCopy(v) }
            copy
        }
        is List<*> -> {
            val copy = ArrayList<Any?>(value.size)
            value.forEach { copy.add(deepCopy(it)) }
            copy
        }
        else -> value
    }
}
