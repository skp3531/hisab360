package com.hisab360.app.core.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.SecurityPreferences
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class WeeklyBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val prefs: SecurityPreferences,
    private val backupManager: BackupManager,
    private val supabase: SupabaseClient,
    private val syncEngine: SyncEngine
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!prefs.weeklyAutoBackupEnabled.value) {
            return Result.success()
        }
        return try {
            backupManager.writeLocalAutoBackup()
            if (supabase.isConfigured() && supabase.hasActiveSession()) {
                syncEngine.syncNow()
            }
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "hisab360_weekly_auto_backup"
    }
}
