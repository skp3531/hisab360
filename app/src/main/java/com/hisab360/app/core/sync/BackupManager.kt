package com.hisab360.app.core.sync

import android.content.Context
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.DateTimeUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HisabDatabase,
    private val prefs: SecurityPreferences
) {
    suspend fun buildBackupJson(userId: String = prefs.getActiveUserId()): String = withContext(Dispatchers.IO) {
        val now = DateTimeUtils.nowEpochMillis()
        val txns = db.transactionDao().getAllOnce(userId)
        val accs = db.accountDao().getAllOnce(userId)
        val loans = db.loanDao().getLoansOnce(userId)
        val cards = db.creditCardDao().getCardsOnce(userId)
        val recurring = db.recurringDao().getAllOnce(userId)

        buildJsonObject {
            put("exportedAt", now)
            put("currency", "INR")
            put("accounts", buildJsonArray {
                accs.forEach { a ->
                    addJsonObject {
                        put("id", a.id)
                        put("name", a.name)
                        put("bankName", a.bankName)
                        put("type", a.type.name)
                        put("maskedNumber", a.maskedNumber)
                        put("currentBalancePaise", a.currentBalancePaise)
                        put("includeInNetWorth", a.includeInTotalBalance)
                        put("status", a.status.name)
                    }
                }
            })
            put("creditCards", buildJsonArray {
                cards.forEach { c ->
                    addJsonObject {
                        put("id", c.id)
                        put("nickname", c.nickname)
                        put("bankName", c.bankName)
                        put("maskedNumber", c.maskedNumber)
                        put("creditLimitPaise", c.creditLimitPaise)
                        put("outstandingPaise", c.outstandingPaise)
                    }
                }
            })
            put("loans", buildJsonArray {
                loans.forEach { l ->
                    addJsonObject {
                        put("id", l.id)
                        put("name", l.name)
                        put("lenderName", l.lenderName)
                        put("outstandingPrincipalPaise", l.outstandingPrincipalPaise)
                        put("emiAmountPaise", l.emiAmountPaise)
                    }
                }
            })
            put("recurringTransactions", buildJsonArray {
                recurring.forEach { r ->
                    addJsonObject {
                        put("id", r.id)
                        put("title", r.title)
                        put("type", r.type.name)
                        put("amountPaise", r.amountPaise)
                        put("category", r.categoryName)
                        put("nextDueDateEpochMillis", r.nextDueDateEpochMillis)
                        put("isActive", r.isActive)
                    }
                }
            })
            put("transactions", buildJsonArray {
                txns.forEach { t ->
                    addJsonObject {
                        put("id", t.id)
                        put("type", t.type.name)
                        put("amountPaise", t.amountPaise)
                        put("category", t.categoryName)
                        put("merchant", t.merchant)
                        put("effectiveAt", t.effectiveAt)
                        put("status", t.verificationStatus.name)
                    }
                }
            })
        }.toString()
    }

    suspend fun writeLocalAutoBackup(): File = withContext(Dispatchers.IO) {
        val json = buildBackupJson()
        val now = DateTimeUtils.nowEpochMillis()
        val outDir = File(context.filesDir, "backups").apply { mkdirs() }
        val outFile = File(outDir, "hisab360_auto_backup.json")
        outFile.writeText(json)
        prefs.setLastBackupTimestamp(now)
        outFile
    }

    suspend fun writeExportBackup(): File = withContext(Dispatchers.IO) {
        val json = buildBackupJson()
        val now = DateTimeUtils.nowEpochMillis()
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(outDir, "hisab360_backup_$now.json")
        outFile.writeText(json)
        prefs.setLastBackupTimestamp(now)
        outFile
    }
}
