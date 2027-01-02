package com.petanda.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ServerHealth(
    val ok: Boolean,
    val version: String = "",
    val latencyMs: Long = 0,
    val error: String? = null,
)

class PetandaServerApi(
    private val baseUrl: String = "https://petanda-1064249297376.asia-southeast1.run.app",
) {
    private fun getJson(path: String, timeoutMs: Int = 20000): Pair<Int, String> {
        val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            code to body
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(path: String, payload: String, timeoutMs: Int = 25000): Pair<Int, String> {
        val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10000
            readTimeout = timeoutMs
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            code to body
        } finally {
            conn.disconnect()
        }
    }

    suspend fun health(): ServerHealth = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        runCatching {
            val (code, body) = getJson("/api/health", timeoutMs = 10000)
            val elapsed = System.currentTimeMillis() - start
            if (code in 200..299) {
                val obj = JSONObject(body)
                ServerHealth(
                    ok = obj.optBoolean("ok", false),
                    version = obj.optString("version", ""),
                    latencyMs = elapsed,
                )
            } else {
                ServerHealth(ok = false, latencyMs = elapsed, error = "HTTP $code")
            }
        }.getOrElse {
            ServerHealth(
                ok = false,
                latencyMs = System.currentTimeMillis() - start,
                error = it.localizedMessage ?: "Unreachable",
            )
        }
    }

    suspend fun uitmHealth(): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = getJson("/api/uitm/health", timeoutMs = 15000)
            if (code !in 200..299) error("Server returned HTTP $code")
            JSONObject(body)
        }
    }

    suspend fun uitmCampuses(): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = getJson("/api/uitm/campuses", timeoutMs = 20000)
            if (code !in 200..299) error("Server returned HTTP $code")
            JSONObject(body)
        }
    }

    suspend fun uitmFaculties(): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = getJson("/api/uitm/faculties", timeoutMs = 20000)
            if (code !in 200..299) error("Server returned HTTP $code")
            JSONObject(body)
        }
    }

    suspend fun uitmSubjects(campus: String, faculty: String, course: String): Result<JSONArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = "campus=${enc(campus)}&faculty=${enc(faculty)}&course=${enc(course)}"
                val (code, body) = getJson("/api/uitm/subjects?$q", timeoutMs = 30000)
                val obj = runCatching { JSONObject(body) }.getOrNull()
                if (code !in 200..299) {
                    error(obj?.optString("error")?.ifEmpty { null } ?: "Server returned HTTP $code")
                }
                obj?.optJSONArray("items") ?: JSONArray()
            }
        }

    suspend fun uitmGroups(path: String, subject: String): Result<JSONArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = "path=${enc(path)}&subject=${enc(subject)}"
                val (code, body) = getJson("/api/uitm/groups?$q", timeoutMs = 30000)
                val obj = runCatching { JSONObject(body) }.getOrNull()
                if (code !in 200..299) {
                    error(obj?.optString("error")?.ifEmpty { null } ?: "Server returned HTTP $code")
                }
                obj?.optJSONArray("items") ?: JSONArray()
            }
        }

    suspend fun uitmMatric(matricNo: String): Result<JSONArray> = withContext(Dispatchers.IO) {
        runCatching {
            val req = JSONObject().put("matric_no", matricNo).toString()
            val (code, body) = postJson("/api/uitm/matric", req, timeoutMs = 30000)
            val obj = runCatching { JSONObject(body) }.getOrNull()
            if (code !in 200..299) {
                error(obj?.optString("error")?.ifEmpty { null } ?: "Server returned HTTP $code")
            }
            obj?.optJSONArray("items") ?: JSONArray()
        }
    }

    suspend fun generateTimetables(reqJson: String): Result<JSONArray> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = postJson("/api/uitm/generate", reqJson, timeoutMs = 20000)
            val obj = runCatching { JSONObject(body) }.getOrNull()
            if (code !in 200..299) {
                error(obj?.optString("error")?.ifEmpty { null } ?: "Server returned HTTP $code")
            }
            obj?.optJSONArray("options") ?: JSONArray()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
