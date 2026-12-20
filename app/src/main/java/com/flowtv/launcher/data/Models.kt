package com.flowtv.launcher.data

import android.graphics.drawable.Drawable

data class AppEntry(
    val id: String,
    val label: String,
    val packageName: String?,
    val category: String,
    val subtitle: String,
    val badge: String,
    val meta: String,
    val gradientStart: Int,
    val gradientEnd: Int,
    val auraColor: Int,
    val customIconRes: Int? = null,
    val iconDrawable: Drawable? = null,
    val isPortal: Boolean = false,
    val specialAction: SpecialAction? = null,
    val installed: Boolean = true
)

enum class SpecialAction {
    ALL_APPS,
    HDMI_INPUT,
    PROJECTOR_FOCUS,
    SYSTEM_SETTINGS
}

data class FlowChannel(
    val slug: String,
    val name: String,
    val colorTheme: String,
    val thumbnailUrl: String?,
    val accentColor: Int
)

data class FlowVideo(
    val url: String,
    val posterUrl: String?,
    val channelSlug: String,
    val channelName: String,
    val moodTag: String
)

data class RoomTelemetry(
    val temperatureC: Double? = null,
    val humidityPct: Double? = null,
    val illuminanceLx: Double? = null,
    val pressureMmHg: Double? = null,
    val pressureDeltaMmHg: Double = 0.0,
    val illuminanceDeltaLx: Double = 0.0,
    val updatedAtMs: Long = 0L,
    val status: HaStatus = HaStatus.UNCONFIGURED,
    val statusMessage: String = "Немає токена Home Assistant"
) {
    val hasAnyValue: Boolean
        get() = temperatureC != null || humidityPct != null || illuminanceLx != null || pressureMmHg != null
}

enum class HaStatus {
    UNCONFIGURED,
    CONNECTING,
    LIVE,
    CACHED,
    ERROR
}

enum class SmartCardKind {
    CONTINUITY,
    HABIT_APP,
    TRANSITION,
    ROOM_CLIMATE,
    FLOW_DISCOVERY,
    PROJECTOR_ACTION
}

data class SmartCard(
    val id: String,
    val kind: SmartCardKind,
    val tag: String,
    val title: String,
    val subtitle: String,
    val accentColor: Int,
    val isLiveDot: Boolean = false,
    val score: Double = 0.0,
    val targetAppId: String? = null,
    val targetFlowSlug: String? = null,
    val openHaModal: Boolean = false,
    val openChannelsModal: Boolean = false,
    val specialAction: SpecialAction? = null
)

data class HaConfig(
    val baseUrl: String,
    val token: String,
    val tempEntity: String,
    val humidityEntity: String,
    val luxEntity: String,
    val pressureEntity: String
)
