package com.myplayer.music.data

import com.myplayer.music.core.HomeTunesCore
import org.json.JSONObject

/** Pure release-feed parsing, mirrored from the previous updates.js module. */
object UpdateFeed {
    const val DEFAULT_API = "https://api.github.com/repos/Master-112005/MyMusicMobile/releases/latest"
    const val DEFAULT_FEED = "https://github.com/Master-112005/MyMusicMobile/releases/latest/download/update.json"
    const val CACHE_WINDOW_MS = 6 * 60 * 60 * 1000L

    fun fileNameFrom(url: String?): String {
        val value = (url ?: "").substringBefore('?')
        return value.substringAfterLast('/').also { if (it == value && !value.contains('/')) it else it }
    }

    private fun trimNotes(value: Any?): String = (value?.toString() ?: "").trim()

    /** Accepts either a GitHub release object or an update.json manifest. */
    fun normalise(raw: JSONObject?): UpdateRelease? {
        if (raw == null) return null
        val tagName = raw.optString("tag_name", "")
        if (tagName.isNotEmpty()) {
            val version = HomeTunesCore.cleanVersion(tagName)
            if (version.isEmpty()) return null
            var apk: JSONObject? = null
            val assets = raw.optJSONArray("assets")
            if (assets != null) {
                for (index in 0 until assets.length()) {
                    val asset = assets.optJSONObject(index) ?: continue
                    val candidate = asset.optString("name", "").ifEmpty {
                        asset.optString("browser_download_url", "")
                    }
                    if (candidate.endsWith(".apk", ignoreCase = true)) {
                        apk = asset
                        break
                    }
                }
            }
            return UpdateRelease(
                version = version,
                tag = tagName,
                notes = trimNotes(raw.opt("body")),
                publishedAt = raw.optString("published_at", ""),
                page = raw.optString("html_url", ""),
                apkUrl = apk?.optString("browser_download_url", "") ?: "",
                apkName = apk?.optString("name", "") ?: "",
                size = apk?.optLong("size", 0L) ?: 0L,
                source = "github",
            )
        }

        val version = HomeTunesCore.cleanVersion(
            raw.optString("version", "").ifEmpty { raw.optString("tag", "") },
        )
        if (version.isEmpty()) return null
        val apkUrl = raw.optString("apkUrl", "").ifEmpty {
            raw.optString("apk_url", "").ifEmpty { raw.optString("url", "") }
        }
        val apkName = raw.optString("apkName", "").ifEmpty {
            raw.optString("apk", "").ifEmpty { fileNameFrom(apkUrl) }
        }
        return UpdateRelease(
            version = version,
            tag = raw.optString("tag", "").ifEmpty { "v$version" },
            notes = trimNotes(raw.opt("notes") ?: raw.opt("body")),
            publishedAt = raw.optString("publishedAt", "").ifEmpty { raw.optString("published_at", "") },
            page = raw.optString("page", ""),
            apkUrl = apkUrl,
            apkName = apkName,
            size = raw.optLong("size", 0L),
            source = "manifest",
        )
    }

    /** Turn GitHub-flavoured release notes into plain text for the sheet. */
    fun notesText(notes: String?): String {
        return (notes ?: "")
            .replace("\r\n", "\n")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("^\\s*[-*]\\s+", RegexOption.MULTILINE), "\u2022 ")
            .trim()
    }
}
