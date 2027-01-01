package com.pings.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pings.app.PingsApplication

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PingsApplication ?: return Result.failure()
        val outcome = app.syncManager.syncNow()
        return if (outcome.ok || app.store.getUnsyncedRecords().isEmpty()) Result.success() else Result.retry()
    }
}
