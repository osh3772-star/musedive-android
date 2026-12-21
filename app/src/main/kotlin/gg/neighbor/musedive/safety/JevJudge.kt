// Copyright 2026 osh3772-star
// SPDX-License-Identifier: Apache-2.0
// Added in this fork (MuseDive KR).

package gg.neighbor.musedive.safety

import android.content.Context
import android.os.SystemClock
import gg.neighbor.musedive.AppPrefs
import gg.neighbor.musedive.core.command.Judge
import gg.neighbor.musedive.core.command.Scores
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * TypeSafe Jev as the second opinion before a press: typed yes/no probabilities in about 0.2 s, no prose.
 * The questions, model and thresholds are in assets/judge.json, measured against the real API on Korean screens.
 */
class JevJudge(private val context: Context, private val prefs: AppPrefs) : Judge {
    private val cfg: JSONObject by lazy {
        JSONObject(context.assets.open("judge.json").bufferedReader().use { it.readText() })
    }

    private val _state = MutableStateFlow(if (prefs.jevKey() != null) State.SAVED else State.OFF)
    /** Shown in Details, so a quiet fallback to the word rule is visible. */
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var retryAt = 0L

    enum class State { OFF, SAVED, READY, KEY_REJECTED, UNREACHABLE }

    override val enabled: Boolean get() = prefs.jevKey() != null

    fun threshold(name: String): Double = cfg.getJSONObject("thresholds").getDouble(name)

    /** Checks the key and opens the TLS connection early. */
    suspend fun warmUp() {
        if (!enabled) { _state.value = State.OFF; return }
        retryAt = 0L
        _state.value = try {
            withContext(Dispatchers.IO) { http("GET", cfg.getString("url").replace("/systemone", "/models"), null, 5000) }
            State.READY
        } catch (e: HttpError) {
            if (e.code == 401 || e.code == 403) State.KEY_REJECTED else State.UNREACHABLE
        } catch (_: Exception) {
            State.UNREACHABLE
        }
    }

    fun forget() { _state.value = State.OFF }

    override suspend fun risk(facts: Map<String, String>): Scores? {
        if (!enabled || SystemClock.uptimeMillis() < retryAt) return null
        val questions = JSONObject(cfg.getJSONObject("questions").toString())
        val hasRequest = !facts["user_request"].isNullOrBlank()
        if (!hasRequest) questions.remove("requested")
        return try {
            val body = JSONObject().put("model", cfg.getString("model")).put("state", JSONObject(facts)).put("questions", questions)
            val answers = withContext(Dispatchers.IO) { http("POST", cfg.getString("url"), body, 1500) }.getJSONObject("answers")
            _state.value = State.READY
            Scores(
                answers.getJSONObject("irreversible").getDouble("noul"),
                if (hasRequest) answers.getJSONObject("requested").getDouble("noul") else null,
            )
        } catch (e: Exception) {
            // Do not make every tap wait for a service that is down; the word rule still holds meanwhile.
            retryAt = SystemClock.uptimeMillis() + 20_000
            _state.value = if (e is HttpError && (e.code == 401 || e.code == 403)) State.KEY_REJECTED else State.UNREACHABLE
            null
        }
    }

    private class HttpError(val code: Int) : IOException("HTTP $code")

    private fun http(method: String, url: String, body: JSONObject?, readMs: Int): JSONObject {
        val key = prefs.jevKey() ?: throw IOException("no key")
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 1500
        c.readTimeout = readMs
        c.setRequestProperty("Authorization", "Bearer $key")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = c.responseCode
        // Read to the end either way so the connection goes back to the keep-alive pool.
        val text = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw HttpError(code)
        return JSONObject(text)
    }
}
