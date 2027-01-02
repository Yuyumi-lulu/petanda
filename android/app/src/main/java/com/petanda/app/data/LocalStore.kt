package com.petanda.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File

class LocalStore(private val context: Context) {
    private val slotsFile get() = File(context.filesDir, "slots.json")
    private val settingsFile get() = File(context.filesDir, "settings.json")
    private val siteFile get() = File(context.filesDir, "site.json")
    private val generatorPoolFile get() = File(context.filesDir, "generator_pool.json")
    private val wallpaperOptsFile get() = File(context.filesDir, "wallpaper_opts.json")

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

    @Synchronized
    fun loadGeneratorPool(): List<GeneratorCourseInput> {
        return runCatching {
            if (!generatorPoolFile.exists()) return emptyList()
            val raw = generatorPoolFile.readText()
            if (raw.isBlank()) emptyList() else GeneratorCourseInput.listFromJson(raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveGeneratorPool(pool: List<GeneratorCourseInput>) {
        writeAtomic(generatorPoolFile, GeneratorCourseInput.listToJson(pool))
    }

    @Synchronized
    fun loadWallpaperOptions(): WallpaperOptions {
        return runCatching {
            if (!wallpaperOptsFile.exists()) return WallpaperOptions()
            wallpaperOptionsFromJson(JSONObject(wallpaperOptsFile.readText()))
        }.getOrDefault(WallpaperOptions())
    }

    @Synchronized
    fun saveWallpaperOptions(opts: WallpaperOptions) {
        writeAtomic(wallpaperOptsFile, wallpaperOptionsToJson(opts).toString())
    }

    @Synchronized
    fun exportBackupJson(
        slots: List<ScheduleSlot>,
        settings: UserSettings,
        pool: List<GeneratorCourseInput>,
        wallpaperOpts: WallpaperOptions,
    ): String {
        val root = JSONObject()
        root.put("app", "Petanda")
        root.put("version", "1.1.0")
        root.put("exportedAt", nowIsoUtc())
        root.put("slots", org.json.JSONArray(ScheduleSlot.listToJson(slots)))
        root.put("settings", settings.toJson())
        root.put("generatorPool", org.json.JSONArray(GeneratorCourseInput.listToJson(pool)))
        root.put("wallpaperOptions", wallpaperOptionsToJson(wallpaperOpts))
        return root.toString(2)
    }

    @Synchronized
    fun importBackupJson(raw: String): Result<BackupBundle> = runCatching {
        val root = JSONObject(raw)
        val slotsArr = root.optJSONArray("slots") ?: error("Backup JSON is missing a slots list.")
        val slots = ScheduleSlot.listFromJson(slotsArr.toString())
        val settings = root.optJSONObject("settings")?.let { UserSettings.fromJson(it) }
        val pool = root.optJSONArray("generatorPool")?.let { GeneratorCourseInput.listFromJson(it.toString()) }
        val wallpaper = root.optJSONObject("wallpaperOptions")?.let { wallpaperOptionsFromJson(it) }
        BackupBundle(
            slots = slots,
            settings = settings,
            generatorPool = pool,
            wallpaperOptions = wallpaper,
        )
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

data class BackupBundle(
    val slots: List<ScheduleSlot>,
    val settings: UserSettings? = null,
    val generatorPool: List<GeneratorCourseInput>? = null,
    val wallpaperOptions: WallpaperOptions? = null,
)
