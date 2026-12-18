package com.hisab360.app.feature.gmail

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hisab360.app.core.security.SecurityPreferences
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class GmailStatementSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val prefs: SecurityPreferences,
    private val importer: GmailStatementImporter
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!prefs.gmailAutoImportEnabled.value || !prefs.hasGmailCredentials()) {
            return Result.success()
        }
        val summary = importer.syncMonthlyStatementsNow()
        return if (summary.errorMessage == null) Result.success() else Result.retry()
    }

    companion object {
        const val WORK_NAME = "hisab360_gmail_monthly_statements"
    }
}
