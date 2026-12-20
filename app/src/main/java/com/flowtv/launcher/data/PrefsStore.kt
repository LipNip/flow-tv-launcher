package com.flowtv.launcher.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class PrefsStore(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("flow_tv_launcher_prefs", Context.MODE_PRIVATE)

    companion object {
        const val DEFAULT_HA_URL = "http://homeassistant.local:8123"
        const val DEFAULT_TEMP_ENTITY = "sensor.temperature"
        const val DEFAULT_HUM_ENTITY = "sensor.humidity"
        const val DEFAULT_LUX_ENTITY = "sensor.illuminance"
        const val DEFAULT_PRESS_ENTITY = "sensor.pressure"
        const val DEFAULT_CHANNEL_SLUG = "postcards-from-space"
        const val MAX_DOCK_APPS = 6
    }

    init {
        maybeImportDropInHaConfig()
    }

    /**
     * Allows secure local provisioning via `adb shell run-as com.flowtv.launcher`
     * writing `files/ha_config.json`, avoiding typing a 180-char token with a TV remote.
     * Deletes the drop-in file after importing into private SharedPreferences.
     */
    fun maybeImportDropInHaConfig(): Boolean {
        return try {
            val file = File(context.filesDir, "ha_config.json")
            if (!file.exists()) return false
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val url = json.optString("baseUrl", "").trim()
            val token = json.optString("token", "").trim()
            if (url.isNotEmpty() || token.isNotEmpty()) {
                val e = prefs.edit()
                if (url.isNotEmpty()) e.putString("ha_url", url.trimEnd('/'))
                if (token.isNotEmpty()) e.putString("ha_token", token)
                json.optString("tempEntity").takeIf { it.isNotBlank() }?.let { e.putString("ha_temp", it) }
                json.optString("humidityEntity").takeIf { it.isNotBlank() }?.let { e.putString("ha_hum", it) }
                json.optString("luxEntity").takeIf { it.isNotBlank() }?.let { e.putString("ha_lux", it) }
                json.optString("pressureEntity").takeIf { it.isNotBlank() }?.let { e.putString("ha_press", it) }
                e.apply()
            }
            file.delete()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getPinnedDockIds(): List<String> {
        val raw = prefs.getString("dock_ids", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
    }

    fun setPinnedDockIds(ids: List<String>) {
        val arr = JSONArray()
        ids.distinct().take(MAX_DOCK_APPS).forEach { arr.put(it) }
        prefs.edit().putString("dock_ids", arr.toString()).apply()
    }

    var activeFlowSlug: String
        get() = prefs.getString("flow_slug", DEFAULT_CHANNEL_SLUG) ?: DEFAULT_CHANNEL_SLUG
        set(value) = prefs.edit().putString("flow_slug", value).apply()

    var flowShuffleAll: Boolean
        get() = prefs.getBoolean("flow_shuffle_all", false)
        set(value) = prefs.edit().putBoolean("flow_shuffle_all", value).apply()

    var scrimPercent: Int
        get() = prefs.getInt("scrim_pct", 90)
        set(value) = prefs.edit().putInt("scrim_pct", value.coerceIn(25, 130)).apply()

    var brightnessPercent: Int
        get() = prefs.getInt("brightness_pct", 100)
        set(value) = prefs.edit().putInt("brightness_pct", value.coerceIn(40, 100)).apply()

    var autoDimByLux: Boolean
        get() = prefs.getBoolean("auto_dim_lux", true)
        set(value) = prefs.edit().putBoolean("auto_dim_lux", value).apply()

    var liquidGlassEnabled: Boolean
        get() = prefs.getBoolean("liquid_glass_enabled", true)
        set(value) = prefs.edit().putBoolean("liquid_glass_enabled", value).apply()

    var languageCode: String
        get() = prefs.getString("lang_code", "") ?: ""
        set(value) = prefs.edit().putString("lang_code", value).apply()

    var seenFlowSlugs: Set<String>
        get() = prefs.getStringSet("seen_flow_slugs", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("seen_flow_slugs", value).apply()

    fun markFlowSlugSeen(slug: String) {
        val next = seenFlowSlugs.toMutableSet()
        next.add(slug)
        if (next.size > 48) next.clear()
        seenFlowSlugs = next
    }

    fun getHaConfig(): HaConfig = HaConfig(
        baseUrl = (prefs.getString("ha_url", DEFAULT_HA_URL) ?: DEFAULT_HA_URL).trimEnd('/'),
        token = prefs.getString("ha_token", "") ?: "",
        tempEntity = prefs.getString("ha_temp", DEFAULT_TEMP_ENTITY) ?: DEFAULT_TEMP_ENTITY,
        humidityEntity = prefs.getString("ha_hum", DEFAULT_HUM_ENTITY) ?: DEFAULT_HUM_ENTITY,
        luxEntity = prefs.getString("ha_lux", DEFAULT_LUX_ENTITY) ?: DEFAULT_LUX_ENTITY,
        pressureEntity = prefs.getString("ha_press", DEFAULT_PRESS_ENTITY) ?: DEFAULT_PRESS_ENTITY
    )

    fun saveHaConfig(
        baseUrl: String,
        token: String,
        tempEntity: String = DEFAULT_TEMP_ENTITY,
        humidityEntity: String = DEFAULT_HUM_ENTITY,
        luxEntity: String = DEFAULT_LUX_ENTITY,
        pressureEntity: String = DEFAULT_PRESS_ENTITY
    ) {
        prefs.edit()
            .putString("ha_url", baseUrl.trim().trimEnd('/').ifEmpty { DEFAULT_HA_URL })
            .putString("ha_token", token.trim())
            .putString("ha_temp", tempEntity.trim().ifEmpty { DEFAULT_TEMP_ENTITY })
            .putString("ha_hum", humidityEntity.trim().ifEmpty { DEFAULT_HUM_ENTITY })
            .putString("ha_lux", luxEntity.trim().ifEmpty { DEFAULT_LUX_ENTITY })
            .putString("ha_press", pressureEntity.trim().ifEmpty { DEFAULT_PRESS_ENTITY })
            .apply()
    }

    fun saveCachedTelemetry(t: RoomTelemetry) {
        val obj = JSONObject()
        t.temperatureC?.let { obj.put("t", it) }
        t.humidityPct?.let { obj.put("h", it) }
        t.illuminanceLx?.let { obj.put("l", it) }
        t.pressureMmHg?.let { obj.put("p", it) }
        obj.put("ts", t.updatedAtMs)
        prefs.edit().putString("ha_cache", obj.toString()).apply()
    }

    fun loadCachedTelemetry(): RoomTelemetry? {
        val raw = prefs.getString("ha_cache", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            RoomTelemetry(
                temperatureC = if (o.has("t")) o.getDouble("t") else null,
                humidityPct = if (o.has("h")) o.getDouble("h") else null,
                illuminanceLx = if (o.has("l")) o.getDouble("l") else null,
                pressureMmHg = if (o.has("p")) o.getDouble("p") else null,
                updatedAtMs = o.optLong("ts", 0L),
                status = HaStatus.CACHED,
                statusMessage = "Останній збережений знімок"
            )
        }.getOrNull()
    }

    // --- Smart Pulse Habit Storage (JSON in SharedPreferences, strictly local on-device) ---
    fun getHabitJson(): String = prefs.getString("habit_stats_v1", "{}") ?: "{}"
    fun saveHabitJson(json: String) = prefs.edit().putString("habit_stats_v1", json).apply()

    // Lightweight URL metadata cache for Flow TV channels (NO video files downloaded!)
    fun getCachedChannelsJson(): String? = prefs.getString("flow_channels_meta", null)
    fun saveCachedChannelsJson(json: String) = prefs.edit().putString("flow_channels_meta", json).apply()
}
