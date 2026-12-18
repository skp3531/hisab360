package com.hisab360.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.sync.AutoSyncManager
import com.hisab360.app.core.sync.SyncWorker
import com.hisab360.app.core.sync.WeeklyBackupWorker
import com.hisab360.app.feature.gmail.GmailStatementSyncWorker
import com.hisab360.app.feature.notifications.ReminderNotificationManager
import com.hisab360.app.feature.notifications.ReminderSyncWorker
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class Hisab360App : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notificationManager: ReminderNotificationManager
    @Inject lateinit var prefs: SecurityPreferences
    @Inject lateinit var autoSyncManager: AutoSyncManager

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        notificationManager.ensureChannels()
        autoSyncManager.startObserving()
        scheduleBackgroundWorkers()
    }

    private fun scheduleBackgroundWorkers() {
        val workManager = WorkManager.getInstance(this)

        val reminderWork = PeriodicWorkRequestBuilder<ReminderSyncWorker>(6, TimeUnit.HOURS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            "hisab360_reminder_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            reminderWork
        )

        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val syncWork = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(syncConstraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            "hisab360_cloud_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            syncWork
        )

        if (prefs.weeklyAutoBackupEnabled.value) {
            val weeklyBackupWork = PeriodicWorkRequestBuilder<WeeklyBackupWorker>(7, TimeUnit.DAYS)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WeeklyBackupWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                weeklyBackupWork
            )
        }

        if (prefs.gmailAutoImportEnabled.value && prefs.hasGmailCredentials()) {
            val gmailWork = PeriodicWorkRequestBuilder<GmailStatementSyncWorker>(1, TimeUnit.DAYS)
                .setConstraints(syncConstraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                GmailStatementSyncWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                gmailWork
            )
        }
    }
}
