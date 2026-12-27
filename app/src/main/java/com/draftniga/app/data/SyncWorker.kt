package com.draftniga.app.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit


object SyncScheduler {
    const val WORK_NAME = "draftniga-auto-sync"

    fun apply(context: Context, reschedule: Boolean = false) {
        val prefs = Prefs(context)
        val manager = WorkManager.getInstance(context)
        if (!prefs.autoUpdateEnabled) {
            manager.cancelUniqueWork(WORK_NAME)
            return
        }
        val days = prefs.autoUpdateDays.coerceIn(1, 30)
        val request = PeriodicWorkRequestBuilder<SyncWorker>(days.toLong(), TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInitialDelay(days.toLong(), TimeUnit.DAYS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .addTag(WORK_NAME)
            .build()
        
        
        val policy = if (reschedule) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
        manager.enqueueUniquePeriodicWork(WORK_NAME, policy, request)
    }
}






class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        if (!prefs.autoUpdateEnabled) return Result.success()
        val tracker = SyncProgressTracker()
        tracker.append("Checking for updates…")
        SyncNotify.showProgress(applicationContext, "Checking for updates…", 0f, tracker.logs)
        val summary = DataSync.run(applicationContext) { p ->
            val update = tracker.onProgress(p)
            if (update.stepChanged) {
                SyncNotify.showProgress(applicationContext, update.label, update.progress, update.logs)
            }
        }
        summary.messages.forEach { tracker.append(it) }
        tracker.append(if (summary.ok) "Finished" else "Finished with errors")
        if (summary.changed) prefs.lastSyncAt = System.currentTimeMillis()
        SyncNotify.showFinished(applicationContext, summary.ok, tracker.logs.takeLast(5))
        
        
        return Result.success()
    }
}
