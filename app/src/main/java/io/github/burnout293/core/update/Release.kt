package io.github.burnout293.core.update

import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

@Serializable
data class ApkFile(val name: String, val address: String, val size: Long, val sha256: String?)

/** A version published on GitHub. */
@Serializable
data class Release(val version: String, /** 2026-12-27 */ val day: String, val notes: String, val files: List<ApkFile>) {
    companion object {
        /** Reads the list GitHub answers, newest version first. Throws [JSONException] when it is not an answer of GitHub. */
        fun read(answer: String): List<Release> {
            val all = JSONArray(answer)
            return (0 until all.length()).map(all::getJSONObject).mapNotNull(::one).sortedWith { a, b -> compare(b.version, a.version) }
        }

        private fun one(json: JSONObject): Release? {
            val version = json.getString("tag_name").removePrefix("v")
            if (numbers(version) == null || json.optBoolean("draft") || json.optBoolean("prerelease")) return null
            val files = json.getJSONArray("assets")
            return Release(
                version, json.text("published_at").orEmpty().take(10), json.text("body").orEmpty().trim(),
                (0 until files.length()).map(files::getJSONObject).map { file ->
                    ApkFile(file.getString("name"), file.getString("browser_download_url"), file.getLong("size"), file.text("digest")?.substringAfter("sha256:", "")?.ifEmpty { null })
                },
            )
        }

        /** Whether [version] comes after [current]: 0.10.0 is newer than 0.9.0. */
        fun newer(version: String, current: String): Boolean = numbers(version) != null && numbers(current) != null && compare(version, current) > 0

        private fun compare(one: String, two: String): Int {
            val a = numbers(one).orEmpty()
            val b = numbers(two).orEmpty()
            for (i in 0 until maxOf(a.size, b.size)) {
                val order = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
                if (order != 0) return order
            }
            return 0
        }

        private fun numbers(version: String): List<Int>? = version.split('.').map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }

        private fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)
    }
}
