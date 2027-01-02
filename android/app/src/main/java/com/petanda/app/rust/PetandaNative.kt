package com.petanda.app.rust

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object PetandaNative {
    @Volatile
    private var loaded = false

    @Synchronized
    private fun ensureLoaded() {
        if (!loaded) {
            System.loadLibrary("petanda_jni")
            loaded = true
        }
    }

    private external fun nativeUitmHealth(): String
    private external fun nativeUitmCampuses(): String
    private external fun nativeUitmFaculties(): String
    private external fun nativeUitmSubjects(campus: String, faculty: String, course: String): String
    private external fun nativeUitmGroups(path: String, subject: String): String
    private external fun nativeUitmMatric(matricNo: String): String
    private external fun nativeDetectConflicts(slotsJson: String): String
    private external fun nativeFindNowAndNext(
        slotsJson: String,
        day: Int,
        minuteOfDay: Int,
        parity: String,
        dateStr: String,
    ): String
    private external fun nativeMergeUitm(
        existingJson: String,
        incomingJson: String,
        sourceKey: String,
        sourceRef: String,
    ): String
    private external fun nativeGenerateTimetables(reqJson: String): String
    private external fun nativeExportHtml(reqJson: String): String
    private external fun nativeExportIcs(reqJson: String): String

    private fun unwrapObject(raw: String): Result<JSONObject> = runCatching {
        val env = JSONObject(raw)
        if (!env.optBoolean("ok", false)) {
            error(env.optString("error", "Native call failed"))
        }
        env.getJSONObject("data")
    }

    private fun unwrapArray(raw: String): Result<JSONArray> = runCatching {
        val env = JSONObject(raw)
        if (!env.optBoolean("ok", false)) {
            error(env.optString("error", "Native call failed"))
        }
        env.getJSONArray("data")
    }

    private fun unwrapString(raw: String): Result<String> = runCatching {
        val env = JSONObject(raw)
        if (!env.optBoolean("ok", false)) {
            error(env.optString("error", "Native call failed"))
        }
        env.getString("data")
    }

    suspend fun uitmHealth(): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapObject(nativeUitmHealth()) }
    }

    suspend fun uitmCampuses(): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapObject(nativeUitmCampuses()) }
    }

    suspend fun uitmFaculties(): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapObject(nativeUitmFaculties()) }
    }

    suspend fun uitmSubjects(campus: String, faculty: String, course: String = ""): Result<JSONArray> =
        withContext(Dispatchers.IO) {
            runCatching { ensureLoaded() }.flatMap { unwrapArray(nativeUitmSubjects(campus, faculty, course)) }
        }

    suspend fun uitmGroups(path: String, subject: String): Result<JSONArray> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapArray(nativeUitmGroups(path, subject)) }
    }

    suspend fun uitmMatric(matricNo: String): Result<JSONArray> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapArray(nativeUitmMatric(matricNo)) }
    }

    suspend fun generateTimetables(reqJson: String): Result<JSONArray> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapArray(nativeGenerateTimetables(reqJson)) }
    }

    fun detectConflictsSync(slotsJson: String): Result<JSONObject> =
        runCatching { ensureLoaded() }.flatMap { unwrapObject(nativeDetectConflicts(slotsJson)) }

    fun findNowAndNextSync(
        slotsJson: String,
        day: Int,
        minuteOfDay: Int,
        parity: String,
        dateStr: String,
    ): Result<JSONObject> = runCatching { ensureLoaded() }.flatMap {
        unwrapObject(nativeFindNowAndNext(slotsJson, day, minuteOfDay, parity, dateStr))
    }

    fun mergeUitmSync(
        existingJson: String,
        incomingJson: String,
        sourceKey: String,
        sourceRef: String,
    ): Result<JSONObject> = runCatching { ensureLoaded() }.flatMap {
        unwrapObject(nativeMergeUitm(existingJson, incomingJson, sourceKey, sourceRef))
    }

    suspend fun exportHtml(reqJson: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapString(nativeExportHtml(reqJson)) }
    }

    suspend fun exportIcs(reqJson: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { ensureLoaded() }.flatMap { unwrapString(nativeExportIcs(reqJson)) }
    }

    private inline fun <T, R> Result<T>.flatMap(transform: (T) -> Result<R>): Result<R> {
        return fold(onSuccess = transform, onFailure = { Result.failure(it) })
    }
}
