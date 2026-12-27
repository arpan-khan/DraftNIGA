package com.draftniga.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SyncSummary(
    val messages: List<String>,
    val warnings: List<String>,
    val errors: List<String>,
) {
    val ok: Boolean get() = errors.isEmpty()
    val changed: Boolean get() = messages.any {
        it == "Tier list updated" || it == "Official data updated"
    }
}


fun syncProgressLabel(p: BundleUpdater.Progress): String = when (p.step) {
    "version" -> "Checking version…"
    "manifest" -> "Reading manifest…"
    "download" -> "Downloading ${p.done + 1}/${p.total}"
    "verify" -> "Verifying ${p.total} files…"
    "swap" -> "Installing pack…"
    "catalog" -> "Checking hero catalog…"
    "tierlist" -> "Checking tier list…"
    "images" -> if (p.total > 0) {
        "Downloading images ${(p.done + 1).coerceAtMost(p.total)}/${p.total}…"
    } else {
        "Downloading images…"
    }
    "official" -> if (p.total > 0 && p.done < p.total) {
        "Official stats ${p.done + 1}/${p.total}…"
    } else {
        "Building data pack…"
    }
    "done" -> "Finishing…"
    else -> p.step.replaceFirstChar { it.uppercase() } + "…"
}

data class SyncProgressUpdate(
    val label: String,
    val progress: Float,
    val logs: List<String>,
    val stepChanged: Boolean,
)





class SyncProgressTracker(private val maxLines: Int = 40) {
    private val lines = ArrayList<String>()
    private var currentLabel: String? = null
    private var currentStep: String? = null

    val logs: List<String> get() = lines.toList()

    fun onProgress(p: BundleUpdater.Progress): SyncProgressUpdate {
        val label = syncProgressLabel(p)
        val progress = if (p.total > 0) {
            (p.done.toFloat() / p.total.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val stepChanged = p.step != currentStep
        if (label != currentLabel) {
            if (p.step == currentStep && p.step != "done" && lines.isNotEmpty()) {
                lines[lines.lastIndex] = label
            } else if (p.step != "done") {
                lines += label
                trim()
            }
            currentLabel = label
            currentStep = p.step
        }
        return SyncProgressUpdate(label, progress, lines.toList(), stepChanged)
    }

    fun append(line: String) {
        val clean = line.trim()
        if (clean.isEmpty()) return
        lines += clean
        trim()
    }

    private fun trim() {
        while (lines.size > maxLines) lines.removeAt(0)
    }
}





object DataSync {
    suspend fun run(
        context: Context,
        forceImages: Boolean = false,
        onProgress: (BundleUpdater.Progress) -> Unit = {},
    ): SyncSummary = withContext(Dispatchers.IO) {
        val prefs = Prefs(context)
        val messages = ArrayList<String>()
        val warnings = ArrayList<String>()
        val errors = ArrayList<String>()
        var changed = false

        val tier = BundleUpdater.syncTierList(
            context = context,
            url = prefs.tierListUrl,
            etag = prefs.tierListEtag,
            lastModified = prefs.tierListLastModified,
            onProgress = onProgress,
        )
        when (val outcome = tier.outcome) {
            is BundleUpdater.Outcome.Updated -> {
                messages += "Tier list updated"
                changed = true
            }
            is BundleUpdater.Outcome.UpToDate -> messages += "Tier list current"
            is BundleUpdater.Outcome.Failed -> {
                messages += "Tier list: ${outcome.message}"
                errors += "Tier list: ${outcome.message}"
            }
        }
        if (tier.outcome is BundleUpdater.Outcome.Updated ||
            tier.outcome is BundleUpdater.Outcome.UpToDate
        ) {
            if (tier.etag != null) prefs.tierListEtag = tier.etag
            if (tier.lastModified != null) prefs.tierListLastModified = tier.lastModified
            prefs.tierListCheckedAt = System.currentTimeMillis()
        }

        val official = OfficialDataUpdater.update(context, onProgress, forceImages)
        when (official) {
            is BundleUpdater.Outcome.Updated -> {
                messages += "Official data updated"
                changed = true
                prefs.officialCheckedAt = System.currentTimeMillis()
                official.warning?.let { warnings += it }
            }
            is BundleUpdater.Outcome.UpToDate -> {
                messages += "Official data current"
                prefs.officialCheckedAt = System.currentTimeMillis()
                official.warning?.let { warnings += it }
            }
            is BundleUpdater.Outcome.Failed -> {
                messages += "Official: ${official.message}"
                errors += "Official: ${official.message}"
            }
        }
        messages += warnings

        if (changed) prefs.lastSyncAt = System.currentTimeMillis()
        val problem = (errors + warnings).joinToString(" · ")
        prefs.lastSyncError = problem
        SyncSummary(messages, warnings, errors)
    }
}
