package app.recomp.tracker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Hourly: pull fresh numbers from Health Connect (if background reads are allowed) and redraw the widget. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching {
            if (Health.BACKGROUND in Health.granted(applicationContext)) Health.syncAndStore(applicationContext)
        }
        TodayWidget.refreshAll(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("health-sync", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
