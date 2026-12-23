package com.myplayer.music.core

import com.myplayer.music.data.Track
import java.text.Normalizer

data class SearchClause(
    val field: String?,
    val words: List<String>,
    val phrase: Boolean,
    val exclude: Boolean,
)

/** The desktop-compatible in-memory search syntax and scoring. */
object Search {
    private val tokenRegex = Regex(
        "-?(?:(?:track|title|song|artist|album|genre|year|composer|lyrics):)?-?(?:\"[^\"]*\"|'[^']*'|[^\\s]+)",
        RegexOption.IGNORE_CASE,
    )
    private val prefixRegex = Regex("^(track|title|song|artist|album|genre|year|composer|lyrics):", RegexOption.IGNORE_CASE)
    private val wordRegex = Regex("[\\p{L}\\p{N}]+")
    private val marksRegex = Regex("\\p{M}+")

    private data class Field(val kind: String, val words: List<String>, val normalized: String, val weight: Double)

    private val fieldAliases = mapOf(
        "track" to "track", "title" to "track", "song" to "track",
        "artist" to "artist", "album" to "album", "genre" to "genre",
        "year" to "year", "composer" to "composer", "lyrics" to "lyrics",
    )

    fun normalize(value: String?): List<String> {
        if (value.isNullOrEmpty()) return emptyList()
        val normalized = Normalizer.normalize(value, Normalizer.Form.NFKD)
        val stripped = marksRegex.replace(normalized, "").lowercase()
        return wordRegex.findAll(stripped).map { it.value }.toList()
    }

    fun parse(value: String): List<SearchClause> {
        val clauses = mutableListOf<SearchClause>()
        for (match in tokenRegex.findAll(value)) {
            var raw = match.value
            var exclude = raw.startsWith("-")
            if (exclude) raw = raw.substring(1)
            var field: String? = null
            val prefix = prefixRegex.find(raw)
            if (prefix != null) {
                val name = prefix.groupValues[1].lowercase()
                field = fieldAliases[name]
                raw = raw.substring(prefix.value.length)
            }
            if (raw.startsWith("-")) {
                exclude = true
                raw = raw.substring(1)
            }
            val phrase = (raw.startsWith("\"") && raw.endsWith("\"") && raw.length >= 2) ||
                (raw.startsWith("'") && raw.endsWith("'") && raw.length >= 2)
            val text = if (phrase) raw.substring(1, raw.length - 1) else raw
            val words = normalize(text)
            if (words.isNotEmpty()) clauses.add(SearchClause(field, words, phrase, exclude))
        }
        return clauses
    }

    fun damerauDistance(left: IntArray, right: IntArray, limit: Int): Int {
        if (kotlin.math.abs(left.size - right.size) > limit) return Int.MAX_VALUE
        val rows = Array(left.size + 1) { IntArray(right.size + 1) }
        for (i in 0..left.size) rows[i][0] = i
        for (j in 0..right.size) rows[0][j] = j
        for (i in 1..left.size) {
            for (j in 1..right.size) {
                var cost = minOf(
                    rows[i - 1][j] + 1,
                    rows[i][j - 1] + 1,
                    rows[i - 1][j - 1] + if (left[i - 1] == right[j - 1]) 0 else 1,
                )
                if (i > 1 && j > 1 && left[i - 1] == right[j - 2] && left[i - 2] == right[j - 1]) {
                    cost = minOf(cost, rows[i - 2][j - 2] + 1)
                }
                rows[i][j] = cost
            }
        }
        return rows[left.size][right.size]
    }

    private fun damerauDistance(left: String, right: String, limit: Int): Int =
        damerauDistance(left.codePoints().toArray(), right.codePoints().toArray(), limit)

    private fun searchTermScore(queryWord: String, fields: List<Field>): Double {
        var best = Double.POSITIVE_INFINITY
        for (field in fields) {
            if (field.words.isEmpty()) continue
            if (queryWord in field.words) best = minOf(best, field.weight)
            else if (field.words.any { it.startsWith(queryWord) }) best = minOf(best, 3.0 + field.weight)
            else if (queryWord.length >= 3 && field.words.any { it.contains(queryWord) }) best = minOf(best, 9.0 + field.weight)
            val maxDistance = if (queryWord.length >= 8) 2 else if (queryWord.length >= 4) 1 else 0
            if (maxDistance > 0) {
                for (word in field.words) {
                    if (kotlin.math.abs(word.length - queryWord.length) > maxDistance) continue
                    val distance = damerauDistance(queryWord, word, maxDistance)
                    if (distance <= maxDistance) {
                        best = minOf(best, 28.0 + distance * 12.0 + field.weight)
                    }
                }
            }
        }
        return best
    }

    private fun fieldsFor(track: Track, field: String?): List<Field> {
        val title = track.title.ifBlank { track.filename.substringBeforeLast('.') }
        val raw = listOf(
            Triple(title, 0.0, "track"),
            Triple(track.filename, 2.0, "track"),
            Triple(track.artist, 4.0, "artist"),
            Triple(track.album, 6.0, "album"),
            Triple(track.composer, 9.0, "composer"),
            Triple(track.genre, 11.0, "genre"),
            Triple(track.year?.toString() ?: "", 7.0, "year"),
            Triple("", 20.0, "lyrics"),
        )
        return raw.map { (text, weight, kind) ->
            val words = normalize(text)
            Field(kind, words, words.joinToString(" "), weight)
        }.filter { field == null || it.kind == field }
    }

    fun scoreClause(track: Track, clause: SearchClause): Double {
        val fields = fieldsFor(track, clause.field)
        if (fields.isEmpty()) return Double.POSITIVE_INFINITY
        if (clause.phrase) {
            val phrase = clause.words.joinToString(" ")
            for (field in fields) {
                if (field.normalized.contains(phrase)) return field.weight - 8.0
            }
        }
        var sum = 0.0
        for (word in clause.words) {
            val term = searchTermScore(word, fields)
            if (!term.isFinite() || !sum.isFinite()) return Double.POSITIVE_INFINITY
            sum += term
        }
        return sum
    }

    /** Lower is better; Double.POSITIVE_INFINITY means no match. */
    fun scoreTrack(track: Track, clauses: List<SearchClause>): Double {
        var score = 0.0
        for (clause in clauses) {
            val clauseScore = scoreClause(track, clause)
            if (clause.exclude) {
                if (clauseScore.isFinite()) return Double.POSITIVE_INFINITY
                continue
            }
            if (!clauseScore.isFinite()) return Double.POSITIVE_INFINITY
            score += clauseScore
        }
        return score
    }
}
