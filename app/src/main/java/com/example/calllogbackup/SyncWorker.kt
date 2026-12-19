package com.example.calllogbackup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class SyncWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result = when (SyncRunner.run(applicationContext)) {
        is SyncOutcome.Success -> Result.success()
        // Transient failures retry with WorkManager's backoff; consent/config problems do not.
        is SyncOutcome.Failure -> if (runAttemptCount < 3) Result.retry() else Result.success()
        is SyncOutcome.NeedsConsent -> Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "call_log_periodic_sync"

        /** Applies the saved frequency: schedules the periodic job, or cancels it for manual-only. */
        fun schedule(ctx: Context) {
            val wm = WorkManager.getInstance(ctx)
            val freq = Prefs.getFrequency(ctx)
            if (freq == Frequency.MANUAL) {
                wm.cancelUniqueWork(UNIQUE_NAME)
                return
            }
            // WorkManager defers work under Doze / battery saver, so this respects system limits.
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<SyncWorker>(freq.hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
