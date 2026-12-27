package io.github.burnout293.core.data

import java.time.LocalDate
import org.json.JSONException
import org.json.JSONObject

/** The settings of all the apps in one file. Core does not read what is inside each part. */
data class Backup(val parts: Map<Member, Part>) {
    data class Part(val version: String, val settings: String)

    fun toJson(day: LocalDate): String {
        val apps = JSONObject()
        parts.forEach { (member, part) -> apps.put(member.id, JSONObject().put("version", part.version).put("settings", part.settings)) }
        return JSONObject().put("format", FORMAT).put("version", 1).put("date", day.toString()).put("apps", apps).toString(1)
    }

    companion object {
        private const val FORMAT = "sindry"

        /** Null when the file is something else, or comes from a later form of the file. */
        fun read(text: String): Backup? = try {
            val json = JSONObject(text)
            if (json.getString("format") != FORMAT || json.getInt("version") != 1) null
            else {
                val apps = json.getJSONObject("apps")
                Backup(Member.entries.filter { apps.has(it.id) }.associateWith { apps.getJSONObject(it.id).run { Part(getString("version"), getString("settings")) } })
            }
        } catch (_: JSONException) {
            null
        }
    }
}
