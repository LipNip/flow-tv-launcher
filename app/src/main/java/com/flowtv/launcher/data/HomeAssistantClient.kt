package com.flowtv.launcher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/**
 * Dual-mode Home Assistant telemetry client:
 *  1) Instant push via WebSocket (`/api/websocket` -> `state_changed`), updating the millisecond
 *     the server receives new data from ESP32 (e.g. every 5 seconds or faster).
 *  2) Lightweight REST sync every 5 seconds as a rock-solid fallback so data never goes stale.
 */
class HomeAssistantClient(
    private val http: OkHttpClient,
    private val prefs: PrefsStore
) {
    @Volatile
    private var previousPressure: Double? = null

    @Volatile
    private var previousLux: Double? = null

    @Volatile
    private var latestSnapshot: RoomTelemetry? = null

    private var webSocket: WebSocket? = null
    private var wsConfigKey: String = ""
    private var isWsAuthorized = false

    fun stopLiveStream() {
        wsConfigKey = ""
        isWsAuthorized = false
        webSocket?.close(1000, "pause")
        webSocket = null
    }

    fun startLiveStream(onUpdate: (RoomTelemetry) -> Unit) {
        prefs.maybeImportDropInHaConfig()
        val cfg = prefs.getHaConfig()
        if (cfg.token.isBlank()) {
            stopLiveStream()
            return
        }
        val key = "${cfg.baseUrl}|${cfg.token}|${cfg.tempEntity}|${cfg.humidityEntity}|${cfg.luxEntity}|${cfg.pressureEntity}"
        if (webSocket != null && wsConfigKey == key) return

        stopLiveStream()
        wsConfigKey = key

        val wsUrl = cfg.baseUrl
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
            .trimEnd('/') + "/api/websocket"

        val entitySet = setOf(cfg.tempEntity, cfg.humidityEntity, cfg.luxEntity, cfg.pressureEntity)
        val req = Request.Builder().url(wsUrl).build()

        webSocket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(ws: WebSocket, text: String) {
                runCatching {
                    val msg = JSONObject(text)
                    when (msg.optString("type")) {
                        "auth_required" -> {
                            ws.send(JSONObject().put("type", "auth").put("access_token", cfg.token).toString())
                        }
                        "auth_ok" -> {
                            isWsAuthorized = true
                            ws.send(
                                JSONObject()
                                    .put("id", 1)
                                    .put("type", "subscribe_events")
                                    .put("event_type", "state_changed")
                                    .toString()
                            )
                        }
                        "auth_invalid" -> {
                            isWsAuthorized = false
                            ws.close(1000, "auth_invalid")
                        }
                        "event" -> {
                            val data = msg.optJSONObject("event")?.optJSONObject("data") ?: return
                            val entityId = data.optString("entity_id")
                            if (entityId !in entitySet) return
                            val stateStr = data.optJSONObject("new_state")?.optString("state", "")?.trim() ?: return
                            if (stateStr.equals("unavailable", true) || stateStr.equals("unknown", true)) return
                            val num = stateStr.replace(',', '.').toDoubleOrNull() ?: return
                            applyLiveDelta(cfg, entityId, num)?.let { updated ->
                                onUpdate(updated)
                            }
                        }
                    }
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (webSocket === ws) {
                    webSocket = null
                    isWsAuthorized = false
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (webSocket === ws) {
                    webSocket = null
                    isWsAuthorized = false
                }
            }
        })
    }

    @Synchronized
    private fun applyLiveDelta(cfg: HaConfig, entityId: String, value: Double): RoomTelemetry? {
        val base = latestSnapshot ?: prefs.loadCachedTelemetry() ?: RoomTelemetry()
        val now = System.currentTimeMillis()
        var pDelta = base.pressureDeltaMmHg
        var lDelta = base.illuminanceDeltaLx

        val updated = when (entityId) {
            cfg.tempEntity -> base.copy(temperatureC = value, updatedAtMs = now, status = HaStatus.LIVE, statusMessage = "Live push · WebSocket")
            cfg.humidityEntity -> base.copy(humidityPct = value, updatedAtMs = now, status = HaStatus.LIVE, statusMessage = "Live push · WebSocket")
            cfg.luxEntity -> {
                previousLux?.let { lDelta = value - it }
                previousLux = value
                base.copy(illuminanceLx = value, illuminanceDeltaLx = lDelta, updatedAtMs = now, status = HaStatus.LIVE, statusMessage = "Live push · WebSocket")
            }
            cfg.pressureEntity -> {
                previousPressure?.let { pDelta = value - it }
                previousPressure = value
                base.copy(pressureMmHg = value, pressureDeltaMmHg = pDelta, updatedAtMs = now, status = HaStatus.LIVE, statusMessage = "Live push · WebSocket")
            }
            else -> return null
        }
        latestSnapshot = updated
        prefs.saveCachedTelemetry(updated)
        return updated
    }

    suspend fun fetchTelemetry(): RoomTelemetry = withContext(Dispatchers.IO) {
        prefs.maybeImportDropInHaConfig()
        val cfg = prefs.getHaConfig()
        if (cfg.token.isBlank()) {
            val cached = prefs.loadCachedTelemetry()
            return@withContext (cached ?: RoomTelemetry()).copy(
                status = HaStatus.UNCONFIGURED,
                statusMessage = "Додай Long-Lived токен у меню Клімат"
            )
        }

        coroutineScope {
            val tempD = async { fetchNumericState(cfg.baseUrl, cfg.token, cfg.tempEntity) }
            val humD = async { fetchNumericState(cfg.baseUrl, cfg.token, cfg.humidityEntity) }
            val luxD = async { fetchNumericState(cfg.baseUrl, cfg.token, cfg.luxEntity) }
            val pressD = async { fetchNumericState(cfg.baseUrl, cfg.token, cfg.pressureEntity) }

            val results = listOf(tempD.await(), humD.await(), luxD.await(), pressD.await())
            val temp = results[0].first
            val hum = results[1].first
            val lux = results[2].first
            val press = results[3].first
            val err = results.firstNotNullOfOrNull { it.second }

            val anyLive = temp != null || hum != null || lux != null || press != null
            if (!anyLive) {
                val cached = latestSnapshot ?: prefs.loadCachedTelemetry()
                return@coroutineScope (cached ?: RoomTelemetry()).copy(
                    status = HaStatus.ERROR,
                    statusMessage = err ?: "Сервер HA недоступний"
                )
            }

            val pDelta = if (press != null && previousPressure != null) press - previousPressure!! else 0.0
            val lDelta = if (lux != null && previousLux != null) lux - previousLux!! else 0.0
            if (press != null) previousPressure = press
            if (lux != null) previousLux = lux

            val fresh = RoomTelemetry(
                temperatureC = temp ?: latestSnapshot?.temperatureC,
                humidityPct = hum ?: latestSnapshot?.humidityPct,
                illuminanceLx = lux ?: latestSnapshot?.illuminanceLx,
                pressureMmHg = press ?: latestSnapshot?.pressureMmHg,
                pressureDeltaMmHg = pDelta,
                illuminanceDeltaLx = lDelta,
                updatedAtMs = System.currentTimeMillis(),
                status = HaStatus.LIVE,
                statusMessage = if (isWsAuthorized) "Live · WebSocket + 5s" else "Live · кожні 5 с"
            )
            latestSnapshot = fresh
            prefs.saveCachedTelemetry(fresh)
            fresh
        }
    }

    private fun fetchNumericState(baseUrl: String, token: String, entityId: String): Pair<Double?, String?> {
        return try {
            val req = Request.Builder()
                .url("$baseUrl/api/states/$entityId")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
            http.newCall(req).execute().use { resp ->
                when {
                    resp.code == 401 || resp.code == 403 -> return null to "Невірний токен HA (HTTP ${resp.code})"
                    !resp.isSuccessful -> return null to "HA HTTP ${resp.code}"
                }
                val body = resp.body?.string() ?: return null to "Порожня відповідь HA"
                val stateStr = JSONObject(body).optString("state", "").trim()
                if (stateStr.equals("unavailable", true) || stateStr.equals("unknown", true)) {
                    return null to null
                }
                stateStr.replace(',', '.').toDoubleOrNull() to null
            }
        } catch (e: Exception) {
            null to (e.localizedMessage ?: "Помилка мережі")
        }
    }
}
