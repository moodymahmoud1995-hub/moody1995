package com.bawsala.mobile

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** طلبات HTTP بسيطة للكمبيوتر (بتشتغل في thread تاني، مش على الواجهة). */
object Net {
    data class Res(
        val ok: Boolean,
        val code: Int,
        val body: String,
        val msg: String,
        val reachable: Boolean
    ) {
        fun json(): JSONObject = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
    }

    fun base(host: String, port: Int): String {
        val h = host.trim()
        val hh = if (h.contains(":") && !h.startsWith("[")) "[$h]" else h
        return "http://$hh:$port"
    }

    fun req(url: String, method: String = "GET", token: String? = null, json: String? = null,
            timeoutMs: Int = 6000): Res {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            if (!token.isNullOrEmpty()) conn.setRequestProperty("Authorization", "Bearer $token")
            if (json != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val msg = try { JSONObject(body).optString("msg", "") } catch (e: Exception) { "" }
            Res(code in 200..299, code, body, msg, true)
        } catch (e: Exception) {
            Res(false, -1, "", "مش قادر أوصل للكمبيوتر", false)
        } finally {
            try { conn?.disconnect() } catch (e: Exception) { }
        }
    }

    fun ping(host: String, port: Int, token: String?): Res =
        req(base(host, port) + "/api/ping", token = token, timeoutMs = 5000)

    fun pair(host: String, port: Int, code: String, device: String): Res {
        val body = JSONObject().put("code", code).put("device", device).toString()
        return req(base(host, port) + "/api/pair", method = "POST", json = body, timeoutMs = 7000)
    }
}
