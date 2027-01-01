package com.flowtv.launcher.data

import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * Fetches live channel list & original native MP4 streaming URLs directly
 * from https://labs.google/flow/tv/channels and https://labs.google/flow/tv/channel/<slug>.
 * Zero bundled or downloaded video files — strictly real-time URL discovery & streaming.
 */
class FlowTvRepository(
    private val http: OkHttpClient,
    private val prefs: PrefsStore
) {
    private val channelsPageUrl = "https://labs.google/flow/tv/channels"
    private val channelBaseUrl = "https://labs.google/flow/tv/channel/"

    private val playlistCache = ConcurrentHashMap<String, Pair<Long, List<FlowVideo>>>()
    private val playlistTtlMs = 20 * 60 * 1000L

    @Volatile
    private var cachedChannels: List<FlowChannel> = emptyList()

    private val channelPattern: Pattern = Pattern.compile(
        "\\{\"key\":\"[^\"]+\",\"slug\":\"([^\"]+)\",\"name\":\"([^\"]+)\".*?\"colorTheme\":\"([^\"]+)\".*?\"src\":\"(https://storage\\.googleapis\\.com/[^\"]+)\""
    )

    private val videoPairPattern: Pattern = Pattern.compile(
        "\"shortVideo\":\\{\"type\":\"video\",\"src\":\"(https://storage\\.googleapis\\.com/[^\"]+\\.mp4)\",\"poster\":\\{\"type\":\"image\",\"src\":\"(https://storage\\.googleapis\\.com/[^\"]+)\""
    )

    private val generationMp4Pattern: Pattern = Pattern.compile(
        "https://storage\\.googleapis\\.com/gweb-tveo-website\\.appspot\\.com/uploads/video/generations/[a-zA-Z0-9_-]+\\.mp4"
    )

    suspend fun getChannels(forceRefresh: Boolean = false): List<FlowChannel> = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedChannels.isNotEmpty()) return@withContext cachedChannels

        val parsed = runCatching {
            val html = fetchText(channelsPageUrl)
            parseChannels(html)
        }.getOrNull()

        if (!parsed.isNullOrEmpty()) {
            cachedChannels = parsed
            saveChannelsMeta(parsed)
            return@withContext parsed
        }

        // Fall back to lightweight metadata cache (channel names/slugs only) if offline temporarily
        val fromMeta = loadChannelsMeta()
        if (fromMeta.isNotEmpty()) {
            cachedChannels = fromMeta
            return@withContext fromMeta
        }

        emptyList()
    }

    suspend fun getChannelVideos(
        slug: String,
        channelName: String? = null,
        forceRefresh: Boolean = false
    ): List<FlowVideo> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            playlistCache[slug]?.let { (ts, list) ->
                if (now - ts < playlistTtlMs && list.isNotEmpty()) return@withContext list
            }
        }

        val resolvedName = channelName
            ?: cachedChannels.firstOrNull { it.slug == slug }?.name
            ?: slug.replace('-', ' ').replaceFirstChar { it.uppercase() }

        val videos = runCatching {
            val html = fetchText("$channelBaseUrl$slug")
            parseVideos(html, slug, resolvedName)
        }.getOrDefault(emptyList())

        if (videos.isNotEmpty()) {
            playlistCache[slug] = now to videos
        }
        videos
    }

    fun getCachedChannelName(slug: String): String {
        val inMem = cachedChannels.firstOrNull { it.slug == slug }?.name
        if (inMem != null) return inMem
        val fromMeta = loadChannelsMeta().firstOrNull { it.slug == slug }?.name
        return fromMeta ?: slug.replace('-', ' ').replaceFirstChar { it.uppercase() }
    }

    fun getCachedChannelThumb(slug: String): String? {
        val inMem = cachedChannels.firstOrNull { it.slug == slug }?.thumbnailUrl
        if (inMem != null) return inMem
        return loadChannelsMeta().firstOrNull { it.slug == slug }?.thumbnailUrl
    }

    fun pickMoodChannel(darkRoom: Boolean, seen: Set<String>): FlowChannel? {
        val list = cachedChannels
        if (list.isEmpty()) return null
        val calmSlugs = setOf(
            "postcards-from-space", "bloom", "time-to-reflect", "window-seat",
            "making-waves", "listen-closely", "drone-zone", "day-chasers", "passengers"
        )
        val brightSlugs = setOf(
            "sole-searching", "spectramatic", "color-of-the-year", "ultra-wide",
            "majorly-scaled", "microverse", "dream-factory", "its-all-yarn", "making-waves"
        )
        val preferred = if (darkRoom) calmSlugs else brightSlugs
        val unseenPreferred = list.filter { it.slug in preferred && it.slug !in seen }
        if (unseenPreferred.isNotEmpty()) return unseenPreferred.random()
        val anyUnseen = list.filter { it.slug !in seen }
        if (anyUnseen.isNotEmpty()) return anyUnseen.random()
        return list.filter { it.slug in preferred }.randomOrNull() ?: list.random()
    }

    private fun fetchText(url: String): String {
        require(url.startsWith("https://")) { "Flow TV requires HTTPS URLs" }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 9; TV) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return resp.body?.string() ?: error("Empty body")
        }
    }

    private fun parseChannels(html: String): List<FlowChannel> {
        val unescaped = html.replace("\\\"", "\"")
        val matcher = channelPattern.matcher(unescaped)
        val seen = LinkedHashMap<String, FlowChannel>()
        while (matcher.find()) {
            val slug = matcher.group(1) ?: continue
            val rawName = matcher.group(2) ?: slug
            val name = decodeJsonUnicode(rawName)
            val theme = matcher.group(3) ?: "gray"
            val thumb = matcher.group(4)?.replace("%3Falt%3Dmedia", "?alt=media")
            if (!seen.containsKey(slug)) {
                seen[slug] = FlowChannel(
                    slug = slug,
                    name = name,
                    colorTheme = theme,
                    thumbnailUrl = thumb,
                    accentColor = themeToColor(theme)
                )
            }
        }
        return seen.values.toList()
    }

    private fun parseVideos(html: String, slug: String, name: String): List<FlowVideo> {
        val unescaped = html.replace("\\\"", "\"")
        val byUrl = LinkedHashMap<String, FlowVideo>()
        val mood = slugMoodTag(slug)

        // 1) Parse exact (videoSrc, posterSrc) pairs
        val pairMatcher = videoPairPattern.matcher(unescaped)
        while (pairMatcher.find()) {
            val src = pairMatcher.group(1) ?: continue
            val poster = pairMatcher.group(2)
            byUrl[src] = FlowVideo(
                url = src,
                posterUrl = poster,
                channelSlug = slug,
                channelName = name,
                moodTag = mood
            )
        }

        // 2) Catch any additional generation MP4s lacking adjacent poster JSON
        val mp4Matcher = generationMp4Pattern.matcher(unescaped)
        while (mp4Matcher.find()) {
            val src = mp4Matcher.group(0) ?: continue
            if (!byUrl.containsKey(src)) {
                byUrl[src] = FlowVideo(
                    url = src,
                    posterUrl = null,
                    channelSlug = slug,
                    channelName = name,
                    moodTag = mood
                )
            }
        }

        return byUrl.values.toList()
    }

    private fun decodeJsonUnicode(input: String): String {
        val regex = Regex("""\\u([0-9a-fA-F]{4})""")
        return regex.replace(input) { m ->
            m.groupValues[1].toInt(16).toChar().toString()
        }
    }

    private fun themeToColor(theme: String): Int = when (theme.lowercase()) {
        "red" -> Color.parseColor("#FB7185")
        "orange" -> Color.parseColor("#FB923C")
        "yellow", "gold" -> Color.parseColor("#FCD34D")
        "green" -> Color.parseColor("#4ADE80")
        "teal" -> Color.parseColor("#2DD4BF")
        "blue" -> Color.parseColor("#38BDF8")
        "blurple" -> Color.parseColor("#818CF8")
        "pink" -> Color.parseColor("#F472B6")
        "brown" -> Color.parseColor("#D6A77A")
        else -> Color.parseColor("#CBD5E1")
    }

    private fun slugMoodTag(slug: String): String = when (slug) {
        "postcards-from-space", "window-seat", "passengers" -> "Атмосфера"
        "bloom", "listen-closely", "time-to-reflect" -> "Спокій"
        "making-waves", "drone-zone", "day-chasers" -> "Динаміка"
        "sole-searching", "spectramatic", "dream-factory" -> "Арт"
        else -> "Veo 2"
    }

    private fun saveChannelsMeta(list: List<FlowChannel>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("slug", it.slug)
                    .put("name", it.name)
                    .put("theme", it.colorTheme)
                    .put("thumb", it.thumbnailUrl ?: "")
            )
        }
        prefs.saveCachedChannelsJson(arr.toString())
    }

    private fun loadChannelsMeta(): List<FlowChannel> {
        val raw = prefs.getCachedChannelsJson() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val theme = o.optString("theme", "gray")
                FlowChannel(
                    slug = o.getString("slug"),
                    name = o.getString("name"),
                    colorTheme = theme,
                    thumbnailUrl = o.optString("thumb").ifBlank { null },
                    accentColor = themeToColor(theme)
                )
            }
        }.getOrDefault(emptyList())
    }
}
