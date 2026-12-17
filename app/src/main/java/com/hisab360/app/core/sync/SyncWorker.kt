package com.hisab360.app.core.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val syncEngine: SyncEngine
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return when (syncEngine.syncNow()) {
            is SyncRunStatus.Completed, is SyncRunStatus.Disabled -> Result.success()
            is SyncRunStatus.Error -> Result.retry()
            else -> Result.success()
        }
    }
}
