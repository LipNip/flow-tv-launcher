package com.flowtv.launcher.ui

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flowtv.launcher.FlowApp
import com.flowtv.launcher.R
import com.flowtv.launcher.data.AppEntry
import com.flowtv.launcher.data.AppRepository
import com.flowtv.launcher.data.DeviceCapabilities
import com.flowtv.launcher.data.FlowTvRepository
import com.flowtv.launcher.data.HaStatus
import com.flowtv.launcher.data.HomeAssistantClient
import com.flowtv.launcher.data.LaunchResult
import com.flowtv.launcher.data.PrefsStore
import com.flowtv.launcher.data.RoomTelemetry
import com.flowtv.launcher.data.SmartCard
import com.flowtv.launcher.data.SmartShelfEngine
import com.flowtv.launcher.data.SpecialAction
import com.flowtv.launcher.data.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var prefs: PrefsStore
    private lateinit var appRepo: AppRepository
    private lateinit var flowRepo: FlowTvRepository
    private lateinit var haClient: HomeAssistantClient
    private lateinit var smartShelf: SmartShelfEngine
    private lateinit var imageLoader: ImageLoader
    private lateinit var flowController: FlowBackdropController
    private lateinit var glassEngine: LiquidGlassEngine

    private var isProjectorDevice = true
    private var hasHdmiDevice = true

    private var installedApps: List<AppEntry> = emptyList()
    private var dockEntries: List<AppEntry> = emptyList()
    private var lastPackagesSignature: String = ""
    private var lastFocusedDockPos: Int = 0
    private var activeHeroEntry: AppEntry? = null
    private var latestTelemetry: RoomTelemetry = RoomTelemetry()
    private var haPollJob: Job? = null
    private var toastHideRunnable: Runnable? = null
    private var isAmbientMode = false

    // Adapters
    private lateinit var dockAdapter: DockAdapter
    private lateinit var shelfAdapter: ShelfAdapter
    private lateinit var allAppsAdapter: AllAppsAdapter
    private lateinit var searchAdapter: AllAppsAdapter
    private lateinit var channelsAdapter: ChannelsAdapter

    // Views
    private lateinit var rootContainer: View
    private lateinit var uiChrome: View
    private lateinit var cinemaScrim: View
    private lateinit var adaptiveDimVeil: View
    private lateinit var dockContainer: LiquidGlassDockLayout
    private lateinit var dockRecycler: RecyclerView
    private lateinit var shelfRecycler: RecyclerView
    private lateinit var heroContent: View
    private lateinit var heroBadge: TextView
    private lateinit var heroMeta: TextView
    private lateinit var heroIconContainer: View
    private lateinit var heroIcon: ImageView
    private lateinit var heroTitle: TextView
    private lateinit var heroSubtitle: TextView
    private lateinit var heroPrimaryBtn: TextView
    private lateinit var heroSecondaryBtn: TextView

    // Top bar
    private lateinit var haPill: LiquidGlassPillLayout
    private lateinit var flowMiniBar: LiquidGlassPillLayout
    private lateinit var haTempText: TextView
    private lateinit var haHumText: TextView
    private lateinit var haLuxText: TextView
    private lateinit var haPressText: TextView
    private lateinit var btnFlowChannelName: TextView
    private lateinit var btnFlowPause: ImageButton
    private lateinit var btnFlowNext: ImageButton
    private lateinit var btnSearch: ImageButton
    private lateinit var btnControl: ImageButton
    private lateinit var btnAmbient: ImageButton
    private lateinit var ambientExitPill: View
    private lateinit var ambientHaText: TextView
    private lateinit var toastPill: TextView

    // Overlays
    private lateinit var appsOverlay: View
    private lateinit var allAppsTitle: TextView
    private lateinit var allAppsRecycler: RecyclerView
    private lateinit var channelsOverlay: View
    private lateinit var channelsRecycler: RecyclerView
    private lateinit var channelsHeaderTitle: TextView
    private lateinit var haOverlay: View
    private lateinit var haModalTitle: TextView
    private lateinit var haStatusSubtitle: TextView
    private lateinit var haLblTemp: TextView
    private lateinit var haLblHum: TextView
    private lateinit var haLblLux: TextView
    private lateinit var haLblPress: TextView
    private lateinit var haModalTemp: TextView
    private lateinit var haModalHum: TextView
    private lateinit var haModalLux: TextView
    private lateinit var haModalPress: TextView
    private lateinit var haEntityToggleLabel: TextView
    private lateinit var inputHaUrl: EditText
    private lateinit var inputHaToken: EditText
    private lateinit var inputEntityTemp: EditText
    private lateinit var inputEntityHum: EditText
    private lateinit var inputEntityLux: EditText
    private lateinit var inputEntityPress: EditText
    private lateinit var btnSaveHa: TextView
    private lateinit var btnToggleAutoDim: TextView
    private lateinit var controlOverlay: View
    private lateinit var ctrlTitle: TextView
    private lateinit var ctrlFlowBgLabel: TextView
    private lateinit var ctrlPauseBtn: TextView
    private lateinit var ctrlNextBtn: TextView
    private lateinit var ctrlChannelsBtn: TextView
    private lateinit var ctrlBrightLabel: TextView
    private lateinit var ctrlScrimLabel: TextView
    private lateinit var ctrlHaBtn: TextView
    private lateinit var ctrlHdmiBtn: TextView
    private lateinit var ctrlFocusBtn: TextView
    private lateinit var ctrlGlassBtn: TextView
    private lateinit var ctrlLangBtn: TextView
    private lateinit var ctrlSettingsBtn: TextView
    private lateinit var searchOverlay: View
    private lateinit var inputSearch: EditText
    private lateinit var searchRecycler: RecyclerView

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        hideSystemBars()

        val app = application as FlowApp
        prefs = app.prefs
        Strings.setByCode(prefs.languageCode.ifBlank { null })

        isProjectorDevice = DeviceCapabilities.isProjector(this)
        hasHdmiDevice = DeviceCapabilities.hasAnyHdmiSupport(this)

        appRepo = AppRepository(this)
        flowRepo = FlowTvRepository(app.httpClient, prefs)
        haClient = HomeAssistantClient(app.httpClient, prefs)
        smartShelf = SmartShelfEngine(prefs)
        imageLoader = ImageLoader(this, app.httpClient, app.bitmapCache, uiScope)

        bindViews()
        setupLiquidGlass()
        applyLiquidGlassSurfaces()
        setupAdaptersAndLists()
        setupActions()

        flowController = FlowBackdropController(
            context = this,
            playerView = findViewById(R.id.flowPlayerView),
            snapshotView = findViewById(R.id.flowSnapshotView),
            repo = flowRepo,
            prefs = prefs,
            imageLoader = imageLoader,
            scope = uiScope,
            onStateChanged = { chName, paused, status ->
                btnFlowChannelName.text = chName
                btnFlowPause.setImageResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause)
                ctrlPauseBtn.text = if (paused) Strings.play else Strings.pause
                updateAmbientPillText()
                if (!status.isNullOrBlank()) showToast(status)
                glassEngine.refreshSoon(260L)
                refreshSmartShelf()
            }
        )
        flowController.onRenderedFirstFrameCallback {
            glassEngine.refreshSoon(90L)
        }

        applyLanguageStrings()
        reloadAppsAndDock(force = true)
        prefs.loadCachedTelemetry()?.let {
            latestTelemetry = it
            renderTelemetry(it)
        }
        applyScrimAndBrightness()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        reloadAppsAndDock(force = false)
        flowController.start()
        glassEngine.start()
        startHaRealtime()
        refreshSmartShelf()
        if (noOverlayOpen()) {
            if (!isAmbientMode) {
                uiChrome.visibility = View.VISIBLE
                uiChrome.alpha = 1f
                glassEngine.setOverlayPaused(false)
            }
            focusDockSlot(lastFocusedDockPos)
        }
    }

    override fun onPause() {
        super.onPause()
        glassEngine.stop()
        flowController.pause()
        haPollJob?.cancel()
        haClient.stopLiveStream()
    }

    override fun onDestroy() {
        haPollJob?.cancel()
        haClient.stopLiveStream()
        glassEngine.stop()
        flowController.release()
        uiScope.cancel()
        super.onDestroy()
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            appRepo.launchApp(appRepo.settingsActionEntry())
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event?.repeatCount == 0) event.startTracking()
            return true
        }
        if (isAmbientMode && keyCode in listOf(
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
            )
        ) {
            setAmbientMode(false)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event != null && event.isTracking && !event.isCanceled) {
                handleBackNavigation()
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleBackNavigation()
    }

    private fun handleBackNavigation() {
        when {
            isAmbientMode -> setAmbientMode(false)
            closeTopOverlay() -> Unit
            else -> focusDockSlot(0)
        }
    }

    private fun focusDockSlot(pos: Int) {
        val clamped = pos.coerceIn(0, (dockAdapter.itemCount - 1).coerceAtLeast(0))
        dockRecycler.post {
            dockRecycler.findViewHolderForAdapterPosition(clamped)?.itemView?.requestFocus()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        uiChrome = findViewById(R.id.uiChrome)
        cinemaScrim = findViewById(R.id.cinemaScrim)
        adaptiveDimVeil = findViewById(R.id.adaptiveDimVeil)
        dockContainer = findViewById(R.id.dockContainer)
        dockRecycler = findViewById(R.id.dockRecycler)
        shelfRecycler = findViewById(R.id.shelfRecycler)
        heroContent = findViewById(R.id.heroContent)
        heroBadge = findViewById(R.id.heroBadge)
        heroMeta = findViewById(R.id.heroMeta)
        heroIconContainer = findViewById(R.id.heroIconContainer)
        heroIcon = findViewById(R.id.heroIcon)
        heroTitle = findViewById(R.id.heroTitle)
        heroSubtitle = findViewById(R.id.heroSubtitle)
        heroPrimaryBtn = findViewById(R.id.heroPrimaryBtn)
        heroSecondaryBtn = findViewById(R.id.heroSecondaryBtn)

        haPill = findViewById(R.id.haPill)
        flowMiniBar = findViewById(R.id.flowMiniBar)
        haTempText = findViewById(R.id.haTempText)
        haHumText = findViewById(R.id.haHumText)
        haLuxText = findViewById(R.id.haLuxText)
        haPressText = findViewById(R.id.haPressText)
        btnFlowChannelName = findViewById(R.id.btnFlowChannelName)
        btnFlowPause = findViewById(R.id.btnFlowPause)
        btnFlowNext = findViewById(R.id.btnFlowNext)
        btnSearch = findViewById(R.id.btnSearch)
        btnControl = findViewById(R.id.btnControl)
        btnAmbient = findViewById(R.id.btnAmbient)
        ambientExitPill = findViewById(R.id.ambientExitPill)
        ambientHaText = findViewById(R.id.ambientHaText)
        toastPill = findViewById(R.id.toastPill)

        appsOverlay = findViewById(R.id.appsOverlay)
        allAppsTitle = findViewById(R.id.allAppsTitle)
        allAppsRecycler = findViewById(R.id.allAppsRecycler)
        channelsOverlay = findViewById(R.id.channelsOverlay)
        channelsRecycler = findViewById(R.id.channelsRecycler)
        channelsHeaderTitle = findViewById(R.id.channelsHeaderTitle)
        haOverlay = findViewById(R.id.haOverlay)
        haModalTitle = findViewById(R.id.haModalTitle)
        haStatusSubtitle = findViewById(R.id.haStatusSubtitle)
        haLblTemp = findViewById(R.id.haLblTemp)
        haLblHum = findViewById(R.id.haLblHum)
        haLblLux = findViewById(R.id.haLblLux)
        haLblPress = findViewById(R.id.haLblPress)
        haModalTemp = findViewById(R.id.haModalTemp)
        haModalHum = findViewById(R.id.haModalHum)
        haModalLux = findViewById(R.id.haModalLux)
        haModalPress = findViewById(R.id.haModalPress)
        haEntityToggleLabel = findViewById(R.id.haEntityToggleLabel)
        inputHaUrl = findViewById(R.id.inputHaUrl)
        inputHaToken = findViewById(R.id.inputHaToken)
        inputEntityTemp = findViewById(R.id.inputEntityTemp)
        inputEntityHum = findViewById(R.id.inputEntityHum)
        inputEntityLux = findViewById(R.id.inputEntityLux)
        inputEntityPress = findViewById(R.id.inputEntityPress)
        btnSaveHa = findViewById(R.id.btnSaveHa)
        btnToggleAutoDim = findViewById(R.id.btnToggleAutoDim)
        controlOverlay = findViewById(R.id.controlOverlay)
        ctrlTitle = findViewById(R.id.ctrlTitle)
        ctrlFlowBgLabel = findViewById(R.id.ctrlFlowBgLabel)
        ctrlPauseBtn = findViewById(R.id.ctrlPauseBtn)
        ctrlNextBtn = findViewById(R.id.ctrlNextBtn)
        ctrlChannelsBtn = findViewById(R.id.ctrlChannelsBtn)
        ctrlBrightLabel = findViewById(R.id.ctrlBrightLabel)
        ctrlScrimLabel = findViewById(R.id.ctrlScrimLabel)
        ctrlHaBtn = findViewById(R.id.ctrlHaBtn)
        ctrlHdmiBtn = findViewById(R.id.ctrlHdmiBtn)
        ctrlFocusBtn = findViewById(R.id.ctrlFocusBtn)
        ctrlGlassBtn = findViewById(R.id.ctrlGlassBtn)
        ctrlLangBtn = findViewById(R.id.ctrlLangBtn)
        ctrlSettingsBtn = findViewById(R.id.ctrlSettingsBtn)
        searchOverlay = findViewById(R.id.searchOverlay)
        inputSearch = findViewById(R.id.inputSearch)
        searchRecycler = findViewById(R.id.searchRecycler)
    }

    private fun setupLiquidGlass() {
        glassEngine = LiquidGlassEngine(
            playerView = findViewById(R.id.flowPlayerView),
            snapshotFallback = findViewById(R.id.flowSnapshotView)
        )
        glassEngine.enabled = prefs.liquidGlassEnabled

        dockContainer.attachRoot(rootContainer)
        dockContainer.glassEngine = glassEngine
        dockContainer.chromaticEnabled = prefs.liquidGlassEnabled

        haPill.rootRef = rootContainer
        haPill.glassEngine = glassEngine
        haPill.chromaticEnabled = prefs.liquidGlassEnabled

        flowMiniBar.rootRef = rootContainer
        flowMiniBar.glassEngine = glassEngine
        flowMiniBar.chromaticEnabled = prefs.liquidGlassEnabled
    }

    private fun applyLiquidGlassSurfaces() {
        ambientExitPill.background = GlassDrawable.pill(Color.argb(128, 12, 16, 26), Color.argb(80, 255, 255, 255), dp(99f), 2)
        toastPill.background = GlassDrawable.pill(Color.argb(210, 14, 18, 30), Color.argb(105, 255, 255, 255), dp(99f), 2)
        heroBadge.background = GlassDrawable.pill(Color.argb(145, 8, 10, 18), Color.argb(88, 255, 255, 255), dp(99f), 1)
        heroPrimaryBtn.setTextColor(Color.WHITE)
        heroSecondaryBtn.setTextColor(Color.WHITE)
        heroTitle.setTextColor(Color.WHITE)
        heroSubtitle.setTextColor(Color.argb(235, 240, 244, 255))
        heroMeta.setTextColor(Color.argb(228, 224, 232, 248))
        heroBadge.setTextColor(Color.WHITE)
        heroContent.alpha = 1f
        heroContent.translationY = 0f

        listOf(btnSearch, btnControl, btnAmbient).forEach { attachGlassFocus(it, dp(99f), scale = 1.07f) }
        listOf(
            heroPrimaryBtn, heroSecondaryBtn,
            findViewById<View>(R.id.btnCloseApps),
            findViewById<View>(R.id.btnShuffleFlow), findViewById<View>(R.id.btnCloseChannels),
            findViewById<View>(R.id.btnCloseHa), btnSaveHa, btnToggleAutoDim,
            findViewById<View>(R.id.btnCloseControl), ctrlPauseBtn, ctrlNextBtn, ctrlChannelsBtn,
            ctrlHaBtn, ctrlHdmiBtn, ctrlFocusBtn, ctrlGlassBtn, ctrlLangBtn, ctrlSettingsBtn,
            findViewById<View>(R.id.btnCloseSearch)
        ).forEach { attachGlassFocus(it, dp(16f), scale = 1.04f) }

        attachGlassFocus(btnFlowChannelName, dp(99f), compact = true, scale = 1.03f)
        attachGlassFocus(btnFlowPause, dp(99f), compact = true, scale = 1.05f)
        attachGlassFocus(btnFlowNext, dp(99f), compact = true, scale = 1.05f)

        // Live refracted focus highlight for HA pill
        haPill.setOnFocusChangeListener { v, focused ->
            haPill.isGlassFocused = focused
            Motion.springScale(v, if (focused) 1.035f else 1.0f, 0f)
        }

        appsOverlay.background = GlassDrawable.panel(0f)
        channelsOverlay.background = GlassDrawable.panel(0f)
        findViewById<View>(R.id.haCardContainer).background = GlassDrawable.panel(dp(28f))
        findViewById<View>(R.id.controlSheet).background = GlassDrawable.panel(dp(26f))
        findViewById<View>(R.id.searchCard).background = GlassDrawable.panel(dp(26f))

        listOf(R.id.haTileTemp, R.id.haTileHum, R.id.haTileLux, R.id.haTilePress).forEach { id ->
            findViewById<View>(id).background = GlassDrawable.pill(Color.argb(95, 255, 255, 255), Color.argb(48, 255, 255, 255), dp(18f), 1)
        }
        listOf(inputHaUrl, inputHaToken, inputEntityTemp, inputEntityHum, inputEntityLux, inputEntityPress).forEach { et ->
            et.background = GlassDrawable.pill(Color.argb(95, 0, 0, 0), Color.argb(66, 255, 255, 255), dp(12f), 2)
        }

        // Hide projector-only Focus shortcut in Control Center on non-projector TVs/boxes/tablets
        ctrlFocusBtn.visibility = if (isProjectorDevice) View.VISIBLE else View.GONE
        ctrlHdmiBtn.visibility = if (hasHdmiDevice) View.VISIBLE else View.GONE
    }

    private fun applyLanguageStrings() {
        heroSecondaryBtn.text = Strings.allAppsTitle
        allAppsTitle.text = Strings.allAppsTitle
        findViewById<TextView>(R.id.btnCloseApps).text = Strings.back
        findViewById<TextView>(R.id.btnCloseChannels).text = Strings.back
        findViewById<TextView>(R.id.btnCloseHa).text = Strings.back
        findViewById<TextView>(R.id.btnCloseControl).text = Strings.back
        findViewById<TextView>(R.id.btnCloseSearch).text = Strings.back
        inputSearch.hint = Strings.searchHint

        haModalTitle.text = Strings.haClimateTitle
        haLblTemp.text = Strings.temp
        haLblHum.text = Strings.humidity
        haLblLux.text = Strings.light
        haLblPress.text = Strings.pressure
        haEntityToggleLabel.text = Strings.sensorIdsHint
        btnSaveHa.text = Strings.saveAndRefresh
        btnToggleAutoDim.text = "${Strings.autoDim}: ${if (prefs.autoDimByLux) Strings.on else Strings.off}"

        ctrlTitle.text = Strings.controlCenter
        ctrlFlowBgLabel.text = Strings.flowBgLabel
        ctrlPauseBtn.text = if (::flowController.isInitialized && flowController.isPaused()) Strings.play else Strings.pause
        ctrlNextBtn.text = Strings.next
        ctrlChannelsBtn.text = Strings.channels
        ctrlBrightLabel.text = "${Strings.nightBrightness} · ${prefs.brightnessPercent}%"
        ctrlScrimLabel.text = "${Strings.textContrast} · ${prefs.scrimPercent}%"
        ctrlHaBtn.text = Strings.haClimateBtn
        ctrlHdmiBtn.text = Strings.hdmiFull
        ctrlFocusBtn.text = Strings.focusFull
        ctrlGlassBtn.text = Strings.glassMode + if (prefs.liquidGlassEnabled) Strings.glassLiquid else Strings.glassLite
        ctrlLangBtn.text = Strings.languageBtn
        ctrlSettingsBtn.text = Strings.androidSettings

        activeHeroEntry?.let { entry ->
            heroPrimaryBtn.text = if (entry.isPortal) Strings.openCatalog else "▶  ${Strings.open}"
        }
        renderTelemetry(latestTelemetry)
    }

    private fun attachGlassFocus(
        view: View,
        radius: Float,
        compact: Boolean = false,
        keepDarkBody: Boolean = false,
        scale: Float = 1.04f
    ) {
        fun style(focused: Boolean) {
            if (compact && !focused) {
                view.background = null
                if (view is TextView) view.setTextColor(Color.WHITE)
                if (view is ImageButton) view.setColorFilter(Color.WHITE)
                return
            }
            val bg = when {
                focused && !keepDarkBody -> Color.argb(244, 248, 250, 252)
                focused && keepDarkBody -> Color.argb(156, 38, 46, 68)
                else -> Color.argb(104, 14, 18, 30)
            }
            val border = if (focused) Color.argb(255, 255, 255, 255) else Color.argb(68, 255, 255, 255)
            view.background = GlassDrawable.pill(bg, border, radius, if (focused) 3 else 2)
            if (view is TextView && !keepDarkBody) {
                view.setTextColor(if (focused) Color.parseColor("#090B12") else Color.WHITE)
            }
            if (view is ImageButton) {
                view.setColorFilter(if (focused) Color.parseColor("#090B12") else Color.WHITE)
            }
        }
        style(view.hasFocus())
        view.setOnFocusChangeListener { v, focused ->
            style(focused)
            Motion.springScale(v, if (focused) scale else 1.0f, 0f)
        }
    }

    private fun setupAdaptersAndLists() {
        dockAdapter = DockAdapter(
            onFocused = { pos, entry, itemView ->
                lastFocusedDockPos = pos
                updateHero(entry)
                moveDockPillTo(itemView, entry.auraColor)
                applyMagneticNeighbors(pos)
            },
            onClicked = { pos, entry ->
                lastFocusedDockPos = pos
                handleLaunch(entry)
            }
        )
        dockRecycler.layoutManager = GridLayoutManager(this, 7)
        dockRecycler.adapter = dockAdapter

        shelfAdapter = ShelfAdapter { card -> handleSmartCardClick(card) }
        shelfRecycler.layoutManager = GridLayoutManager(this, 4)
        shelfRecycler.adapter = shelfAdapter

        allAppsAdapter = AllAppsAdapter(
            onLaunch = { entry ->
                closeTopOverlay()
                handleLaunch(entry)
            },
            onTogglePin = { entry -> togglePinInDock(entry) }
        )
        allAppsRecycler.layoutManager = GridLayoutManager(this, DeviceCapabilities.allAppsColumns(this))
        allAppsRecycler.adapter = allAppsAdapter

        searchAdapter = AllAppsAdapter(
            onLaunch = { entry ->
                closeTopOverlay()
                handleLaunch(entry)
            },
            onTogglePin = { entry -> togglePinInDock(entry) }
        )
        searchRecycler.layoutManager = GridLayoutManager(this, DeviceCapabilities.searchColumns(this))
        searchRecycler.adapter = searchAdapter

        channelsAdapter = ChannelsAdapter(imageLoader) { ch ->
            flowController.selectChannel(ch.slug)
            closeTopOverlay()
            showToast("Flow TV: ${ch.name}")
        }
        channelsRecycler.layoutManager = GridLayoutManager(this, DeviceCapabilities.channelsColumns(this))
        channelsRecycler.adapter = channelsAdapter
    }

    private fun setupActions() {
        haPill.setOnClickListener { openHaModal() }
        btnFlowChannelName.setOnClickListener { openChannelsModal() }
        btnFlowPause.setOnClickListener { flowController.togglePause() }
        btnFlowNext.setOnClickListener { flowController.nextVideo() }
        btnSearch.setOnClickListener { openSearchModal() }
        btnControl.setOnClickListener { openControlCenter() }
        btnAmbient.setOnClickListener { setAmbientMode(true) }
        ambientExitPill.setOnClickListener { setAmbientMode(false) }

        heroPrimaryBtn.setOnClickListener { activeHeroEntry?.let(::handleLaunch) }
        heroSecondaryBtn.setOnClickListener { openAllAppsModal() }

        findViewById<View>(R.id.btnCloseApps).setOnClickListener { closeTopOverlay() }
        findViewById<View>(R.id.btnCloseChannels).setOnClickListener { closeTopOverlay() }
        findViewById<View>(R.id.btnShuffleFlow).setOnClickListener {
            flowController.enableShuffleAll()
            closeTopOverlay()
            showToast("Flow TV: Shuffle All")
        }
        findViewById<View>(R.id.btnCloseHa).setOnClickListener { closeTopOverlay() }
        btnSaveHa.setOnClickListener {
            prefs.saveHaConfig(
                baseUrl = inputHaUrl.text.toString(),
                token = inputHaToken.text.toString(),
                tempEntity = inputEntityTemp.text.toString(),
                humidityEntity = inputEntityHum.text.toString(),
                luxEntity = inputEntityLux.text.toString(),
                pressureEntity = inputEntityPress.text.toString()
            )
            showToast(Strings.haSaved)
            startHaRealtime()
        }
        btnToggleAutoDim.setOnClickListener {
            prefs.autoDimByLux = !prefs.autoDimByLux
            btnToggleAutoDim.text = "${Strings.autoDim}: ${if (prefs.autoDimByLux) Strings.on else Strings.off}"
            applyScrimAndBrightness()
        }

        findViewById<View>(R.id.btnCloseControl).setOnClickListener { closeTopOverlay() }
        ctrlPauseBtn.setOnClickListener { flowController.togglePause() }
        ctrlNextBtn.setOnClickListener { flowController.nextVideo() }
        ctrlChannelsBtn.setOnClickListener {
            controlOverlay.visibility = View.GONE
            openChannelsModal()
        }
        ctrlHaBtn.setOnClickListener {
            controlOverlay.visibility = View.GONE
            openHaModal()
        }
        ctrlHdmiBtn.setOnClickListener {
            closeTopOverlay()
            handleLaunch(appRepo.hdmiActionEntry())
        }
        ctrlFocusBtn.setOnClickListener {
            closeTopOverlay()
            handleLaunch(appRepo.focusActionEntry())
        }
        ctrlGlassBtn.setOnClickListener {
            val next = !prefs.liquidGlassEnabled
            prefs.liquidGlassEnabled = next
            glassEngine.enabled = next
            dockContainer.chromaticEnabled = next
            haPill.chromaticEnabled = next
            flowMiniBar.chromaticEnabled = next
            dockContainer.invalidate()
            haPill.invalidate()
            flowMiniBar.invalidate()
            ctrlGlassBtn.text = Strings.glassMode + if (next) Strings.glassLiquid else Strings.glassLite
        }
        ctrlLangBtn.setOnClickListener {
            val next = if (Strings.current == Strings.Lang.UK) Strings.Lang.EN else Strings.Lang.UK
            Strings.current = next
            prefs.languageCode = next.code
            reloadAppsAndDock(force = true)
            applyLanguageStrings()
            refreshSmartShelf()
        }
        ctrlSettingsBtn.setOnClickListener {
            closeTopOverlay()
            handleLaunch(appRepo.settingsActionEntry())
        }

        val brightSeek = findViewById<SeekBar>(R.id.ctrlBrightSeek)
        brightSeek.progress = (prefs.brightnessPercent - 40).coerceIn(0, 60)
        brightSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.brightnessPercent = 40 + progress
                ctrlBrightLabel.text = "${Strings.nightBrightness} · ${prefs.brightnessPercent}%"
                applyScrimAndBrightness()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) = Unit
            override fun onStopTrackingTouch(sb: SeekBar?) = Unit
        })

        val scrimSeek = findViewById<SeekBar>(R.id.ctrlScrimSeek)
        scrimSeek.progress = (prefs.scrimPercent - 25).coerceIn(0, 105)
        scrimSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.scrimPercent = 25 + progress
                ctrlScrimLabel.text = "${Strings.textContrast} · ${prefs.scrimPercent}%"
                applyScrimAndBrightness()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) = Unit
            override fun onStopTrackingTouch(sb: SeekBar?) = Unit
        })

        findViewById<View>(R.id.btnCloseSearch).setOnClickListener { closeTopOverlay() }
        inputSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filterSearch(s?.toString().orEmpty())
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun reloadAppsAndDock(force: Boolean) {
        val sig = appRepo.computePackagesSignature()
        if (!force && sig == lastPackagesSignature && dockEntries.isNotEmpty()) {
            return
        }
        lastPackagesSignature = sig

        installedApps = appRepo.loadInstalledApps()
        val storedIds = prefs.getPinnedDockIds()
        val ids = if (storedIds.isEmpty()) {
            appRepo.buildDefaultDockIds(installedApps).also { prefs.setPinnedDockIds(it) }
        } else {
            storedIds
        }
        val resolved = ids.mapNotNull { appRepo.resolveEntry(it, installedApps) }.take(PrefsStore.MAX_DOCK_APPS)
        dockEntries = resolved + appRepo.allAppsPortal()
        val cols = dockEntries.size.coerceIn(1, 7)
        (dockRecycler.layoutManager as? GridLayoutManager)?.spanCount = cols
        dockAdapter.submit(dockEntries)

        if (dockEntries.isNotEmpty()) {
            val targetIdx = lastFocusedDockPos.coerceIn(0, dockEntries.lastIndex)
            updateHero(dockEntries[targetIdx])
            dockRecycler.post {
                dockRecycler.findViewHolderForAdapterPosition(targetIdx)?.itemView?.let { v ->
                    moveDockPillTo(v, dockEntries[targetIdx].auraColor)
                }
            }
        }
        refreshSmartShelf()
    }

    private fun updateHero(entry: AppEntry) {
        activeHeroEntry = entry
        heroBadge.text = entry.badge
        heroMeta.text = entry.meta
        heroTitle.text = entry.label
        heroSubtitle.text = entry.subtitle
        heroIconContainer.background = GlassDrawable.glossyTile(entry.gradientStart, entry.gradientEnd, dp(18f), false)
        heroIcon.bindAppArtwork(entry, vectorPadDp = 15f, cornerRadiusDp = 18f)
        heroPrimaryBtn.text = if (entry.isPortal) Strings.openCatalog else "▶  ${Strings.open}"
        Motion.glideHeroContent(heroContent)
    }

    private fun moveDockPillTo(tileView: View, auraColor: Int) {
        val centerX = tileView.left + dockRecycler.left + (tileView.width * 0.5f)
        val targetW = tileView.width * 1.14f
        val targetH = tileView.height * 1.14f
        dockContainer.moveActivePillTo(centerX, targetW, targetH, auraColor)
    }

    private fun applyMagneticNeighbors(focusedPos: Int) {
        for (i in 0 until dockAdapter.itemCount) {
            val vh = dockRecycler.findViewHolderForAdapterPosition(i) ?: continue
            val tile = vh.itemView.findViewById<View>(R.id.dockTileRoot) ?: continue
            if (i == focusedPos) continue
            val dist = kotlin.math.abs(i - focusedPos)
            if (dist == 1) {
                tile.elevation = dp(4f)
                Motion.springScale(tile, 1.03f, -dp(1.5f))
            } else {
                tile.elevation = 0f
                Motion.springScale(tile, 1.0f, 0f)
            }
        }
    }

    private fun refreshSmartShelf() {
        val cards = smartShelf.recommend(
            installed = installedApps,
            dockEntries = dockEntries,
            telemetry = latestTelemetry,
            flowRepo = flowRepo,
            activeChannelSlug = flowController.getActiveSlug(),
            isProjector = isProjectorDevice,
            hasHdmi = hasHdmiDevice
        )
        shelfAdapter.submit(cards)
    }

    private fun handleLaunch(entry: AppEntry) {
        if (entry.specialAction == SpecialAction.ALL_APPS || entry.isPortal) {
            openAllAppsModal()
            return
        }
        smartShelf.recordLaunch(entry.id)
        when (val res = appRepo.launchApp(entry)) {
            LaunchResult.Launched -> Unit
            LaunchResult.Handled -> Unit
            is LaunchResult.Missing -> showToast(res.message)
        }
    }

    private fun handleSmartCardClick(card: SmartCard) {
        when {
            card.openHaModal -> openHaModal()
            card.openChannelsModal -> openChannelsModal()
            card.targetFlowSlug != null -> {
                flowController.selectChannel(card.targetFlowSlug)
                showToast("Flow TV: ${card.title}")
            }
            card.specialAction != null -> {
                val e = when (card.specialAction) {
                    SpecialAction.HDMI_INPUT -> appRepo.hdmiActionEntry()
                    SpecialAction.PROJECTOR_FOCUS -> appRepo.focusActionEntry()
                    SpecialAction.SYSTEM_SETTINGS -> appRepo.settingsActionEntry()
                    SpecialAction.ALL_APPS -> appRepo.allAppsPortal()
                }
                handleLaunch(e)
            }
            card.targetAppId != null -> {
                val entry = appRepo.resolveEntry(card.targetAppId, installedApps)
                if (entry != null) handleLaunch(entry)
            }
        }
    }

    private fun togglePinInDock(entry: AppEntry) {
        val current = prefs.getPinnedDockIds().toMutableList()
        if (entry.id in current) {
            current.remove(entry.id)
            showToast("${entry.label} ${Strings.unpinned}")
        } else {
            if (current.size >= PrefsStore.MAX_DOCK_APPS) {
                showToast(Strings.dockFull)
                return
            }
            current.add(entry.id)
            showToast("${entry.label} ${Strings.pinned}")
        }
        prefs.setPinnedDockIds(current)
        reloadAppsAndDock(force = true)
        allAppsAdapter.submit(installedApps, current.toSet())
    }

    private fun startHaRealtime() {
        haClient.startLiveStream { updated ->
            mainHandler.post {
                latestTelemetry = updated
                renderTelemetry(updated)
                refreshSmartShelf()
            }
        }

        haPollJob?.cancel()
        haPollJob = uiScope.launch {
            while (isActive) {
                val t = haClient.fetchTelemetry()
                latestTelemetry = t
                renderTelemetry(t)
                refreshSmartShelf()
                delay(5_000L)
            }
        }
    }

    private fun renderTelemetry(t: RoomTelemetry) {
        val mm = Strings.mmHg
        val tempStr = t.temperatureC?.let { String.format(Locale.US, "%.2f°", it) } ?: "--.--°"
        val humStr = t.humidityPct?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--.--%"
        val luxStr = t.illuminanceLx?.let { String.format(Locale.US, "%.2f lx", it) } ?: "--.-- lx"
        val pressStr = t.pressureMmHg?.let { String.format(Locale.US, "%.2f %s", it, mm) } ?: "---.-- $mm"

        haTempText.text = tempStr
        haHumText.text = humStr
        haLuxText.text = luxStr
        haPressText.text = pressStr

        haModalTemp.text = tempStr
        haModalHum.text = humStr
        haModalLux.text = luxStr
        haModalPress.text = pressStr

        val prefix = when (t.status) {
            HaStatus.LIVE -> "● Live · "
            HaStatus.CACHED -> Strings.cached
            HaStatus.UNCONFIGURED -> Strings.noToken
            HaStatus.ERROR -> Strings.offline
            HaStatus.CONNECTING -> Strings.connecting
        }
        haStatusSubtitle.text = prefix + t.statusMessage
        updateAmbientPillText()
        applyScrimAndBrightness()
    }

    private fun updateAmbientPillText() {
        val mm = Strings.mmHg
        val parts = mutableListOf<String>()
        latestTelemetry.temperatureC?.let { parts += String.format(Locale.US, "%.2f°", it) }
        latestTelemetry.humidityPct?.let { parts += String.format(Locale.US, "%.2f%%", it) }
        latestTelemetry.illuminanceLx?.let { parts += String.format(Locale.US, "%.2f lx", it) }
        latestTelemetry.pressureMmHg?.let { parts += String.format(Locale.US, "%.2f %s", it, mm) }
        val ch = if (::flowController.isInitialized) flowController.getActiveName() else ""
        ambientHaText.text = when {
            parts.isNotEmpty() && ch.isNotEmpty() -> "${parts.joinToString(" · ")}   |   $ch"
            parts.isNotEmpty() -> parts.joinToString(" · ")
            else -> ch
        }
    }

    private fun applyScrimAndBrightness() {
        cinemaScrim.alpha = (prefs.scrimPercent / 100f).coerceIn(0.25f, 1.0f)
        val manualDim = ((100 - prefs.brightnessPercent) / 100f) * 0.65f
        val autoLuxDim = if (prefs.autoDimByLux) {
            val lux = latestTelemetry.illuminanceLx
            if (lux != null && lux < 15.0) (((15.0 - lux) / 15.0) * 0.14).toFloat() else 0f
        } else 0f
        adaptiveDimVeil.alpha = (manualDim + autoLuxDim).coerceIn(0f, 0.72f)
    }

    private fun setAmbientMode(enabled: Boolean) {
        isAmbientMode = enabled
        glassEngine.setOverlayPaused(enabled)
        if (enabled) {
            closeTopOverlay()
            uiChrome.animate().alpha(0f).setDuration(320L).withEndAction {
                uiChrome.visibility = View.INVISIBLE
            }.start()
            cinemaScrim.animate().alpha(0.10f).setDuration(420L).start()
            ambientExitPill.visibility = View.VISIBLE
            ambientExitPill.alpha = 0f
            ambientExitPill.animate().alpha(1f).setDuration(300L).start()
            ambientExitPill.requestFocus()
        } else {
            uiChrome.visibility = View.VISIBLE
            uiChrome.animate().alpha(1f).setDuration(280L).start()
            cinemaScrim.animate().alpha((prefs.scrimPercent / 100f).coerceIn(0.25f, 1.0f)).setDuration(320L).start()
            ambientExitPill.visibility = View.GONE
            focusDockSlot(lastFocusedDockPos)
        }
    }

    private fun openAllAppsModal() {
        glassEngine.setOverlayPaused(true)
        allAppsAdapter.submit(installedApps, prefs.getPinnedDockIds().toSet())
        uiChrome.animate().alpha(0f).setDuration(180L).start()
        Motion.fadeInScale(appsOverlay)
        allAppsRecycler.post { allAppsRecycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    private fun openChannelsModal() {
        glassEngine.setOverlayPaused(true)
        val existing = flowController.getChannels()
        channelsHeaderTitle.text = "${Strings.flowChannelsTitle} (${existing.size.takeIf { it > 0 } ?: 48})"
        channelsAdapter.submit(existing, flowController.getActiveSlug())
        uiChrome.animate().alpha(0f).setDuration(180L).start()
        Motion.fadeInScale(channelsOverlay)
        uiScope.launch {
            val fresh = flowController.refreshChannels()
            channelsHeaderTitle.text = "${Strings.flowChannelsTitle} (${fresh.size})"
            channelsAdapter.submit(fresh, flowController.getActiveSlug())
            channelsRecycler.post {
                channelsRecycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
            }
        }
    }

    private fun openHaModal() {
        glassEngine.setOverlayPaused(true)
        val cfg = prefs.getHaConfig()
        inputHaUrl.setText(cfg.baseUrl)
        inputHaToken.setText(cfg.token)
        inputEntityTemp.setText(cfg.tempEntity)
        inputEntityHum.setText(cfg.humidityEntity)
        inputEntityLux.setText(cfg.luxEntity)
        inputEntityPress.setText(cfg.pressureEntity)
        btnToggleAutoDim.text = "${Strings.autoDim}: ${if (prefs.autoDimByLux) Strings.on else Strings.off}"
        uiChrome.animate().alpha(0.18f).setDuration(180L).start()
        Motion.fadeInScale(haOverlay)
        findViewById<View>(R.id.btnCloseHa).requestFocus()
    }

    private fun openControlCenter() {
        glassEngine.setOverlayPaused(true)
        uiChrome.animate().alpha(0.28f).setDuration(180L).start()
        Motion.fadeInScale(controlOverlay)
        ctrlPauseBtn.requestFocus()
    }

    private fun openSearchModal() {
        glassEngine.setOverlayPaused(true)
        inputSearch.setText("")
        filterSearch("")
        uiChrome.animate().alpha(0.18f).setDuration(180L).start()
        Motion.fadeInScale(searchOverlay)
        inputSearch.requestFocus()
    }

    private fun filterSearch(query: String) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) installedApps.take(15)
        else installedApps.filter {
            it.label.lowercase().contains(q) || it.category.lowercase().contains(q) || it.meta.lowercase().contains(q)
        }
        searchAdapter.submit(list, prefs.getPinnedDockIds().toSet())
    }

    private fun noOverlayOpen(): Boolean =
        appsOverlay.visibility != View.VISIBLE &&
            channelsOverlay.visibility != View.VISIBLE &&
            haOverlay.visibility != View.VISIBLE &&
            controlOverlay.visibility != View.VISIBLE &&
            searchOverlay.visibility != View.VISIBLE

    private fun closeTopOverlay(): Boolean {
        val open = listOf(searchOverlay, controlOverlay, haOverlay, channelsOverlay, appsOverlay)
            .firstOrNull { it.visibility == View.VISIBLE } ?: return false
        Motion.fadeOutHide(open) {
            if (noOverlayOpen()) {
                if (!isAmbientMode) {
                    uiChrome.visibility = View.VISIBLE
                    uiChrome.animate().alpha(1f).setDuration(200L).start()
                    glassEngine.setOverlayPaused(false)
                }
                focusDockSlot(lastFocusedDockPos)
            }
        }
        return true
    }

    private fun showToast(text: String) {
        toastPill.text = text
        toastPill.visibility = View.VISIBLE
        toastPill.alpha = 0f
        toastPill.translationY = -dp(12f)
        toastPill.animate().alpha(1f).translationY(0f).setDuration(220L).start()
        toastHideRunnable?.let { mainHandler.removeCallbacks(it) }
        toastHideRunnable = Runnable {
            toastPill.animate().alpha(0f).translationY(-dp(8f)).setDuration(200L).withEndAction {
                toastPill.visibility = View.GONE
            }.start()
        }.also { mainHandler.postDelayed(it, 2200L) }
    }
}
