package com.myplayer.music.core

import com.myplayer.music.data.KeyValueStorage
import com.myplayer.music.data.Playlist
import com.myplayer.music.data.Track
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Single-user, on-device hybrid recommender. Port of the previous
 * recommendation.js module, preserving its storage keys and scoring pipeline.
 */
class Recommender(
    private val getTracks: () -> List<Track>,
    private val getFavorites: () -> Set<String>,
    private val getPlaylists: () -> List<Playlist>,
    private val storage: KeyValueStorage,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Stat(
        var plays: Double = 0.0,
        var completed: Double = 0.0,
        var skipped: Double = 0.0,
        var listenedSeconds: Double = 0.0,
        var listenRatioTotal: Double = 0.0,
        var sessions: Double = 0.0,
        var lastPlayedAt: Double = 0.0,
        var lastSkippedAt: Double = 0.0,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("plays", plays)
            .put("completed", completed)
            .put("skipped", skipped)
            .put("listenedSeconds", listenedSeconds)
            .put("listenRatioTotal", listenRatioTotal)
            .put("sessions", sessions)
            .put("lastPlayedAt", lastPlayedAt)
            .put("lastSkippedAt", lastSkippedAt)
    }

    private data class Edge(var n: Double = 0.0, var t: Double = 0.0)
    private data class SessionEntry(val key: String, val at: Long)

    private class RawFeatures(
        val artist: List<String>,
        val album: List<String>,
        val genre: List<String>,
        val composer: List<String>,
        val title: List<String>,
        val era: List<String>,
    )

    private class Model(
        val tracks: List<Track>,
        val raw: List<RawFeatures>,
        val keys: List<String>,
        val vectors: List<Map<String, Double>>,
        val index: Map<String, Int>,
        val artists: List<String>,
        val titles: List<String>,
        val albums: List<String>,
        val coverage: List<Double>,
    )

    private class PlaylistModel(
        val membership: Map<String, Int>,
        val cf: Map<String, Map<String, Double>>,
    )

    private class TransitionModel(
        val total: Double,
        val rows: Map<String, Map<String, Double>>,
        val inbound: Map<String, Double>,
    ) {
        fun probability(source: String, target: String): Double = rows[source]?.get(target) ?: 0.0
        fun popularity(target: String): Double = if (total > 0) (inbound[target] ?: 0.0) / total else 0.0
    }

    private class Profile(
        val vector: Map<String, Double>,
        val mass: Double,
        val seeds: List<Pair<Int, Double>>,
        val confidence: Double,
    )

    private data class Behavior(
        val key: String,
        val plays: Double,
        val heard: Boolean,
        val ratio: Double,
        val skipRate: Double,
        val engagement: Double,
        val recency: Double,
        val ageDays: Double,
        val lastPlayedAt: Double,
        val favorite: Boolean,
    )

    private class Row(
        val index: Int,
        val key: String,
        val artist: String,
        val title: String,
        val album: String,
        var content: Double,
        val collaborative: Double,
        val transition: Double,
        val affinity: Double,
        val discovery: Double,
        val popularity: Double,
        val skip: Double,
        val plays: Double,
        val favorite: Boolean,
    ) {
        var score: Double = 0.0
    }

    private data class ResultCache(var key: String = "", var paths: List<String> = emptyList())

    private val statMap = LinkedHashMap<String, Stat>()
    private val transitions = HashMap<String, HashMap<String, Edge>>()
    private val recentSession = ArrayList<SessionEntry>()

    private var activePath: String? = null
    private var listenedSeconds = 0.0
    private var savedAt = 0L
    private var dataVersion = 0
    private var modelVersion = 0
    private var transitionVersion = 0

    private var lastFinishedPath: String? = null
    private var lastFinishedAt = 0L
    private var lastFinishedSkipped = false

    private var modelCache: Model? = null
    private var modelFingerprint = ""
    private var playlistCache: PlaylistModel? = null
    private var playlistFingerprint = ""
    private var transitionCache: TransitionModel? = null
    private var transitionCacheKey = ""
    private var resultCache = ResultCache()

    init {
        load()
    }

    private fun load() {
        runCatching {
            val saved = JSONObject(storage.getItem(STORAGE_KEY) ?: "{}")
            val keys = saved.keys()
            while (keys.hasNext()) {
                val pathKey = keys.next()
                if (pathKey.isEmpty()) continue
                val value = saved.optJSONObject(pathKey) ?: continue
                statMap[keyOf(pathKey)] = Stat(
                    plays = safe(value.opt("plays")),
                    completed = safe(value.opt("completed")),
                    skipped = safe(value.opt("skipped")),
                    listenedSeconds = safe(value.opt("listenedSeconds")),
                    listenRatioTotal = safe(value.opt("listenRatioTotal")),
                    sessions = safe(value.opt("sessions")),
                    lastPlayedAt = safe(value.opt("lastPlayedAt")),
                    lastSkippedAt = safe(value.opt("lastSkippedAt")),
                )
            }
        }
        runCatching {
            val saved = JSONArray(storage.getItem(TRANSITION_KEY) ?: "[]")
            for (i in 0 until saved.length()) {
                val row = saved.optJSONArray(i) ?: continue
                if (row.length() < 4) continue
                val from = row.optString(0, "")
                val to = row.optString(1, "")
                if (from.isEmpty() || to.isEmpty() || from == to) continue
                addEdge(keyOf(from), keyOf(to), max(0.0, safe(row.opt(2))), safe(row.opt(3)), bump = false)
            }
        }
    }

    private fun statOf(key: String): Stat = statMap.getOrPut(key) { Stat() }

    private fun addEdge(from: String, to: String, count: Double = 1.0, at: Double = clock().toDouble(), bump: Boolean = true) {
        if (from.isEmpty() || to.isEmpty() || from == to || !(count > 0)) return
        val map = transitions.getOrPut(from) { HashMap() }
        val edge = map.getOrPut(to) { Edge() }
        edge.n += count
        edge.t = max(edge.t, at)
        if (bump) transitionVersion++
    }

    private fun edgeWeight(edge: Edge, now: Long): Double {
        val age = max(0.0, now - safe(edge.t))
        return safe(edge.n) * 0.5.pow(age / (EDGE_HALF_LIFE_DAYS * DAY))
    }

    private fun trimTransitions() {
        var count = 0
        for (map in transitions.values) count += map.size
        if (count <= TRANSITION_LIMIT) return
        val now = clock()
        data class Row(val from: String, val to: String, val edge: Edge, val weight: Double)
        val rows = ArrayList<Row>(count)
        for ((from, map) in transitions) for ((to, edge) in map) rows.add(Row(from, to, edge, edgeWeight(edge, now)))
        rows.sortByDescending { it.weight }
        transitions.clear()
        for (row in rows.take(TRANSITION_LIMIT)) {
            transitions.getOrPut(row.from) { HashMap() }[row.to] = row.edge
        }
        transitionVersion++
    }

    private fun save() {
        if (statMap.size > TRACK_LIMIT) {
            val sorted = statMap.entries.sortedByDescending { safe(it.value.lastPlayedAt) }
            statMap.clear()
            for ((key, value) in sorted.take(TRACK_LIMIT)) statMap[key] = value
        }
        runCatching {
            val stats = JSONObject()
            for ((key, value) in statMap) stats.put(key, value.toJson())
            storage.setItem(STORAGE_KEY, stats.toString())
        }
        trimTransitions()
        runCatching {
            val rows = JSONArray()
            for ((from, map) in transitions) {
                for ((to, edge) in map) {
                    rows.put(
                        JSONArray()
                            .put(from)
                            .put(to)
                            .put(Math.round(edge.n * 1000.0) / 1000.0)
                            .put(Math.round(edge.t)),
                    )
                }
            }
            storage.setItem(TRANSITION_KEY, rows.toString())
        }
        savedAt = clock()
    }

    // ------------------------------------------------------------ features

    private fun artistNames(value: String?): List<String> {
        val raw = norm(value)
        if (raw.isEmpty() || UNKNOWN.matches(raw)) return emptyList()
        val names = LinkedHashSet<String>()
        names.add(raw)
        for (part in raw.split(ARTIST_SPLIT)) {
            val name = part.trim()
            if (name.length > 1 && name != raw) names.add(name)
        }
        return names.toList()
    }

    private fun genreNames(value: String?): List<String> {
        val raw = norm(value)
        if (raw.isEmpty() || UNKNOWN.matches(raw)) return emptyList()
        val names = LinkedHashSet<String>()
        for (part in raw.split(Regex("[,/;&|]+"))) {
            val phrase = part.replace(Regex("\\s+"), " ").trim()
            if (phrase.isEmpty()) continue
            names.add(phrase)
            for (word in words(phrase)) if (word.length > 2) names.add(word)
        }
        return names.toList()
    }

    private fun titleNames(value: String?): List<String> {
        val names = LinkedHashSet<String>()
        for (word in words(value)) if (word.length > 2 && word !in TITLE_NOISE) names.add(word)
        return names.toList()
    }

    private fun eraNames(year: Int?): List<String> {
        if (year == null) return emptyList()
        val value = year.toDouble()
        if (!value.isFinite() || value < 1900 || value > 2100) return emptyList()
        return listOf(((value / 10.0).let { floor(it) } * 10).toInt().toString())
    }

    private fun artistKey(track: Track): String {
        val raw = norm(track.artist)
        if (raw.isEmpty() || UNKNOWN.matches(raw)) return ""
        return raw.split(ARTIST_SPLIT).firstOrNull().orEmpty().ifEmpty { raw }
    }

    private fun titleKey(track: Track): String {
        val base = norm(track.title.ifBlank { track.filename })
        return base.replace(Regex("\\.[a-z0-9]{2,5}$"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }

    private fun rawFeatures(track: Track): RawFeatures {
        val album = norm(track.album)
        return RawFeatures(
            artist = artistNames(track.artist),
            album = if (album.isNotEmpty() && !UNKNOWN.matches(album)) listOf(album) else emptyList(),
            genre = genreNames(track.genre),
            composer = artistNames(track.composer),
            title = titleNames(track.title.ifBlank { track.filename }),
            era = eraNames(track.year),
        )
    }

    private fun featureCoverage(f: RawFeatures): Double {
        var count = 0
        if (f.artist.isNotEmpty()) count++
        if (f.album.isNotEmpty()) count++
        if (f.genre.isNotEmpty()) count++
        if (f.composer.isNotEmpty()) count++
        if (f.title.isNotEmpty()) count++
        if (f.era.isNotEmpty()) count++
        return count / 6.0
    }

    private fun dot(left: Map<String, Double>, right: Map<String, Double>): Double {
        if (left.isEmpty() || right.isEmpty()) return 0.0
        val (small, large) = if (left.size > right.size) right to left else left to right
        var sum = 0.0
        for ((key, value) in small) {
            val other = large[key] ?: continue
            sum += value * other
        }
        return sum
    }

    private fun normalise(values: DoubleArray): DoubleArray {
        if (values.isEmpty()) return values
        var minValue = Double.POSITIVE_INFINITY
        var maxValue = Double.NEGATIVE_INFINITY
        for (value in values) {
            if (value < minValue) minValue = value
            if (value > maxValue) maxValue = value
        }
        val span = maxValue - minValue
        if (!(span > 1e-9)) return DoubleArray(values.size)
        return DoubleArray(values.size) { (values[it] - minValue) / span }
    }

    private fun buildModel(tracks: List<Track>): Model {
        val raw = tracks.map { rawFeatures(it) }
        val documentFrequency = HashMap<String, Int>()
        val tokenDocs = raw.map { features ->
            val tokens = HashMap<String, Double>()
            fun add(token: String, weight: Double) {
                val current = tokens[token]
                if (current == null || weight > current) tokens[token] = weight
            }
            for (value in features.artist) add("ar:$value", FIELD_WEIGHT_ARTIST)
            for (value in features.album) add("al:$value", FIELD_WEIGHT_ALBUM)
            for (value in features.genre) add("ge:$value", FIELD_WEIGHT_GENRE * if (value.contains(' ')) 1.25 else 0.8)
            for (value in features.composer) add("co:$value", FIELD_WEIGHT_COMPOSER)
            for (value in features.title) add("ti:$value", FIELD_WEIGHT_TITLE)
            for (value in features.era) add("er:$value", FIELD_WEIGHT_ERA)
            for (token in tokens.keys) documentFrequency[token] = (documentFrequency[token] ?: 0) + 1
            tokens
        }

        val total = max(1, tracks.size)
        val logTotal = ln((total + 1).toDouble())
        val vectors = tokenDocs.map { tokens ->
            val vector = HashMap<String, Double>()
            var square = 0.0
            for ((token, base) in tokens) {
                val frequency = documentFrequency[token] ?: 0
                val idf = clamp01(0.4 + 0.6 * (ln((total + 1.0) / (frequency + 0.5)) / logTotal))
                val weight = base * max(0.35, idf)
                vector[token] = weight
                square += weight * weight
            }
            if (square > 0) {
                val scale = 1.0 / sqrt(square)
                for (token in vector.keys) vector[token] = vector.getValue(token) * scale
            }
            vector
        }

        val index = HashMap<String, Int>()
        val keys = tracks.mapIndexed { position, track ->
            val key = keyOf(track.path)
            if (key.isNotEmpty() && !index.containsKey(key)) index[key] = position
            key
        }
        val artists = tracks.map { artistKey(it) }
        val titles = tracks.map { titleKey(it) }
        val albums = tracks.map { track ->
            val album = norm(track.album)
            val artist = artistKey(track)
            if (artist.isNotEmpty() && album.isNotEmpty() && !UNKNOWN.matches(album)) "$artist|$album" else ""
        }
        return Model(
            tracks = tracks,
            raw = raw,
            keys = keys,
            vectors = vectors,
            index = index,
            artists = artists,
            titles = titles,
            albums = albums,
            coverage = raw.map { featureCoverage(it) },
        )
    }

    private fun buildPlaylistModel(model: Model): PlaylistModel {
        val membership = HashMap<String, Int>()
        val pairs = HashMap<String, HashMap<String, Int>>()
        fun addPair(from: String, to: String) {
            val map = pairs.getOrPut(from) { HashMap() }
            map[to] = (map[to] ?: 0) + 1
        }

        for (playlist in getPlaylists()) {
            val paths = ArrayList<String>()
            val seen = HashSet<String>()
            for (value in playlist.tracks) {
                val key = keyOf(value)
                if (key.isEmpty() || seen.contains(key) || !model.index.containsKey(key)) continue
                seen.add(key)
                paths.add(key)
                if (paths.size >= MAX_PLAYLIST_TRACKS) break
            }
            for (key in paths) membership[key] = (membership[key] ?: 0) + 1
            for (left in paths.indices) {
                for (right in left + 1 until paths.size) {
                    addPair(paths[left], paths[right])
                    addPair(paths[right], paths[left])
                }
            }
        }

        val cf = HashMap<String, Map<String, Double>>()
        for ((from, map) in pairs) {
            val normalised = HashMap<String, Double>()
            for ((to, count) in map) {
                val denominator = sqrt((membership[from] ?: 0).toDouble() * (membership[to] ?: 0).toDouble())
                if (denominator > 0) normalised[to] = min(1.0, count / denominator)
            }
            cf[from] = normalised
        }
        return PlaylistModel(membership, cf)
    }

    private fun buildTransitionModel(): TransitionModel {
        val now = clock()
        val rows = HashMap<String, Map<String, Double>>()
        val inbound = HashMap<String, Double>()
        var total = 0.0
        for ((from, map) in transitions) {
            val weights = ArrayList<Pair<String, Double>>()
            var sum = 0.0
            for ((to, edge) in map) {
                val weight = max(1e-4, edgeWeight(edge, now))
                weights.add(to to weight)
                sum += weight
            }
            if (sum <= 0) continue
            val row = HashMap<String, Double>()
            for ((to, weight) in weights) {
                row[to] = weight / sum
                inbound[to] = (inbound[to] ?: 0.0) + weight
                total += weight
            }
            rows[from] = row
        }
        return TransitionModel(total, rows, inbound)
    }

    private fun behaviorFor(track: Track, now: Long, favoriteSet: Set<String>): Behavior {
        val item = statMap[keyOf(track.path)]
        val plays = if (item != null) safe(item.plays) else 0.0
        val heard = item != null && (plays > 0 || safe(item.listenedSeconds) > 0)
        val sessions = if (item != null) safe(item.sessions) else 0.0
        val ratio = if (sessions > 0) clamp01(safe(item!!.listenRatioTotal) / sessions) else 0.0
        val completedRate = if (plays > 0) clamp01(safe(item!!.completed) / plays) else 0.0
        val skipRate = if (plays > 0) clamp01(safe(item!!.skipped) / plays) * min(1.0, plays / 3.0) else 0.0
        val frequency = clamp01(ln(1.0 + plays) / ln(1.0 + 12.0))
        val confidence = plays / (plays + 1.5)
        val lastPlayedAt = if (item != null) safe(item.lastPlayedAt) else 0.0
        val ageDays = if (lastPlayedAt > 0) max(0.0, (now - lastPlayedAt) / DAY) else Double.POSITIVE_INFINITY
        val recency = if (ageDays.isFinite()) 0.5.pow(ageDays / HALF_LIFE_DAYS) else 0.0
        val engagement = clamp01(
            (0.45 * ratio + 0.3 * completedRate + 0.25 * frequency) *
                (0.4 + 0.6 * confidence) *
                (0.55 + 0.45 * recency),
        )
        return Behavior(
            key = keyOf(track.path),
            plays = plays,
            heard = heard,
            ratio = ratio,
            skipRate = skipRate,
            engagement = engagement,
            recency = recency,
            ageDays = ageDays,
            lastPlayedAt = lastPlayedAt,
            favorite = track.path.isNotEmpty() && favoriteSet.contains(track.path),
        )
    }

    private fun buildProfile(model: Model, behaviors: List<Behavior>, membership: Map<String, Int>, currentIndex: Int): Profile {
        val weights = behaviors.mapIndexed { index, behavior ->
            var weight = 0.0
            if (behavior.favorite) weight += 1.15
            weight += behavior.engagement * 1.3
            if (behavior.heard) weight += 0.08
            weight += min(0.55, ln(1.0 + (membership[behavior.key] ?: 0)) * 0.28)
            weight -= behavior.skipRate * 1.1
            index to max(0.0, weight)
        }.toMutableList()
        if (currentIndex >= 0 && currentIndex < weights.size) {
            weights[currentIndex] = currentIndex to (weights[currentIndex].second + 1.5)
        }
        var boost = 0.85
        var position = recentSession.size - 1
        while (position >= 0 && boost > 0.15) {
            val index = model.index[recentSession[position].key]
            if (index != null && index < weights.size) weights[index] = index to (weights[index].second + boost)
            position--
            boost *= 0.55
        }

        val seeds = weights.filter { it.second >= 0.15 }
            .sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })
            .take(MAX_SEEDS)
        val vector = HashMap<String, Double>()
        var mass = 0.0
        for ((index, weight) in seeds) {
            mass += weight
            for ((token, value) in model.vectors[index]) {
                vector[token] = (vector[token] ?: 0.0) + value * weight
            }
        }
        var square = 0.0
        for (value in vector.values) square += value * value
        if (square > 0) {
            val scale = 1.0 / sqrt(square)
            for (token in vector.keys) vector[token] = vector.getValue(token) * scale
        }
        return Profile(vector, mass, seeds, clamp01(1.0 - exp(-mass / 3.0)))
    }

    // ------------------------------------------------------------ recommend

    fun recommend(currentIndex: Int = -1): List<String> {
        val tracks = getTracks()
        if (tracks.isEmpty()) return emptyList()

        val now = clock()
        val daySalt = now / DAY
        val currentTrack = if (currentIndex in tracks.indices) tracks[currentIndex] else null
        val currentKey = if (currentTrack != null) keyOf(currentTrack.path) else ""
        val currentArtist = if (currentTrack != null) artistKey(currentTrack) else ""
        val currentTitle = if (currentTrack != null) titleKey(currentTrack) else ""

        val libraryFingerprint = "${tracks.size}|${tracks.first().path}|${tracks.last().path}|$modelVersion"
        val playlists = getPlaylists()
        val playlistFingerprint = playlists.joinToString("|") { item ->
            val paths = item.tracks
            "${item.id}:${paths.size}:${paths.firstOrNull() ?: ""}:${paths.lastOrNull() ?: ""}"
        }
        val cacheKey = "$libraryFingerprint/$playlistFingerprint/$transitionVersion/$dataVersion/$daySalt/$currentKey"
        if (resultCache.key == cacheKey) return resultCache.paths

        var model = modelCache
        if (model == null || modelFingerprint != libraryFingerprint) {
            model = buildModel(tracks)
            modelCache = model
            modelFingerprint = libraryFingerprint
        }

        var playlist = playlistCache
        if (playlist == null || this.playlistFingerprint != playlistFingerprint) {
            playlist = buildPlaylistModel(model)
            playlistCache = playlist
            this.playlistFingerprint = playlistFingerprint
        }

        val transitionKey = "$transitionVersion/$daySalt"
        var markov = transitionCache
        if (markov == null || transitionCacheKey != transitionKey) {
            markov = buildTransitionModel()
            transitionCache = markov
            transitionCacheKey = transitionKey
        }

        val favoriteSet = getFavorites()
        val behaviors = tracks.map { behaviorFor(it, now, favoriteSet) }
        val profile = buildProfile(model, behaviors, playlist.membership, currentIndex)

        val content = DoubleArray(tracks.size)
        if (profile.vector.isNotEmpty()) {
            for (index in model.vectors.indices) content[index] = dot(profile.vector, model.vectors[index])
        }

        val transitionSources = ArrayList<String>()
        if (currentKey.isNotEmpty()) transitionSources.add(currentKey)
        var sessionPos = recentSession.size - 1
        while (sessionPos >= 0 && transitionSources.size < 4) {
            val key = recentSession[sessionPos].key
            if (key.isNotEmpty() && key != currentKey && key !in transitionSources) transitionSources.add(key)
            sessionPos--
        }
        val seedKeys = profile.seeds.take(12).map { model.keys[it.first] }.filter { it.isNotEmpty() }

        val rows = ArrayList<Row>()
        val seenTitles = HashSet<String>()
        if (currentArtist.isNotEmpty() && currentTitle.isNotEmpty()) seenTitles.add("$currentArtist|$currentTitle")

        for (index in tracks.indices) {
            val track = tracks[index]
            val key = model.keys[index]
            if (track.path.isEmpty() || key.isEmpty()) continue
            if (key == currentKey) continue
            if (model.index[key] != index) continue
            val behavior = behaviors[index]
            val artist = model.artists[index]
            val title = model.titles[index]
            if (artist.isNotEmpty() && title.isNotEmpty()) {
                val identity = "$artist|$title"
                if (seenTitles.contains(identity)) continue
                seenTitles.add(identity)
            }
            if (behavior.lastPlayedAt > 0 && now - behavior.lastPlayedAt < RECENT_REPEAT_MS && tracks.size > RESULT_LIMIT * 4) continue

            var collaborative = 0.0
            if (seedKeys.isNotEmpty() && playlist.cf.isNotEmpty()) {
                for (seedKey in seedKeys) {
                    val value = playlist.cf[seedKey]?.get(key)
                    if (value != null && value > collaborative) collaborative = value
                }
            }

            var transition = 0.0
            if (markov.total > 0) {
                var best = 0.0
                for (position in transitionSources.indices) {
                    val value = markov.probability(transitionSources[position], key) * 0.55.pow(position)
                    if (value > best) best = value
                }
                transition = best * 0.8 + markov.popularity(key) * 0.2
            }

            val discovery = (if (behavior.heard) clamp01((if (behavior.ageDays.isFinite()) behavior.ageDays else 0.0) / 45.0) else 1.0) * 0.8 +
                model.coverage[index] * 0.2
            val popularity = clamp01(
                ln(1.0 + behavior.plays + 2.0 * (playlist.membership[key] ?: 0)) / ln(1.0 + 30.0),
            )
            rows.add(
                Row(
                    index = index,
                    key = key,
                    artist = artist,
                    title = title,
                    album = model.albums[index],
                    content = content[index],
                    collaborative = collaborative,
                    transition = transition,
                    affinity = behavior.engagement,
                    discovery = discovery,
                    popularity = popularity,
                    skip = behavior.skipRate,
                    plays = behavior.plays,
                    favorite = behavior.favorite,
                ),
            )
        }

        if (rows.isEmpty()) {
            resultCache = ResultCache(cacheKey, emptyList())
            return emptyList()
        }

        val componentContent = normalise(DoubleArray(rows.size) { rows[it].content })
        val componentCollaborative = normalise(DoubleArray(rows.size) { rows[it].collaborative })
        val componentTransition = normalise(DoubleArray(rows.size) { rows[it].transition })
        val componentAffinity = normalise(DoubleArray(rows.size) { rows[it].affinity })
        val componentDiscovery = normalise(DoubleArray(rows.size) { rows[it].discovery })
        val componentPopularity = normalise(DoubleArray(rows.size) { rows[it].popularity })

        val available = mapOf(
            "content" to (profile.vector.isNotEmpty()),
            "collaborative" to playlist.cf.isNotEmpty(),
            "transition" to (markov.total > 0),
            "affinity" to behaviors.any { it.heard },
            "discovery" to true,
            "popularity" to true,
        )
        val baseWeights = linkedMapOf(
            "content" to 0.3,
            "collaborative" to 0.2,
            "transition" to 0.17,
            "affinity" to 0.2,
            "discovery" to 0.08,
            "popularity" to 0.05,
        )
        val weights = HashMap<String, Double>()
        var weightSum = 0.0
        for ((name, base) in baseWeights) {
            if (available[name] != true) {
                weights[name] = 0.0
                continue
            }
            var value = base
            val cold = 1.0 - profile.confidence
            if (name == "discovery") value *= 1.0 + 2.0 * cold
            if (name == "popularity") value *= 1.0 + 0.5 * cold
            weights[name] = value
            weightSum += value
        }
        if (weightSum <= 0) weightSum = 1.0
        for (name in weights.keys) weights[name] = weights.getValue(name) / weightSum

        rows.forEachIndexed { position, row ->
            val score = componentContent[position] * weights.getValue("content") +
                componentCollaborative[position] * weights.getValue("collaborative") +
                componentTransition[position] * weights.getValue("transition") +
                componentAffinity[position] * weights.getValue("affinity") +
                componentDiscovery[position] * weights.getValue("discovery") +
                componentPopularity[position] * weights.getValue("popularity")
            row.score = score - row.skip * 0.16 + (if (row.favorite) 0.03 else 0.0) +
                (hashString("${row.key}:$daySalt") / 4294967296.0) * 1e-4
        }
        rows.sortByDescending { it.score }

        fun similarity(left: Row, right: Row): Double {
            if (left.index == right.index) return 1.0
            var value = dot(model.vectors[left.index], model.vectors[right.index])
            if (available["collaborative"] == true) {
                value = value * 0.75 + (playlist.cf[left.key]?.get(right.key) ?: 0.0) * 0.25
            }
            return clamp01(value)
        }

        val pool = rows.take(min(rows.size, MAX_POOL))
        val artists = pool.map { it.artist }.filter { it.isNotEmpty() }.toSet()
        val artistLimit = if (artists.size >= 6) 2 else Int.MAX_VALUE
        val selected = ArrayList<Row>()
        val artistCounts = HashMap<String, Int>()
        val albums = HashSet<String>()
        val limit = min(RESULT_LIMIT, pool.size)

        while (selected.size < limit) {
            var best: Row? = null
            var bestValue = Double.NEGATIVE_INFINITY
            var fallback: Row? = null
            var fallbackValue = Double.NEGATIVE_INFINITY
            val wantsDiscovery = selected.isNotEmpty() &&
                selected.size >= limit - 1 &&
                selected.all { it.plays > 0 }

            for (row in pool) {
                if (selected.contains(row)) continue
                val artistCount = if (row.artist.isNotEmpty()) artistCounts[row.artist] ?: 0 else 0
                val blocked = artistCount >= artistLimit || (row.album.isNotEmpty() && albums.contains(row.album))
                var maxSimilarity = 0.0
                for (chosen in selected) {
                    val value = similarity(row, chosen)
                    if (value > maxSimilarity) maxSimilarity = value
                }
                val value = MMR_LAMBDA * row.score - (1.0 - MMR_LAMBDA) * maxSimilarity
                if (blocked) {
                    if (value > fallbackValue) {
                        fallbackValue = value
                        fallback = row
                    }
                } else if (value > bestValue) {
                    bestValue = value
                    best = row
                }
            }

            var chosen = best ?: fallback ?: break
            if (wantsDiscovery) {
                val lastArtist = selected.lastOrNull()?.artist
                fun allowed(row: Row): Boolean = !selected.contains(row) &&
                    row.plays == 0.0 &&
                    (row.artist.isEmpty() || (artistCounts[row.artist] ?: 0) < artistLimit) &&
                    !(row.album.isNotEmpty() && albums.contains(row.album))
                val unknown = pool.firstOrNull { allowed(it) && it.artist != lastArtist } ?: pool.firstOrNull { allowed(it) }
                if (unknown != null) chosen = unknown
            }
            selected.add(chosen)
            if (chosen.artist.isNotEmpty()) artistCounts[chosen.artist] = (artistCounts[chosen.artist] ?: 0) + 1
            if (chosen.album.isNotEmpty()) albums.add(chosen.album)
        }

        val paths = selected.map { tracks[it.index].path }.filter { it.isNotEmpty() }
        resultCache = ResultCache(cacheKey, paths)
        return paths
    }

    // ------------------------------------------------------------ feedback

    fun start(path: String) {
        val key = keyOf(path)
        if (key.isEmpty() || key == activePath) return
        val now = clock()
        if (activePath != null) finish(false, true)
        lastFinishedPath?.let { previous ->
            if (previous != key && now - lastFinishedAt <= SESSION_GAP_MS) {
                addEdge(previous, key, if (lastFinishedSkipped) 0.5 else 1.0, now.toDouble())
            }
        }
        lastFinishedPath = null
        activePath = key
        listenedSeconds = 0.0
        val item = statOf(key)
        item.plays += 1
        item.lastPlayedAt = now.toDouble()
        recentSession.add(SessionEntry(key, now))
        if (recentSession.size > 24) recentSession.removeAt(0)
        dataVersion++
        save()
    }

    fun recordProgress(path: String, elapsed: Double) {
        val current = activePath ?: return
        if (keyOf(path) != current) return
        val seconds = safe(elapsed)
        if (!(seconds > 0 && seconds <= 2.5)) return
        statOf(current).listenedSeconds += seconds
        listenedSeconds += seconds
        if (clock() - savedAt >= 20_000) save()
    }

    @JvmOverloads
    fun finish(completed: Boolean = false, skipped: Boolean = false, duration: Double = Double.NaN) {
        val key = activePath ?: return
        activePath = null
        val item = statOf(key)
        val length = safe(duration)
        val ratio = if (length > 0) clamp01(listenedSeconds / length) else if (completed) 1.0 else 0.0
        item.sessions += 1
        item.listenRatioTotal += ratio
        if (completed) item.completed += 1
        val threshold = min(30.0, max(8.0, if (length > 0) length * 0.15 else 20.0))
        val isSkip = skipped && listenedSeconds < threshold && ratio < 0.3
        if (isSkip) {
            item.skipped += 1
            item.lastSkippedAt = clock().toDouble()
        }
        lastFinishedPath = key
        lastFinishedAt = clock()
        lastFinishedSkipped = isSkip
        listenedSeconds = 0.0
        dataVersion++
        save()
    }

    fun flush() = save()

    fun prune(keepPath: (String) -> Boolean) {
        var changed = false
        for (key in statMap.keys.toList()) {
            if (!keepPath(key)) {
                statMap.remove(key)
                changed = true
            }
        }
        for ((from, map) in transitions.entries.toList()) {
            if (!keepPath(from)) {
                transitions.remove(from)
                changed = true
                continue
            }
            for (to in map.keys.toList()) {
                if (!keepPath(to)) {
                    map.remove(to)
                    changed = true
                }
            }
            if (map.isEmpty()) {
                transitions.remove(from)
                changed = true
            }
        }
        if (changed) {
            dataVersion++
            transitionVersion++
            save()
        }
    }

    fun invalidate(track: Track?) {
        modelVersion++
        dataVersion++
        playlistCache = null
        resultCache = ResultCache()
    }

    fun isTracking(path: String): Boolean = activePath != null && activePath == keyOf(path)

    companion object {
        const val STORAGE_KEY = "musicListeningStats"
        const val TRANSITION_KEY = "musicListeningTransitions"
        const val TRACK_LIMIT = 3000
        const val TRANSITION_LIMIT = 4000
        const val RESULT_LIMIT = 10
        const val MAX_SEEDS = 30
        const val MAX_POOL = 120
        const val MAX_PLAYLIST_TRACKS = 80

        private const val DAY = 86_400_000.0
        private const val HALF_LIFE_DAYS = 21.0
        private const val EDGE_HALF_LIFE_DAYS = 90.0
        private const val SESSION_GAP_MS = 30 * 60 * 1000L
        private const val RECENT_REPEAT_MS = 20 * 60 * 1000L
        private const val MMR_LAMBDA = 0.72

        private const val FIELD_WEIGHT_ARTIST = 3.0
        private const val FIELD_WEIGHT_ALBUM = 1.6
        private const val FIELD_WEIGHT_GENRE = 1.35
        private const val FIELD_WEIGHT_COMPOSER = 1.0
        private const val FIELD_WEIGHT_TITLE = 0.5
        private const val FIELD_WEIGHT_ERA = 0.7

        private val TITLE_NOISE = setOf(
            "the", "a", "an", "and", "of", "to", "in", "on", "for", "with", "feat", "ft",
            "remaster", "remastered", "version", "edit", "mix", "live", "from", "official",
            "audio", "video", "lyrics", "explicit",
        )
        private val UNKNOWN = Regex("^(unknown(\\s+(artist|album|composer|genre))?|various artists?|n/a|na|none|null|untitled)?$", RegexOption.IGNORE_CASE)
        private val ARTIST_SPLIT = Regex("\\s*(?:,|&|;|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bwith\\b)\\s*")
        private val WORD_REGEX = Regex("[\\p{L}\\p{N}]+")
        private val MARKS_REGEX = Regex("\\p{M}+")

        private fun clamp01(value: Double): Double = if (value < 0) 0.0 else if (value > 1) 1.0 else value

        private fun safe(value: Any?): Double {
            val number = when (value) {
                is Number -> value.toDouble()
                is String -> value.toDoubleOrNull() ?: return 0.0
                else -> return 0.0
            }
            return if (number.isFinite()) number else 0.0
        }

        private fun keyOf(value: String?): String = (value ?: "").lowercase(Locale.ROOT)

        private fun norm(value: String?): String {
            if (value.isNullOrEmpty()) return ""
            val normalized = Normalizer.normalize(value, Normalizer.Form.NFKD)
            return MARKS_REGEX.replace(normalized, "").lowercase(Locale.ROOT).trim()
        }

        private fun words(value: String?): List<String> =
            WORD_REGEX.findAll(norm(value)).map { it.value }.toList()

        private fun hashString(value: String): Long {
            var hash = -2128831035 // 2166136261 as a signed 32-bit int
            for (ch in value) {
                hash = hash xor ch.code
                hash *= 16777619
            }
            return hash.toLong() and 0xFFFFFFFFL
        }
    }
}
