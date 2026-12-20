package com.flowtv.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.util.DisplayMetrics

/**
 * Automatically classifies the host Android device (Projector vs TV/Box vs Tablet)
 * and computes responsive layout column counts for 720p, 1080p, 4K, and tablets.
 */
object DeviceCapabilities {

    private val projectorPackageHints = listOf(
        "com.droidlogic.keystone",
        "com.wanbo.projector",
        "com.wanbo.keystone",
        "com.wanbo.settings",
        "com.xgimi",
        "com.formovie",
        "com.jmgo",
        "com.dangbei.keystone",
        "com.anker.nebula"
    )

    fun isProjector(context: Context): Boolean {
        val pm = context.packageManager
        val installed = runCatching {
            pm.getInstalledPackages(0).map { it.packageName.lowercase() }
        }.getOrDefault(emptyList())

        if (installed.any { pkg ->
                projectorPackageHints.any { hint -> pkg.startsWith(hint) } ||
                    pkg.contains("keystone") ||
                    pkg.contains("autofocus") ||
                    pkg.contains("projection")
            }
        ) {
            return true
        }

        val model = (android.os.Build.MODEL ?: "").lowercase()
        val brand = (android.os.Build.MANUFACTURER ?: "").lowercase()
        return model.contains("projector") ||
            model.contains("t6 max") ||
            model.contains("t2 max") ||
            brand.contains("wanbo") ||
            brand.contains("xgimi") ||
            brand.contains("formovie") ||
            brand.contains("jmgo")
    }

    fun isTouchOnlyTablet(context: Context): Boolean {
        val pm = context.packageManager
        val isTv = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val hasTouch = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        return !isTv && hasTouch
    }

    fun screenWidthDp(context: Context): Int {
        val dm: DisplayMetrics = context.resources.displayMetrics
        return (dm.widthPixels / dm.density).toInt()
    }

    fun allAppsColumns(context: Context): Int {
        val wDp = screenWidthDp(context)
        return when {
            wDp >= 1200 -> 5
            wDp >= 840 -> 4
            wDp >= 560 -> 3
            else -> 2
        }
    }

    fun channelsColumns(context: Context): Int {
        val wDp = screenWidthDp(context)
        return when {
            wDp >= 1150 -> 4
            wDp >= 720 -> 3
            else -> 2
        }
    }

    fun searchColumns(context: Context): Int {
        val wDp = screenWidthDp(context)
        return if (wDp >= 720) 3 else 2
    }

    fun isLandscape(context: Context): Boolean =
        context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun hasAnyHdmiSupport(context: Context): Boolean {
        val pm = context.packageManager
        val candidates = listOf(
            "com.droidlogic.tvinput",
            "com.amlogic.tvinput",
            "com.mediatek.wwtv.tvcenter",
            "com.sony.dtv.tvinput.external",
            "com.tcl.tv",
            "com.hisense.tv.inputs",
            "com.xiaomi.mitv.tvplayer",
            "com.realtek.tvinput",
            "com.android.tv"
        )
        return candidates.any { pkg ->
            pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null
        } || runCatching {
            val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as? android.media.tv.TvInputManager
            tim?.tvInputList?.any { it.isPassthroughInput } == true
        }.getOrDefault(false)
    }
}
