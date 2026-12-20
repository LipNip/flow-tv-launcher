package com.flowtv.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.media.tv.TvInputManager
import android.provider.Settings
import com.flowtv.launcher.R

class AppRepository(private val context: Context) {
    private val pm: PackageManager = context.packageManager

    fun computePackagesSignature(): String {
        val tvIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val mobIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pkgs = sortedSetOf<String>()
        pm.queryIntentActivities(tvIntent, 0).forEach { it.activityInfo?.packageName?.let(pkgs::add) }
        pm.queryIntentActivities(mobIntent, 0).forEach { it.activityInfo?.packageName?.let(pkgs::add) }
        return pkgs.joinToString(",")
    }

    /**
     * Loads all launchable apps on Android 9 TV (both LEANBACK_LAUNCHER and standard LAUNCHER),
     * excluding our own launcher package. Extracts each app's real dominant brand color.
     */
    fun loadInstalledApps(): List<AppEntry> {
        val byPkg = LinkedHashMap<String, ResolveInfo>()

        val tvIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        pm.queryIntentActivities(tvIntent, 0).forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg != context.packageName) byPkg[pkg] = info
        }

        val mobileIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(mobileIntent, 0).forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg != context.packageName && !byPkg.containsKey(pkg)) byPkg[pkg] = info
        }

        return byPkg.values.map { info ->
            val pkg = info.activityInfo.packageName
            val rawLabel = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
            val palette = curatedPalette(pkg, rawLabel)
                ?: AppColorExtractor.extractPalette(pkg, icon)
                ?: Triple(Color.parseColor("#334155"), Color.parseColor("#0F172A"), Color.parseColor("#64748B"))

            AppEntry(
                id = "pkg:$pkg",
                label = friendlyLabel(pkg, rawLabel),
                packageName = pkg,
                category = categoryForPackage(pkg, rawLabel),
                subtitle = subtitleForPackage(pkg, rawLabel),
                badge = badgeForPackage(pkg, rawLabel),
                meta = pkg,
                gradientStart = palette.first,
                gradientEnd = palette.second,
                auraColor = palette.third,
                customIconRes = customIconForPackage(pkg, rawLabel),
                iconDrawable = icon,
                installed = true
            )
        }.sortedBy { it.label.lowercase() }
    }

    fun buildDefaultDockIds(installed: List<AppEntry>): List<String> {
        val result = mutableListOf<String>()

        fun pickFirst(predicate: (AppEntry) -> Boolean): AppEntry? =
            installed.firstOrNull { predicate(it) && it.id !in result }

        val yt = pickFirst { isCobaltYouTube(it.packageName, it.label) }
            ?: pickFirst { isSmartTube(it.packageName, it.label) }
            ?: pickFirst { it.packageName?.contains("youtube", true) == true }
        yt?.let { result.add(it.id) } ?: result.add("virtual:youtube")

        val tw = pickFirst {
            val p = it.packageName.orEmpty().lowercase()
            p.contains("twitch") || it.label.contains("twitch", true) || p.contains("s0und") || p.contains("purple")
        }
        tw?.let { result.add(it.id) } ?: result.add("virtual:twitch")

        val media = pickFirst {
            val p = it.packageName.orEmpty().lowercase()
            p.contains("netflix") || p.contains("lampa") || p.contains("kodi") || p.contains("plex") || p.contains("megogo") || p.contains("disney")
        }
        media?.let { result.add(it.id) }

        val extra = pickFirst {
            val p = it.packageName.orEmpty().lowercase()
            p.contains("spotify") || p.contains("music") || p.contains("vlc") || p.contains("mxtech")
        }
        extra?.let { result.add(it.id) }

        if (DeviceCapabilities.hasAnyHdmiSupport(context)) {
            result.add("action:hdmi")
        }
        if (DeviceCapabilities.isProjector(context)) {
            result.add("action:focus")
        } else {
            // On regular TVs / boxes / tablets fill remaining dock slots with popular apps or Settings
            val more = pickFirst {
                val p = it.packageName.orEmpty().lowercase()
                p.contains("netflix") || p.contains("plex") || p.contains("primevideo") || p.contains("hulu") || p.contains("disney") || p.contains("browser") || p.contains("chrome")
            }
            more?.let { result.add(it.id) }
            if (result.size < PrefsStore.MAX_DOCK_APPS) {
                result.add("action:settings")
            }
        }

        return result.distinct().take(PrefsStore.MAX_DOCK_APPS)
    }

    fun resolveEntry(id: String, installed: List<AppEntry>): AppEntry? {
        if (id == "portal:apps") return allAppsPortal()
        if (id == "action:hdmi") return hdmiActionEntry()
        if (id == "action:focus") return focusActionEntry()
        if (id == "action:settings") return settingsActionEntry()
        if (id == "virtual:youtube") {
            return installed.firstOrNull { isCobaltYouTube(it.packageName, it.label) }
                ?: installed.firstOrNull { isSmartTube(it.packageName, it.label) }
                ?: installed.firstOrNull { it.packageName?.contains("youtube", true) == true }
                ?: missingYouTubeEntry()
        }
        if (id == "virtual:twitch") {
            return installed.firstOrNull { it.packageName?.contains("twitch", true) == true || it.label.contains("twitch", true) }
                ?: missingTwitchEntry()
        }
        return installed.firstOrNull { it.id == id }
    }

    fun allAppsPortal() = AppEntry(
        id = "portal:apps",
        label = Strings.appsPortal,
        packageName = null,
        category = Strings.appsPortal,
        subtitle = Strings.portalSub,
        badge = "APK",
        meta = "Android ${android.os.Build.VERSION.RELEASE}",
        gradientStart = Color.parseColor("#64748B"),
        gradientEnd = Color.parseColor("#1E293B"),
        auraColor = Color.parseColor("#94A3B8"),
        customIconRes = R.drawable.ic_grid,
        isPortal = true,
        specialAction = SpecialAction.ALL_APPS
    )

    fun hdmiActionEntry() = AppEntry(
        id = "action:hdmi",
        label = Strings.hdmiLabel,
        packageName = null,
        category = Strings.tagSignal,
        subtitle = Strings.hdmiSub,
        badge = Strings.lowLatency,
        meta = Strings.hdmiFull,
        gradientStart = Color.parseColor("#2563EB"),
        gradientEnd = Color.parseColor("#0F2A6B"),
        auraColor = Color.parseColor("#3B82F6"),
        customIconRes = R.drawable.ic_hdmi,
        specialAction = SpecialAction.HDMI_INPUT
    )

    fun focusActionEntry() = AppEntry(
        id = "action:focus",
        label = Strings.focusLabel,
        packageName = null,
        category = Strings.tagOptics,
        subtitle = Strings.focusSub,
        badge = Strings.tagOptics,
        meta = Strings.focusFull,
        gradientStart = Color.parseColor("#0D9488"),
        gradientEnd = Color.parseColor("#064E3B"),
        auraColor = Color.parseColor("#2DD4BF"),
        customIconRes = R.drawable.ic_focus,
        specialAction = SpecialAction.PROJECTOR_FOCUS
    )

    fun settingsActionEntry() = AppEntry(
        id = "action:settings",
        label = Strings.systemLabel,
        packageName = null,
        category = "Android",
        subtitle = Strings.settingsSub,
        badge = "Android",
        meta = Strings.androidSettings,
        gradientStart = Color.parseColor("#475569"),
        gradientEnd = Color.parseColor("#0F172A"),
        auraColor = Color.parseColor("#94A3B8"),
        customIconRes = R.drawable.ic_settings,
        specialAction = SpecialAction.SYSTEM_SETTINGS
    )

    private fun missingYouTubeEntry() = AppEntry(
        id = "virtual:youtube",
        label = "YouTube",
        packageName = null,
        category = "Video",
        subtitle = Strings.ytSubCobalt,
        badge = Strings.notInstalled,
        meta = "TizenTube Cobalt",
        gradientStart = Color.parseColor("#FF2E54"),
        gradientEnd = Color.parseColor("#991B1B"),
        auraColor = Color.parseColor("#FF375F"),
        customIconRes = R.drawable.ic_youtube,
        installed = false
    )

    private fun missingTwitchEntry() = AppEntry(
        id = "virtual:twitch",
        label = "Twitch",
        packageName = null,
        category = "Live",
        subtitle = Strings.twitchSub,
        badge = Strings.notInstalled,
        meta = "Twitch",
        gradientStart = Color.parseColor("#9146FF"),
        gradientEnd = Color.parseColor("#4C1D95"),
        auraColor = Color.parseColor("#A855F7"),
        customIconRes = R.drawable.ic_twitch,
        installed = false
    )

    fun launchApp(entry: AppEntry): LaunchResult {
        if (entry.specialAction != null) {
            return when (entry.specialAction) {
                SpecialAction.HDMI_INPUT -> launchHdmi()
                SpecialAction.PROJECTOR_FOCUS -> launchProjectorSettings()
                SpecialAction.SYSTEM_SETTINGS -> launchIntentSafe(Intent(Settings.ACTION_SETTINGS))
                SpecialAction.ALL_APPS -> LaunchResult.Handled
            }
        }
        val pkg = entry.packageName ?: return LaunchResult.Missing("${entry.label} ще не встановлено")
        val launch = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            ?: return LaunchResult.Missing("Не вдалося запустити ${entry.label}")
        return launchIntentSafe(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun launchHdmi(): LaunchResult {
        runCatching {
            val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            val hdmiInput = tim?.tvInputList?.firstOrNull {
                it.isPassthroughInput && (it.id.contains("hdmi", true) || it.loadLabel(context).toString().contains("hdmi", true))
            }
            if (hdmiInput != null) {
                val uri = android.media.tv.TvContract.buildChannelUriForPassthroughInput(hdmiInput.id)
                val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(pm) != null) return launchIntentSafe(intent)
            }
        }
        val candidatePkgs = listOf(
            "com.droidlogic.tvinput",
            "com.amlogic.tvinput",
            "com.sony.dtv.tvinput.external",
            "com.mediatek.wwtv.tvcenter",
            "com.tcl.tv",
            "com.hisense.tv.inputs",
            "com.xiaomi.mitv.tvplayer",
            "com.realtek.tvinput",
            "com.wanbo.hdmi",
            "com.tw.tv",
            "com.android.tv",
            "com.softwinner.hdmi"
        )
        for (pkg in candidatePkgs) {
            val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            if (i != null) return launchIntentSafe(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return launchIntentSafe(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun launchProjectorSettings(): LaunchResult {
        val candidates = listOf(
            "com.droidlogic.keystone",
            "com.wanbo.projector",
            "com.wanbo.keystone",
            "com.wanbo.settings",
            "com.droidlogic.tv.settings",
            "com.mstar.android.tv.dispsettings",
            "com.tv.setting"
        )
        for (pkg in candidates) {
            val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            if (i != null) return launchIntentSafe(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        val matched = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN), 0).firstOrNull { info ->
            val p = info.activityInfo.packageName.lowercase()
            p.contains("keystone") || p.contains("projection") || p.contains("wanbo") || p.contains("autofocus")
        }
        if (matched != null) {
            val i = Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(matched.activityInfo.packageName, matched.activityInfo.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return launchIntentSafe(i)
        }
        return launchIntentSafe(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun launchIntentSafe(intent: Intent): LaunchResult {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            LaunchResult.Launched
        } catch (e: Exception) {
            LaunchResult.Missing(e.localizedMessage ?: "Не вдалося відкрити")
        }
    }

    private fun isCobaltYouTube(pkg: String?, label: String): Boolean {
        val p = pkg.orEmpty().lowercase()
        val l = label.lowercase()
        return p.contains("cobalt") || p.contains("tizentube") || l.contains("tizentube")
    }

    private fun isSmartTube(pkg: String?, label: String): Boolean {
        val p = pkg.orEmpty().lowercase()
        val l = label.lowercase()
        return p.contains("smarttube") || p.contains("teamsmart.videomanager") || l.contains("smarttube")
    }

    private fun friendlyLabel(pkg: String, raw: String): String = when {
        isCobaltYouTube(pkg, raw) -> "YouTube"
        isSmartTube(pkg, raw) -> "SmartTube"
        pkg == "com.google.android.youtube.tv" -> "YouTube TV"
        pkg.contains("twitch", true) -> "Twitch"
        pkg == "com.megogo.application" -> "MEGOGO"
        pkg == "com.mxtech.videoplayer.ad" -> "MX Player"
        else -> raw
    }

    private fun badgeForPackage(pkg: String, label: String): String = when {
        isCobaltYouTube(pkg, label) -> Strings.ytBadgeCobalt
        isSmartTube(pkg, label) -> Strings.ytBadgeSmart
        pkg == "com.google.android.youtube.tv" -> Strings.ytBadgeOfficial
        pkg.contains("twitch", true) -> Strings.twitchBadge
        pkg.contains("netflix", true) -> Strings.netflixBadge
        pkg.contains("kodi", true) || pkg.contains("plex", true) || pkg.contains("lampa", true) -> Strings.mediaCenterBadge
        else -> Strings.appBadge
    }

    private fun categoryForPackage(pkg: String, label: String): String = when {
        isCobaltYouTube(pkg, label) || isSmartTube(pkg, label) || pkg.contains("youtube", true) -> "Відео"
        pkg.contains("twitch", true) -> "Стріми"
        pkg.contains("netflix", true) || pkg.contains("plex", true) || pkg.contains("kodi", true) || pkg.contains("lampa", true) || pkg.contains("megogo", true) || pkg.contains("disney", true) || pkg.contains("hulu", true) || pkg.contains("primevideo", true) -> "Кіно"
        pkg.contains("spotify", true) || pkg.contains("music", true) -> "Аудіо"
        pkg.contains("vlc", true) || pkg.contains("mxtech", true) || pkg.contains("videoplayer", true) -> "Плеєр"
        pkg.contains("geforcenow", true) || pkg.contains("games", true) -> "Ігри"
        pkg.contains("settings", true) -> "Система"
        else -> "Програма"
    }

    private fun subtitleForPackage(pkg: String, label: String): String = when {
        isCobaltYouTube(pkg, label) -> Strings.ytSubCobalt
        isSmartTube(pkg, label) -> Strings.ytSubSmart
        pkg.contains("twitch", true) -> Strings.twitchSub
        pkg.contains("netflix", true) -> Strings.netflixBadge
        pkg.contains("kodi", true) -> Strings.mediaCenterBadge
        else -> Strings.installedSub
    }

    private fun customIconForPackage(pkg: String, label: String): Int? = when {
        isCobaltYouTube(pkg, label) || isSmartTube(pkg, label) || pkg.contains("youtube", true) -> R.drawable.ic_youtube
        pkg.contains("twitch", true) -> R.drawable.ic_twitch
        pkg.contains("settings", true) -> R.drawable.ic_settings
        else -> null
    }

    /**
     * Exact curated brand colors for well-known apps.
     * Any app NOT listed here automatically falls back to `AppColorExtractor`
     * which samples the real dominant color from its actual icon bitmap.
     */
    private fun curatedPalette(pkg: String, label: String): Triple<Int, Int, Int>? {
        val p = pkg.lowercase()
        val l = label.lowercase()
        return when {
            isCobaltYouTube(p, l) || isSmartTube(p, l) || p.contains("youtube") ->
                Triple(Color.parseColor("#FF2E54"), Color.parseColor("#991B1B"), Color.parseColor("#FF375F"))
            p.contains("twitch") ->
                Triple(Color.parseColor("#9146FF"), Color.parseColor("#4C1D95"), Color.parseColor("#A855F7"))
            p.contains("netflix") ->
                Triple(Color.parseColor("#D90B17"), Color.parseColor("#3B0509"), Color.parseColor("#EF4444"))
            p.contains("mxtech") ->
                Triple(Color.parseColor("#2196F3"), Color.parseColor("#0D47A1"), Color.parseColor("#38BDF8"))
            p.contains("kodi") ->
                Triple(Color.parseColor("#17B2E7"), Color.parseColor("#0C4A6E"), Color.parseColor("#38BDF8"))
            p.contains("disney") ->
                Triple(Color.parseColor("#0E5BD8"), Color.parseColor("#061E4A"), Color.parseColor("#3B82F6"))
            p.contains("primevideo") || p.contains("avod") ->
                Triple(Color.parseColor("#00A8E1"), Color.parseColor("#064B6B"), Color.parseColor("#38BDF8"))
            p.contains("hulu") ->
                Triple(Color.parseColor("#1CE783"), Color.parseColor("#064E3B"), Color.parseColor("#34D399"))
            p.contains("geforcenow") ->
                Triple(Color.parseColor("#76B900"), Color.parseColor("#2B4400"), Color.parseColor("#84CC16"))
            p.contains("megogo") ->
                Triple(Color.parseColor("#1A8E96"), Color.parseColor("#082E34"), Color.parseColor("#2DD4BF"))
            p.contains("spotify") ->
                Triple(Color.parseColor("#1DB954"), Color.parseColor("#0A4A22"), Color.parseColor("#22C55E"))
            p.contains("tubitv") ->
                Triple(Color.parseColor("#FA382F"), Color.parseColor("#450A0A"), Color.parseColor("#FB7185"))
            p.contains("vlc") ->
                Triple(Color.parseColor("#F97316"), Color.parseColor("#7C2D12"), Color.parseColor("#FB923C"))
            p.contains("plex") ->
                Triple(Color.parseColor("#E5A00D"), Color.parseColor("#543800"), Color.parseColor("#FACC15"))
            p.contains("overseas.store") ->
                Triple(Color.parseColor("#7C3AED"), Color.parseColor("#3B0764"), Color.parseColor("#A78BFA"))
            p.contains("filemanager") ->
                Triple(Color.parseColor("#F59E0B"), Color.parseColor("#78350F"), Color.parseColor("#FBBF24"))
            p.contains("tvwebbrowser") ->
                Triple(Color.parseColor("#4F46E5"), Color.parseColor("#1E1B4B"), Color.parseColor("#818CF8"))
            p.contains("android.chrome") ->
                Triple(Color.parseColor("#2563EB"), Color.parseColor("#0E3A6B"), Color.parseColor("#38BDF8"))
            p.contains("android.vending") ->
                Triple(Color.parseColor("#10B981"), Color.parseColor("#064E3B"), Color.parseColor("#34D399"))
            p.contains("eshare") ->
                Triple(Color.parseColor("#DC2626"), Color.parseColor("#590D0D"), Color.parseColor("#F87171"))
            p.contains("eairplay") ->
                Triple(Color.parseColor("#0284C7"), Color.parseColor("#082F49"), Color.parseColor("#38BDF8"))
            p.contains("settings") ->
                Triple(Color.parseColor("#475569"), Color.parseColor("#0F172A"), Color.parseColor("#94A3B8"))
            else -> null // Auto-extract real dominant color from the app's icon bitmap!
        }
    }
}

sealed class LaunchResult {
    data object Launched : LaunchResult()
    data object Handled : LaunchResult()
    data class Missing(val message: String) : LaunchResult()
}
