package com.draftniga.app.data


internal interface SyncSettings {
    var officialFingerprint: String
    var officialBundleHash: String
    var officialCheckedAt: Long
    var lastSyncError: String
    var imageValidators: String
    var imageValidatorsUnsupported: Boolean
    var failedImages: String
    var tierListUrl: String
    var tierListEtag: String?
    var tierListLastModified: String?
    var tierListCheckedAt: Long
    var lastSyncAt: Long
}
