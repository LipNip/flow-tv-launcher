package com.flowtv.launcher.data

import android.graphics.Color
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln

/**
 * Smart Pulse Engine — purely local, privacy-safe contextual recommender for the 4 bottom cards.
 * Respects device capabilities (hides Focus/Keystone on regular TVs/boxes/tablets) and UK/EN strings.
 */
class SmartShelfEngine(private val prefs: PrefsStore) {

    private data class AppStats(
        var totalLaunches: Double = 0.0,
        var lastLaunchMs: Long = 0L,
        val hourHist: DoubleArray = DoubleArray(24),
        var weekdayCount: Double = 0.0,
        var weekendCount: Double = 0.0,
        val transitions: MutableMap<String, Double> = mutableMapOf()
    )

    private val stats = mutableMapOf<String, AppStats>()
    private var lastAppId: String? = null
    private var lastAppAtMs: Long = 0L
    private var launchCountToday: Int = 0
    private var lastDayOfYear: Int = -1

    init {
        load()
    }

    fun recordLaunch(appId: String) {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
        val day = cal.get(Calendar.DAY_OF_YEAR)

        if (day != lastDayOfYear) {
            lastDayOfYear = day
            launchCountToday = 0
        }
        launchCountToday++

        val prev = lastAppId
        if (prev != null && prev != appId && now - lastAppAtMs < 90 * 60 * 1000L) {
            val prevStats = stats.getOrPut(prev) { AppStats() }
            prevStats.transitions[appId] = (prevStats.transitions[appId] ?: 0.0) + 1.0
        }

        val st = stats.getOrPut(appId) { AppStats() }
        st.totalLaunches += 1.0
        st.lastLaunchMs = now
        st.hourHist[hour] += 1.0
        if (isWeekend) st.weekendCount += 1.0 else st.weekdayCount += 1.0

        lastAppId = appId
        lastAppAtMs = now
        save()
    }

    fun recommend(
        installed: List<AppEntry>,
        dockEntries: List<AppEntry>,
        telemetry: RoomTelemetry,
        flowRepo: FlowTvRepository,
        activeChannelSlug: String,
        isProjector: Boolean = true,
        hasHdmi: Boolean = true
    ): List<SmartCard> {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
        val isNightMood = hour >= 20 || hour < 6
        val darkRoom = (telemetry.illuminanceLx ?: if (isNightMood) 8.0 else 60.0) < 20.0

        val allPool = (dockEntries + installed)
            .filter { !it.isPortal && it.specialAction != SpecialAction.ALL_APPS }
            .distinctBy { it.id }

        val candidates = mutableListOf<SmartCard>()

        // 1) Continuity card
        val recentId = lastAppId
        if (recentId != null && now - lastAppAtMs < 4 * 60 * 60 * 1000L) {
            val entry = allPool.firstOrNull { it.id == recentId }
            if (entry != null) {
                val minsAgo = ((now - lastAppAtMs) / 60_000L).coerceAtLeast(1L)
                val sub = when {
                    minsAgo < 5 -> Strings.subJustNow
                    minsAgo < 60 -> Strings.subMinsAgo(minsAgo)
                    else -> Strings.subContinue
                }
                candidates += SmartCard(
                    id = "cont:${entry.id}",
                    kind = SmartCardKind.CONTINUITY,
                    tag = Strings.tagNow,
                    title = entry.label,
                    subtitle = sub,
                    accentColor = entry.auraColor,
                    score = 1.95,
                    targetAppId = entry.id,
                    specialAction = entry.specialAction
                )
            }
        }

        // 2) Markov next-app prediction
        if (recentId != null) {
            val prevStats = stats[recentId]
            val bestNext = prevStats?.transitions?.maxByOrNull { it.value }
            if (bestNext != null && bestNext.value >= 1.0) {
                val target = allPool.firstOrNull { it.id == bestNext.key }
                val prevName = allPool.firstOrNull { it.id == recentId }?.label ?: "..."
                if (target != null) {
                    val conf = (bestNext.value / prevStats.transitions.values.sum().coerceAtLeast(1.0))
                    candidates += SmartCard(
                        id = "trans:${target.id}",
                        kind = SmartCardKind.TRANSITION,
                        tag = Strings.tagNext,
                        title = target.label,
                        subtitle = Strings.subAfter(prevName),
                        accentColor = target.auraColor,
                        score = 1.35 + conf * 0.55,
                        targetAppId = target.id,
                        specialAction = target.specialAction
                    )
                }
            }
        }

        // 3) Habit-ranked apps
        allPool.forEach { entry ->
            if (entry.specialAction != null) return@forEach
            val st = stats[entry.id]
            val habitScore = if (st != null) computeHabitScore(st, now, hour, isWeekend) else 0.0
            val contextBoost = computeContextAppBoost(entry, darkRoom, isNightMood)
            val total = habitScore + contextBoost
            if (total > 0.25) {
                val reasonTag = when {
                    entry.label.equals("Twitch", true) -> "LIVE"
                    st != null && smoothHourAffinity(st.hourHist, hour) > 0.35 -> Strings.tagRhythm
                    darkRoom && isCinemaLike(entry) -> Strings.tagDark
                    entry.badge.contains("Без реклами") || entry.badge.contains("Ad-free") -> "YouTube"
                    else -> entry.category
                }
                val reasonSub = when {
                    entry.meta.contains("cobalt", true) || entry.meta.contains("tizentube", true) ->
                        if (Strings.current == Strings.Lang.UK) "TizenTube Cobalt · без реклами" else "TizenTube Cobalt · ad-free"
                    st != null && st.totalLaunches >= 3 -> Strings.subFreq
                    darkRoom && isCinemaLike(entry) -> Strings.subDarkPick
                    else -> entry.category
                }
                candidates += SmartCard(
                    id = "habit:${entry.id}",
                    kind = SmartCardKind.HABIT_APP,
                    tag = reasonTag,
                    title = entry.label,
                    subtitle = reasonSub,
                    accentColor = entry.auraColor,
                    isLiveDot = entry.label.equals("Twitch", true),
                    score = total,
                    targetAppId = entry.id
                )
            }
        }

        // 4) Live Home Assistant room card
        buildClimateCard(telemetry)?.let { candidates += it }

        // 5) Mood-matched unseen Flow TV discovery card
        val moodChannel = flowRepo.pickMoodChannel(darkRoom, prefs.seenFlowSlugs)
        val discoveryTitle = moodChannel?.name ?: Strings.titleAllFlow
        val discoverySub = when {
            moodChannel != null && moodChannel.slug != activeChannelSlug ->
                if (darkRoom) Strings.subCalmFlow else Strings.subFreshFlow
            else -> Strings.subFlow48
        }
        candidates += SmartCard(
            id = "flow:${moodChannel?.slug ?: "browse"}",
            kind = SmartCardKind.FLOW_DISCOVERY,
            tag = "Flow TV",
            title = discoveryTitle,
            subtitle = discoverySub,
            accentColor = moodChannel?.accentColor ?: Color.parseColor("#FCD34D"),
            score = if (moodChannel != null && moodChannel.slug !in prefs.seenFlowSlugs) 1.24 else 0.92,
            targetFlowSlug = moodChannel?.slug,
            openChannelsModal = moodChannel == null
        )

        // 6) Device-aware quick actions
        val firstSessionToday = launchCountToday == 0
        if (isProjector) {
            candidates += SmartCard(
                id = "proj:focus",
                kind = SmartCardKind.PROJECTOR_ACTION,
                tag = Strings.tagOptics,
                title = Strings.focusFull,
                subtitle = if (firstSessionToday) Strings.subFocusStart else Strings.subFocusCal,
                accentColor = Color.parseColor("#2DD4BF"),
                score = if (firstSessionToday) 1.18 else 0.72,
                specialAction = SpecialAction.PROJECTOR_FOCUS
            )
        }
        if (hasHdmi) {
            candidates += SmartCard(
                id = "proj:hdmi",
                kind = SmartCardKind.PROJECTOR_ACTION,
                tag = Strings.tagSignal,
                title = Strings.hdmiFull,
                subtitle = Strings.subHdmi,
                accentColor = Color.parseColor("#38BDF8"),
                score = 0.80,
                specialAction = SpecialAction.HDMI_INPUT
            )
        }

        // 7) Diversity reranker
        val picked = mutableListOf<SmartCard>()
        val usedAppIds = mutableSetOf<String>()
        val usedKinds = mutableMapOf<SmartCardKind, Int>()
        val sorted = candidates.sortedByDescending { it.score }

        for (c in sorted) {
            if (picked.size >= 4) break
            if (c.targetAppId != null && c.targetAppId in usedAppIds) continue
            if ((usedKinds[c.kind] ?: 0) >= 1) continue
            picked += c
            c.targetAppId?.let { usedAppIds += it }
            usedKinds[c.kind] = 1
        }
        for (c in sorted) {
            if (picked.size >= 4) break
            if (picked.any { it.id == c.id }) continue
            if (c.targetAppId != null && c.targetAppId in usedAppIds) continue
            picked += c
            c.targetAppId?.let { usedAppIds += it }
        }
        return picked
    }

    private fun buildClimateCard(t: RoomTelemetry): SmartCard? {
        if (!t.hasAnyValue) {
            return SmartCard(
                id = "ha:setup",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = "HA",
                title = Strings.titleConnectHa,
                subtitle = Strings.subConnectHa,
                accentColor = Color.parseColor("#34D399"),
                score = 1.05,
                openHaModal = true
            )
        }

        val lux = t.illuminanceLx
        val hum = t.humidityPct
        val temp = t.temperatureC
        val press = t.pressureMmHg
        val mm = Strings.mmHg

        val summary = buildString {
            temp?.let { append(String.format(Locale.US, "%.2f°", it)) }
            hum?.let {
                if (isNotEmpty()) append(" · ")
                append(String.format(Locale.US, "%.2f%%", it))
            }
            press?.let {
                if (isNotEmpty()) append(" · ")
                append(String.format(Locale.US, "%.2f %s", it, mm))
            }
        }

        return when {
            t.pressureDeltaMmHg <= -2.5 && press != null -> SmartCard(
                id = "ha:press_drop",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = Strings.tagPressDown,
                title = String.format(Locale.US, "%s · %.2f %s", Strings.pressure, press, mm),
                subtitle = summary,
                accentColor = Color.parseColor("#A5B4FC"),
                score = 1.48,
                openHaModal = true
            )
            hum != null && hum < 35.0 -> SmartCard(
                id = "ha:dry",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = Strings.tagDry,
                title = String.format(Locale.US, "%s · %.2f%%", Strings.humidity, hum),
                subtitle = Strings.subHumidify,
                accentColor = Color.parseColor("#FBBF24"),
                score = 1.52,
                openHaModal = true
            )
            hum != null && hum > 65.0 -> SmartCard(
                id = "ha:humid",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = Strings.tagHumid,
                title = String.format(Locale.US, "%s · %.2f%%", Strings.humidity, hum),
                subtitle = Strings.subVentilate,
                accentColor = Color.parseColor("#38BDF8"),
                score = 1.46,
                openHaModal = true
            )
            temp != null && (temp > 25.5 || temp < 18.5) -> SmartCard(
                id = "ha:temp",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = if (temp > 25.5) Strings.tagWarm else Strings.tagCool,
                title = String.format(Locale.US, "%.2f°C", temp),
                subtitle = summary,
                accentColor = if (temp > 25.5) Color.parseColor("#FB923C") else Color.parseColor("#7DD3FC"),
                score = 1.42,
                openHaModal = true
            )
            lux != null && lux < 18.0 -> SmartCard(
                id = "ha:cinema_dark",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = Strings.tagCinema,
                title = String.format(Locale.US, "%s · %.2f lx", Strings.tagDark, lux),
                subtitle = summary.ifEmpty { Strings.subCinemaComfort },
                accentColor = Color.parseColor("#34D399"),
                score = 1.32,
                openHaModal = true
            )
            lux != null && lux >= 90.0 -> SmartCard(
                id = "ha:bright",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = Strings.tagLight,
                title = String.format(Locale.US, "%s · %.2f lx", Strings.light, lux),
                subtitle = Strings.subHighContrast,
                accentColor = Color.parseColor("#FEF08A"),
                score = 1.28,
                openHaModal = true
            )
            else -> SmartCard(
                id = "ha:calm",
                kind = SmartCardKind.ROOM_CLIMATE,
                tag = "HA",
                title = if (temp != null && hum != null) String.format(Locale.US, "%.2f° · %.2f%%", temp, hum) else Strings.haClimateTitle,
                subtitle = summary.ifEmpty { Strings.subConnectHa },
                accentColor = Color.parseColor("#34D399"),
                score = 1.15,
                openHaModal = true
            )
        }
    }

    private fun computeHabitScore(st: AppStats, now: Long, hour: Int, isWeekend: Boolean): Double {
        val ageDays = ((now - st.lastLaunchMs).coerceAtLeast(0L)) / (24.0 * 3600_000.0)
        val decay = exp(-ageDays * (ln(2.0) / 7.0))
        val freq = ln(1.0 + st.totalLaunches) / 3.2
        val hourAff = smoothHourAffinity(st.hourHist, hour)
        val daySum = (st.weekdayCount + st.weekendCount).coerceAtLeast(1.0)
        val dayAff = if (isWeekend) st.weekendCount / daySum else st.weekdayCount / daySum
        return 0.45 * freq + 0.55 * decay + 0.55 * hourAff + 0.15 * dayAff
    }

    private fun smoothHourAffinity(hist: DoubleArray, targetHour: Int): Double {
        val total = hist.sum()
        if (total < 1.0) return 0.0
        var weighted = 0.0
        for (h in 0 until 24) {
            var d = kotlin.math.abs(h - targetHour)
            if (d > 12) d = 24 - d
            val w = exp(-(d * d) / (2.0 * 1.8 * 1.8))
            weighted += hist[h] * w
        }
        return (weighted / total).coerceIn(0.0, 1.0)
    }

    private fun computeContextAppBoost(entry: AppEntry, darkRoom: Boolean, isNightMood: Boolean): Double {
        var b = 0.0
        val id = entry.id.lowercase()
        val label = entry.label.lowercase()
        if (id.contains("youtube") || label.contains("youtube")) b += 0.52
        if (label.contains("twitch")) b += if (isNightMood) 0.46 else 0.34
        if (darkRoom && isCinemaLike(entry)) b += 0.48
        return b
    }

    private fun isCinemaLike(entry: AppEntry): Boolean {
        val s = "${entry.id} ${entry.label} ${entry.category}".lowercase()
        return s.contains("netflix") || s.contains("lampa") || s.contains("plex") || s.contains("kodi") || s.contains("кіно")
    }

    private fun save() {
        val root = JSONObject()
        lastAppId?.let { root.put("lastAppId", it) }
        root.put("lastAppAtMs", lastAppAtMs)
        root.put("launchCountToday", launchCountToday)
        root.put("lastDayOfYear", lastDayOfYear)

        val appsObj = JSONObject()
        stats.forEach { (id, st) ->
            val o = JSONObject()
                .put("total", st.totalLaunches)
                .put("last", st.lastLaunchMs)
                .put("wd", st.weekdayCount)
                .put("we", st.weekendCount)
            val hArr = org.json.JSONArray()
            st.hourHist.forEach { hArr.put(it) }
            o.put("hours", hArr)
            val tObj = JSONObject()
            st.transitions.forEach { (k, v) -> tObj.put(k, v) }
            o.put("trans", tObj)
            appsObj.put(id, o)
        }
        root.put("apps", appsObj)
        prefs.saveHabitJson(root.toString())
    }

    private fun load() {
        runCatching {
            val root = JSONObject(prefs.getHabitJson())
            lastAppId = root.optString("lastAppId").ifBlank { null }
            lastAppAtMs = root.optLong("lastAppAtMs", 0L)
            launchCountToday = root.optInt("launchCountToday", 0)
            lastDayOfYear = root.optInt("lastDayOfYear", -1)
            val appsObj = root.optJSONObject("apps") ?: return
            appsObj.keys().forEach { id ->
                val o = appsObj.getJSONObject(id)
                val st = AppStats(
                    totalLaunches = o.optDouble("total", 0.0),
                    lastLaunchMs = o.optLong("last", 0L),
                    weekdayCount = o.optDouble("wd", 0.0),
                    weekendCount = o.optDouble("we", 0.0)
                )
                o.optJSONArray("hours")?.let { arr ->
                    for (i in 0 until minOf(24, arr.length())) {
                        st.hourHist[i] = arr.optDouble(i, 0.0)
                    }
                }
                o.optJSONObject("trans")?.let { tObj ->
                    tObj.keys().forEach { k ->
                        st.transitions[k] = tObj.optDouble(k, 0.0)
                    }
                }
                stats[id] = st
            }
        }
    }
}
