package com.draftniga.app.data

import android.content.Context

class Prefs(context: Context) : SyncSettings {
    private val p = context.applicationContext.getSharedPreferences("draftniga", Context.MODE_PRIVATE)

    
    var rankLens: Int?
        get() = p.getInt("rank_lens", -1).let { if (it < 0) null else it }
        set(value) = p.edit().putInt("rank_lens", value ?: -1).apply()

    var theme: String
        get() = p.getString("theme", "dark") ?: "dark"
        set(value) = p.edit().putString("theme", value).apply()

    var reducedMotion: Boolean
        get() = p.getBoolean("reduced_motion", false)
        set(value) = p.edit().putBoolean("reduced_motion", value).apply()

    var lastMetaView: String
        get() = p.getString("meta_view", "editorial") ?: "editorial"
        set(value) = p.edit().putString("meta_view", value).apply()

    



    var remoteUrl: String
        get() = p.getString("remote_url", "")?.takeIf { it.isNotBlank() && !it.contains("example.com") } ?: ""
        set(value) = p.edit().putString("remote_url", value.trim()).apply()

    
    override var tierListUrl: String
        get() = TierListSource.normalizeUrl(
            p.getString("tierlist_url", null)?.takeIf { it.isNotBlank() } ?: TierListSource.RAW_URL,
        )
        set(value) = p.edit().putString("tierlist_url", TierListSource.normalizeUrl(value)).apply()

    override var tierListEtag: String?
        get() = p.getString("tierlist_etag", null)
        set(value) = p.edit().putString("tierlist_etag", value).apply()

    override var tierListLastModified: String?
        get() = p.getString("tierlist_last_modified", null)
        set(value) = p.edit().putString("tierlist_last_modified", value).apply()

    
    override var tierListCheckedAt: Long
        get() = p.getLong("tierlist_checked_at", 0L)
        set(value) = p.edit().putLong("tierlist_checked_at", value).apply()

    var overlaySeen: Boolean
        get() = p.getBoolean("overlay_seen", false)
        set(value) = p.edit().putBoolean("overlay_seen", value).apply()

    var notificationAsked: Boolean
        get() = p.getBoolean("notif_asked", false)
        set(value) = p.edit().putBoolean("notif_asked", value).apply()

    var lastSync: String
        get() = p.getString("last_sync", "") ?: ""
        set(value) = p.edit().putString("last_sync", value).apply()

    override var lastSyncAt: Long
        get() = p.getLong("last_sync_at", 0L)
        set(value) = p.edit().putLong("last_sync_at", value).apply()

    
    override var officialCheckedAt: Long
        get() = p.getLong("official_checked_at", 0L)
        set(value) = p.edit().putLong("official_checked_at", value).apply()

    
    override var officialFingerprint: String
        get() = p.getString("official_fingerprint", "") ?: ""
        set(value) = p.edit().putString("official_fingerprint", value).apply()

    
    override var officialBundleHash: String
        get() = p.getString("official_bundle_hash", "") ?: ""
        set(value) = p.edit().putString("official_bundle_hash", value).apply()

    override var lastSyncError: String
        get() = p.getString("last_sync_error", "") ?: ""
        set(value) = p.edit().putString("last_sync_error", value).apply()

    
    override var imageValidators: String
        get() = p.getString("image_validators", "") ?: ""
        set(value) = p.edit().putString("image_validators", value).apply()

    
    override var imageValidatorsUnsupported: Boolean
        get() = p.getBoolean("image_validators_unsupported", false)
        set(value) = p.edit().putBoolean("image_validators_unsupported", value).apply()

    
    override var failedImages: String
        get() = p.getString("failed_images", "") ?: ""
        set(value) = p.edit().putString("failed_images", value).apply()

    
    var autoUpdateEnabled: Boolean
        get() = p.getBoolean("auto_update_enabled", true)
        set(value) = p.edit().putBoolean("auto_update_enabled", value).apply()

    
    var autoUpdateDays: Int
        get() = p.getInt("auto_update_days", 2).coerceIn(1, 30)
        set(value) = p.edit().putInt("auto_update_days", value.coerceIn(1, 30)).apply()

    fun overlayPos(orientation: Int, key: String): Int? {
        val v = p.getInt("overlay_${orientation}_$key", Int.MIN_VALUE)
        return if (v == Int.MIN_VALUE) null else v
    }

    fun setOverlayPos(orientation: Int, key: String, value: Int) {
        p.edit().putInt("overlay_${orientation}_$key", value).apply()
    }

    fun draftJson(): String? = p.getString("draft_state", null)

    fun saveDraft(json: String) = p.edit().putString("draft_state", json).apply()
}
