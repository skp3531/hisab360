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
import com.hisab360.app.core.sync.SyncWorker
import com.hisab360.app.core.sync.WeeklyBackupWorker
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

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        notificationManager.ensureChannels()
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
    }
}
