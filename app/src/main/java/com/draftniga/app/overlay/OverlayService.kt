package com.draftniga.app.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.draftniga.app.MainActivity
import com.draftniga.app.R
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.BundleRepository
import com.draftniga.app.data.Prefs
import com.draftniga.app.draft.DraftStore
import com.draftniga.app.scoring.DraftAnalysis
import com.draftniga.app.scoring.ScoringEngine
import com.draftniga.app.ui.components.HeroImages
import com.draftniga.app.ui.components.LocalBundle
import com.draftniga.app.ui.components.LocalEngine
import com.draftniga.app.ui.theme.DraftNigaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext





class OverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var prefs: Prefs
    private lateinit var host: OverlayHost

    private var bubbleView: ComposeView? = null
    private var panelView: ComposeView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var searchMode = false
    private var searchSavedY: Int? = null
    private var searchOrientation: Int? = null

    private val bundle = MutableStateFlow<BundleData?>(null)
    private val engine = MutableStateFlow<ScoringEngine?>(null)
    private val lens = MutableStateFlow<Int?>(null)
    private var lensRequest = 0
    private var startedForeground = false
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DraftStore.init(this)
        prefs = Prefs(this)
        lens.value = prefs.rankLens
        host = OverlayHost().apply { start() }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createChannel()
        startForegroundCompat()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "official_bundle_hash" || key == "last_sync_at") {
                HeroImages.clear()
                loadBundle()
            }
        }
        prefsListener = listener
        getSharedPreferences("draftniga", Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(listener)
        loadBundle()
    }

    private fun loadBundle() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { BundleRepository.load(this@OverlayService) }.getOrNull()
            }
            if (loaded != null) {
                
                
                val eng = withContext(Dispatchers.Default) {
                    ScoringEngine(loaded).also { it.model(prefs.rankLens) }
                }
                bundle.value = loaded
                engine.value = eng
                lens.value = prefs.rankLens
            }
        }
    }

    private fun setLens(next: Int?) {
        if (lens.value == next) return
        val request = ++lensRequest
        val eng = engine.value
        scope.launch {
            if (eng != null) {
                withContext(Dispatchers.Default) { runCatching { eng.model(next) } }
            }
            if (request != lensRequest) return@launch
            prefs.rankLens = next
            lens.value = next
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                if (panelView != null) closePanel() else openPanel()
                return START_STICKY
            }
            ACTION_UNDO -> {
                DraftStore.undo()
                return START_STICKY
            }
            ACTION_SHOW_PANEL -> {
                openPanel()
                return START_STICKY
            }
            ACTION_SHOW_BUBBLE -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                closePanel()
                return START_STICKY
            }
            ACTION_HIDE_PANEL -> {
                closePanel()
                return START_STICKY
            }
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        openPanel()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val orientation = newConfig.orientation
        panelView?.let { view ->
            val params = panelParams ?: return@let
            val (width, height) = panelSizePx()
            params.width = width
            params.height = height
            params.x = prefs.overlayPos(orientation, "panel_x") ?: defaultPanelX(width)
            
            
            params.y = if (searchMode) 0 else prefs.overlayPos(orientation, "panel_y") ?: dp(6)
            clampToScreen(params, width, height)
            runCatching { windowManager.updateViewLayout(view, params) }
        }
        bubbleView?.let { view ->
            val params = bubbleParams ?: return@let
            params.x = prefs.overlayPos(orientation, "bubble") ?: defaultBubbleX()
            params.y = prefs.overlayPos(orientation, "bubble_y") ?: dp(140)
            clampToScreen(params, bubbleSizePx(), bubbleSizePx())
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    override fun onDestroy() {
        prefsListener?.let {
            getSharedPreferences("draftniga", Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(it)
        }
        prefsListener = null
        scope.cancel()
        removeBubble()
        removePanel()
        runCatching { host.destroy() }
        super.onDestroy()
    }

    

    private fun openPanel() {
        if (panelView != null) {
            updatePanelLayout()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        removeBubble()
        val (width, height) = panelSizePx()
        val orientation = resources.configuration.orientation
        val params = WindowManager.LayoutParams(
            width,
            height,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.overlayPos(orientation, "panel_x") ?: defaultPanelX(width)
            y = prefs.overlayPos(orientation, "panel_y") ?: dp(6)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
            clampToScreen(this, width, height)
        }
        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachHost(this)
            isFocusable = true
            isFocusableInTouchMode = true
            setContent {
                val currentBundle by bundle.collectAsState()
                val currentEngine by engine.collectAsState()
                val currentLens by lens.collectAsState()
                val theme = prefs.theme
                val reduced = prefs.reducedMotion
                DraftNigaTheme(themeMode = theme, reducedMotion = reduced) {
                    CompositionLocalProvider(
                        LocalBundle provides currentBundle,
                        LocalEngine provides currentEngine,
                    ) {
                        OverlayPanel(
                            bundle = currentBundle,
                            engine = currentEngine,
                            lens = currentLens,
                            onLensChange = { setLens(it) },
                            onMinimize = { closePanel() },
                            onClose = { stopSelf() },
                            onOpenApp = { openApp() },
                            onDrag = { dx, dy ->
                                if (!searchMode) {
                                    params.x += dx.toInt()
                                    params.y += dy.toInt()
                                    clampToScreen(params, params.width, params.height)
                                    panelView?.let { runCatching { windowManager.updateViewLayout(it, params) } }
                                }
                            },
                            onDragEnd = {
                                if (!searchMode) {
                                    val currentOrientation = resources.configuration.orientation
                                    prefs.setOverlayPos(currentOrientation, "panel_x", params.x)
                                    prefs.setOverlayPos(currentOrientation, "panel_y", params.y)
                                }
                            },
                            onSearchModeChange = { enabled -> setSearchMode(enabled) },
                        )
                    }
                }
            }
        }
        try {
            windowManager.addView(view, params)
            panelView = view
            panelParams = params
            view.requestFocus()
            updateNotification()
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to add overlay panel", t)
            
            if (Settings.canDrawOverlays(this)) showBubble()
        }
    }

    private fun closePanel() {
        removePanel()
        if (Settings.canDrawOverlays(this)) showBubble()
        updateNotification()
    }

    private fun updatePanelLayout() {
        val view = panelView ?: return
        val params = panelParams ?: return
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun removePanel() {
        panelView?.let { runCatching { windowManager.removeView(it) } }
        panelView = null
        panelParams = null
        searchMode = false
        searchSavedY = null
        searchOrientation = null
    }

    private fun setSearchMode(enabled: Boolean) {
        if (searchMode == enabled) return
        val view = panelView
        val params = panelParams
        val currentOrientation = resources.configuration.orientation
        if (enabled) {
            searchMode = true
            searchSavedY = params?.y
            searchOrientation = currentOrientation
            if (view != null && params != null) {
                params.y = 0
                clampToScreen(params, params.width, params.height)
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        } else {
            searchMode = false
            val savedY = searchSavedY
            val savedOrientation = searchOrientation
            searchSavedY = null
            searchOrientation = null
            if (view != null && params != null) {
                params.y = if (savedOrientation == currentOrientation && savedY != null) {
                    savedY
                } else {
                    prefs.overlayPos(currentOrientation, "panel_y") ?: dp(6)
                }
                clampToScreen(params, params.width, params.height)
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
    }

    

    private fun showBubble() {
        if (bubbleView != null) return
        val size = bubbleSizePx()
        val orientation = resources.configuration.orientation
        val params = WindowManager.LayoutParams(
            size,
            size,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.overlayPos(orientation, "bubble") ?: defaultBubbleX()
            y = prefs.overlayPos(orientation, "bubble_y") ?: dp(140)
            clampToScreen(this, size, size)
        }
        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachHost(this)
            setContent {
                val draft by DraftStore.state.collectAsState()
                val currentBundle by bundle.collectAsState()
                val currentEngine by engine.collectAsState()
                val currentLens by lens.collectAsState()
                val analysis by produceState<DraftAnalysis?>(
                    initialValue = null,
                    draft,
                    currentBundle,
                    currentEngine,
                    currentLens,
                ) {
                    val b = currentBundle
                    val e = currentEngine
                    value = if (b == null || e == null) {
                        null
                    } else {
                        withContext(Dispatchers.Default) {
                            runCatching { e.analyze(draft, currentLens, 10) }.getOrNull()
                        }
                    }
                }
                val theme = prefs.theme
                val reduced = prefs.reducedMotion
                DraftNigaTheme(themeMode = theme, reducedMotion = reduced) {
                    OverlayBubble(
                        pA = analysis?.win?.pA?.toFloat(),
                        pickCount = draft.allyCount + draft.enemyCount,
                        topSuggestionKey = analysis?.suggestions?.firstOrNull()?.let { "${it.heroId}-${it.lane}" },
                        onTap = { openPanel() },
                        onDrag = { dx, dy ->
                            params.x += dx.toInt()
                            params.y += dy.toInt()
                            clampToScreen(params, size, size)
                            bubbleView?.let { runCatching { windowManager.updateViewLayout(it, params) } }
                        },
                        onDragEnd = {
                            val currentOrientation = resources.configuration.orientation
                            prefs.setOverlayPos(currentOrientation, "bubble", params.x)
                            prefs.setOverlayPos(currentOrientation, "bubble_y", params.y)
                        },
                    )
                }
            }
        }
        try {
            windowManager.addView(view, params)
            bubbleView = view
            bubbleParams = params
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to add overlay bubble", t)
        }
    }

    private fun removeBubble() {
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        bubbleParams = null
    }

    

    private fun attachHost(view: ComposeView) {
        view.setViewTreeLifecycleOwner(host)
        view.setViewTreeSavedStateRegistryOwner(host)
        view.setViewTreeViewModelStoreOwner(host)
    }

    private fun openApp() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("deprecation")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun panelSizePx(): Pair<Int, Int> {
        val metrics = resources.displayMetrics
        val margin = dp(6)
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        return if (screenW > screenH) {
            
            
            adaptiveSize(screenW, 0.76f, minDp = 440, maxDp = 640, margin = margin) to
                adaptiveSize(screenH, 0.82f, minDp = 280, maxDp = 480, margin = margin)
        } else {
            adaptiveSize(screenW, 0.90f, minDp = 300, maxDp = 460, margin = margin) to
                adaptiveSize(screenH, 0.74f, minDp = 380, maxDp = 780, margin = margin)
        }
    }

    



    private fun adaptiveSize(screen: Int, fraction: Float, minDp: Int, maxDp: Int, margin: Int): Int {
        val maxPx = (screen - margin * 2).coerceAtLeast(dp(160))
        val upper = minOf(dp(maxDp), maxPx)
        val lower = minOf(dp(minDp), upper)
        return (screen * fraction).toInt().coerceIn(lower, upper)
    }

    private fun defaultPanelX(width: Int): Int {
        val metrics = resources.displayMetrics
        return if (metrics.widthPixels > metrics.heightPixels) {
            (metrics.widthPixels - width - dp(6)).coerceAtLeast(0)
        } else {
            dp(6)
        }
    }

    private fun defaultBubbleX(): Int {
        val metrics = resources.displayMetrics
        return (metrics.widthPixels - bubbleSizePx() - dp(8)).coerceAtLeast(0)
    }

    private fun clampToScreen(params: WindowManager.LayoutParams, width: Int, height: Int) {
        val metrics = resources.displayMetrics
        val maxX = (metrics.widthPixels - width).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - height).coerceAtLeast(0)
        params.x = params.x.coerceIn(0, maxX)
        params.y = params.y.coerceIn(0, maxY)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun bubbleSizePx(): Int = dp(60)

    

    private fun startForegroundCompat() {
        if (startedForeground) return
        startedForeground = true
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            startForeground(NOTIF_ID, notification, type)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(action: String, request: Int): PendingIntent = PendingIntent.getService(
            this,
            request,
            Intent(this, OverlayService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("DraftNIGA overlay")
            .setContentText(if (panelView != null) "Draft cockpit open" else "Bubble ready")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Undo", action(ACTION_UNDO, 1))
            .addAction(0, if (panelView != null) "Bubble" else "Panel", action(ACTION_TOGGLE, 2))
            .addAction(0, "Stop", action(ACTION_STOP, 3))
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.notify(NOTIF_ID, buildNotification()) }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Overlay",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Manual draft overlay controls"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "OverlayService"
        const val ACTION_STOP = "com.draftniga.app.overlay.STOP"
        const val ACTION_TOGGLE = "com.draftniga.app.overlay.TOGGLE"
        const val ACTION_UNDO = "com.draftniga.app.overlay.UNDO"
        const val ACTION_SHOW_PANEL = "com.draftniga.app.overlay.SHOW_PANEL"
        const val ACTION_SHOW_BUBBLE = "com.draftniga.app.overlay.SHOW_BUBBLE"
        const val ACTION_HIDE_PANEL = "com.draftniga.app.overlay.HIDE_PANEL"
        private const val CHANNEL_ID = "draftniga_overlay"
        private const val NOTIF_ID = 4102

        fun start(context: Context, showPanel: Boolean = true) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = if (showPanel) ACTION_SHOW_PANEL else ACTION_SHOW_BUBBLE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startBubble(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_SHOW_BUBBLE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, OverlayService::class.java).setAction(ACTION_STOP))
            context.stopService(Intent(context, OverlayService::class.java))
        }

        fun togglePeek(context: Context) {
            context.startService(Intent(context, OverlayService::class.java).setAction(ACTION_TOGGLE))
        }
    }
}
