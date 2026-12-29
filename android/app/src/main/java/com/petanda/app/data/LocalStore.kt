package com.petanda.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File

class LocalStore(private val context: Context) {
    private val slotsFile get() = File(context.filesDir, "slots.json")
    private val settingsFile get() = File(context.filesDir, "settings.json")
    private val siteFile get() = File(context.filesDir, "site.json")

    @Synchronized
    fun loadSlots(): List<ScheduleSlot> {
        return runCatching {
            if (!slotsFile.exists()) return emptyList()
            val raw = slotsFile.readText()
            if (raw.isBlank()) emptyList() else ScheduleSlot.listFromJson(raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveSlots(slots: List<ScheduleSlot>) {
        writeAtomic(slotsFile, ScheduleSlot.listToJson(slots))
    }

    @Synchronized
    fun loadSettings(): UserSettings {
        return runCatching {
            if (!settingsFile.exists()) return UserSettings()
            UserSettings.fromJson(JSONObject(settingsFile.readText()))
        }.getOrDefault(UserSettings())
    }

    @Synchronized
    fun saveSettings(settings: UserSettings) {
        writeAtomic(settingsFile, settings.toJson().toString())
    }

    @Synchronized
    fun loadSite(): PublishedSite {
        return runCatching {
            if (!siteFile.exists()) return PublishedSite()
            PublishedSite.fromJson(JSONObject(siteFile.readText()))
        }.getOrDefault(PublishedSite())
    }

    @Synchronized
    fun saveSite(site: PublishedSite) {
        writeAtomic(siteFile, site.toJson().toString())
    }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }
}
