package com.draftniga.app

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.BundleRepository
import com.draftniga.app.data.BundleUpdater
import com.draftniga.app.data.DataSync
import com.draftniga.app.data.Prefs
import com.draftniga.app.data.SyncNotify
import com.draftniga.app.data.SyncProgressTracker
import com.draftniga.app.data.SyncScheduler
import com.draftniga.app.data.TierListSource
import com.draftniga.app.draft.DraftStore
import com.draftniga.app.scoring.ScoringEngine
import com.draftniga.app.ui.components.HeroImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DraftNigaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DraftStore.init(this)
        SyncScheduler.apply(this)
    }
}

data class SyncUiState(
    val running: Boolean = false,
    val progress: Float = 0f,
    val label: String = "",
    val message: String? = null,
    val ok: Boolean = true,
    val lastSyncAt: Long = 0L,
    val logs: List<String> = emptyList(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)

    private val _bundle = MutableStateFlow<BundleData?>(null)
    val bundle: StateFlow<BundleData?> = _bundle.asStateFlow()

    private val _engine = MutableStateFlow<ScoringEngine?>(null)
    val engine: StateFlow<ScoringEngine?> = _engine.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _lens = MutableStateFlow(prefs.rankLens)
    val lens: StateFlow<Int?> = _lens.asStateFlow()

    private val _theme = MutableStateFlow(prefs.theme)
    val theme: StateFlow<String> = _theme.asStateFlow()

    private val _reducedMotion = MutableStateFlow(prefs.reducedMotion)
    val reducedMotion: StateFlow<Boolean> = _reducedMotion.asStateFlow()

    private val _sync = MutableStateFlow(SyncUiState(lastSyncAt = prefs.lastSyncAt))
    val sync: StateFlow<SyncUiState> = _sync.asStateFlow()

    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    init {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            
            
            if (key == "last_sync_at" && !_sync.value.running) {
                HeroImages.clear()
                _sync.value = _sync.value.copy(lastSyncAt = prefs.lastSyncAt)
                viewModelScope.launch {
                    if (!_sync.value.running) tryLoad()
                }
            }
        }
        prefsListener = listener
        app.getSharedPreferences("draftniga", Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(listener)
        viewModelScope.launch {
            _loading.value = true
            val loaded = tryLoad()
            if (!loaded) {
                
                
                _error.value = null
                runSync(silent = false, initial = true)
            } else {
                _loading.value = false
                val now = System.currentTimeMillis()
                val interval = prefs.autoUpdateDays.coerceIn(1, 30) * 24L * 60L * 60L * 1000L
                val tierDue = now - prefs.tierListCheckedAt >= TierListSource.CHECK_INTERVAL_MS
                val officialDue = prefs.autoUpdateEnabled && now - prefs.officialCheckedAt >= interval
                if (tierDue || officialDue) {
                    runSync(silent = true)
                }
            }
        }
    }

    override fun onCleared() {
        prefsListener?.let {
            getApplication<Application>()
                .getSharedPreferences("draftniga", Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(it)
        }
        prefsListener = null
        super.onCleared()
    }

    fun reload() {
        viewModelScope.launch {
            _loading.value = true
            tryLoad()
            _loading.value = false
        }
    }

    
    fun retry() {
        if (_sync.value.running) return
        val app = getApplication<Application>()
        if (BundleRepository.hasUpdatedBundle(app)) {
            reload()
        } else {
            viewModelScope.launch {
                _loading.value = true
                _error.value = null
                runSync(silent = false, initial = true)
            }
        }
    }

    private suspend fun tryLoad(): Boolean {
        _error.value = null
        return try {
            val loaded = withContext(Dispatchers.IO) { BundleRepository.load(getApplication()) }
            val eng = withContext(Dispatchers.Default) {
                ScoringEngine(loaded).also { it.model(_lens.value) }
            }
            _bundle.value = loaded
            _engine.value = eng
            true
        } catch (t: Throwable) {
            _error.value = t.message ?: "data load failed"
            false
        }
    }

    fun setTierListUrl(url: String) {
        prefs.tierListUrl = TierListSource.normalizeUrl(url)
        prefs.tierListEtag = null
        prefs.tierListLastModified = null
        prefs.tierListCheckedAt = 0L
    }

    fun setAutoUpdate(enabled: Boolean, days: Int) {
        prefs.autoUpdateEnabled = enabled
        prefs.autoUpdateDays = days
        SyncScheduler.apply(getApplication(), reschedule = true)
    }

    
    fun syncNow() {
        if (_sync.value.running) return
        viewModelScope.launch { runSync(silent = false) }
    }

    
    fun redownloadImages() {
        if (_sync.value.running) return
        viewModelScope.launch { runSync(silent = false, forceImages = true) }
    }

    private suspend fun runSync(silent: Boolean, forceImages: Boolean = false, initial: Boolean = false) {
        if (_sync.value.running) return
        val app = getApplication<Application>()
        val live = !silent || initial
        val tracker = SyncProgressTracker()
        val startLabel = if (initial) "Downloading data…" else "Checking for updates…"
        if (live) tracker.append(startLabel)
        val prior = _sync.value
        _sync.value = if (live) {
            prior.copy(
                running = true,
                progress = 0f,
                label = startLabel,
                message = null,
                ok = true,
                logs = tracker.logs,
            )
        } else {
            prior.copy(
                running = true,
                progress = 0f,
                label = startLabel,
                message = null,
                ok = true,
            )
        }
        if (live) SyncNotify.showProgress(app, startLabel, 0f, tracker.logs)
        var lastNotifyAt = 0L
        val summary = DataSync.run(app, forceImages = forceImages) { p ->
            val update = tracker.onProgress(p)
            if (live) {
                _sync.value = _sync.value.copy(
                    progress = update.progress,
                    label = update.label,
                    logs = update.logs,
                )
                val now = System.currentTimeMillis()
                if (update.stepChanged || now - lastNotifyAt >= 350L) {
                    lastNotifyAt = now
                    SyncNotify.showProgress(app, update.label, update.progress, update.logs)
                }
            }
        }
        var loadFailed = false
        if (summary.changed) {
            HeroImages.clear()
            if (!tryLoad()) loadFailed = true
        }
        if (initial) {
            _loading.value = false
            if (!summary.ok && !BundleRepository.hasUpdatedBundle(app)) {
                _error.value = summary.errors.ifEmpty { summary.messages }
                    .joinToString(" · ")
                    .ifBlank { "data download failed" }
            } else if (loadFailed) {
                
            }
        }
        val showMessage = !silent || initial || summary.changed ||
            summary.errors.isNotEmpty() || summary.warnings.isNotEmpty()
        if (showMessage) {
            summary.messages.forEach { tracker.append(it) }
            if (live) tracker.append(if (summary.ok) "Finished" else "Finished with errors")
            _sync.value = SyncUiState(
                running = false,
                progress = 1f,
                label = "",
                message = summary.messages.joinToString(" · ").ifBlank { null },
                ok = summary.ok,
                lastSyncAt = prefs.lastSyncAt,
                logs = tracker.logs,
            )
        } else {
            _sync.value = _sync.value.copy(running = false, progress = 1f, message = null, ok = true)
        }
        if (live || summary.changed || summary.errors.isNotEmpty()) {
            SyncNotify.showFinished(
                context = app,
                ok = summary.ok,
                messages = listOf(
                    summary.messages.joinToString(" · "),
                    summary.errors.joinToString(" · "),
                ),
            )
        }
    }

    fun rollback() {
        if (_sync.value.running) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            _sync.value = _sync.value.copy(running = true, label = "Rolling back…", message = null, ok = true)
            SyncNotify.showProgress(app, "Rolling back…", 0f, listOf("Rolling back…"))
            val ok = withContext(Dispatchers.IO) { BundleUpdater.rollback(app) }
            if (ok) {
                prefs.officialFingerprint = ""
                prefs.officialBundleHash = ""
                prefs.officialCheckedAt = 0L
                prefs.imageValidators = ""
                prefs.failedImages = ""
                HeroImages.clear()
                tryLoad()
            }
            val message = if (ok) "Rolled back to previous data pack" else "No rollback pack"
            _sync.value = SyncUiState(
                running = false,
                progress = 1f,
                message = message,
                ok = ok,
                lastSyncAt = prefs.lastSyncAt,
                logs = listOf("Rolling back…", message),
            )
            SyncNotify.showFinished(app, ok, listOf(message))
        }
    }

    fun syncLens() {
        val stored = prefs.rankLens
        if (stored != _lens.value) setLens(stored)
    }

    fun setLens(value: Int?) {
        prefs.rankLens = value
        val eng = _engine.value
        if (eng == null) {
            _lens.value = value
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.Default) { eng.model(value) }
            if (prefs.rankLens == value) _lens.value = value
        }
    }

    fun setTheme(value: String) {
        prefs.theme = value
        _theme.value = value
    }

    fun setReducedMotion(value: Boolean) {
        prefs.reducedMotion = value
        _reducedMotion.value = value
    }
}
