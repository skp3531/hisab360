package com.hisab360.app.core.network

import com.hisab360.app.BuildConfig
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class SupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val expiresAtEpochSec: Long
)

@Singleton
class SupabaseClient @Inject constructor(
    private val prefs: SecurityPreferences
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    fun baseUrl(): String = BuildConfig.SUPABASE_URL.trimEnd('/')
    fun anonKey(): String = BuildConfig.SUPABASE_ANON_KEY

    fun isConfigured(): Boolean = baseUrl().startsWith("https://") && anonKey().isNotBlank()

    fun hasActiveSession(): Boolean =
        isConfigured() && prefs.getSupabaseAccessToken().isNotBlank() && prefs.getSupabaseUserId().isNotBlank()

    suspend fun signUp(email: String, password: String): AppResult<SupabaseSession> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext AppResult.Error("Supabase credentials are not configured in supabase.properties.")
        }
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()

        executeAuthRequest("${baseUrl()}/auth/v1/signup", body)
    }

    suspend fun signIn(email: String, password: String): AppResult<SupabaseSession> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext AppResult.Error("Supabase credentials are not configured in supabase.properties.")
        }
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()

        executeAuthRequest("${baseUrl()}/auth/v1/token?grant_type=password", body)
    }

    suspend fun sendPasswordReset(email: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext AppResult.Error("Supabase credentials are not configured.")
        }
        val body = buildJsonObject { put("email", email.trim()) }.toString()
        val req = Request.Builder()
            .url("${baseUrl()}/auth/v1/recover")
            .addHeader("apikey", anonKey())
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        runCatching {
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) AppResult.Success(Unit)
                else AppResult.Error("Reset failed (${resp.code}): ${resp.body?.string().orEmpty()}")
            }
        }.getOrElse { AppResult.Error(it.message ?: "Network error", it) }
    }

    suspend fun fetchRecordById(table: String, id: String): AppResult<JsonObject?> = withContext(Dispatchers.IO) {
        val token = ensureValidToken() ?: return@withContext AppResult.Error("Not signed in")
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/$table?id=eq.$id&select=*")
            .addHeader("apikey", anonKey())
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use AppResult.Error("Fetch $table failed (${resp.code})")
                }
                val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
                AppResult.Success(arr.firstOrNull()?.jsonObject)
            }
        }.getOrElse { AppResult.Error(it.message ?: "Fetch failed", it) }
    }

    suspend fun upsertRecord(
        table: String,
        payloadJson: String,
        expectedBaseVersion: Long? = null,
        onConflictColumns: String = "id"
    ): AppResult<JsonObject?> = withContext(Dispatchers.IO) {
        val token = ensureValidToken() ?: return@withContext AppResult.Error("Not signed in")
        // If updating an existing versioned record, check server version first to prevent silent LWW overwrites
        val parsedPayload = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull()
        val recordId = parsedPayload?.get("id")?.jsonPrimitive?.content

        if (recordId != null && expectedBaseVersion != null && expectedBaseVersion > 1L) {
            when (val existing = fetchRecordById(table, recordId)) {
                is AppResult.Success -> {
                    val serverRow = existing.data
                    val serverVer = serverRow?.get("version")?.jsonPrimitive?.longOrNull
                    if (serverRow != null && serverVer != null && serverVer >= expectedBaseVersion) {
                        return@withContext AppResult.Error("CONFLICT:${serverRow}")
                    }
                }
                is AppResult.Error -> return@withContext existing
            }
        }

        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/$table?on_conflict=$onConflictColumns")
            .addHeader("apikey", anonKey())
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "application/json")
            .addHeader("Prefer", "resolution=merge-duplicates,return=representation")
            .post(payloadJson.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                when {
                    resp.code == 409 -> {
                        val errObj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                        val pgCode = errObj?.get("code")?.jsonPrimitive?.contentOrNull
                        // PostgREST returns 409 for FK violations (23503) too; keep those retryable, never store error JSON as a conflict snapshot.
                        if (pgCode == "23503" || raw.contains("Key is not present in table")) {
                            AppResult.Error("Sync $table failed FK dependency (23503): $raw")
                        } else {
                            val serverRow = if (recordId != null) {
                                (fetchRecordById(table, recordId) as? AppResult.Success)?.data
                            } else null
                            if (serverRow != null) {
                                AppResult.Error("CONFLICT:$serverRow")
                            } else {
                                AppResult.Error("Sync $table conflict (409): $raw")
                            }
                        }
                    }
                    resp.isSuccessful -> {
                        val arr = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull()
                        AppResult.Success(arr?.firstOrNull()?.jsonObject)
                    }
                    else -> AppResult.Error("Sync $table failed (${resp.code}): $raw")
                }
            }
        }.getOrElse { AppResult.Error(it.message ?: "Network sync error", it) }
    }

    suspend fun deleteUserCloudData(userId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        val token = ensureValidToken() ?: return@withContext AppResult.Error("Not signed in")
        // Delete child tables before parent tables under RLS (auth.uid() = user_id)
        val tablesInOrder = listOf(
            "audit_events", "sync_operations", "import_rows", "import_batches",
            "reminders", "recurring_transactions", "budget_categories", "budgets",
            "card_emi_installments", "card_emi_plans", "card_payments", "card_transactions",
            "card_statements", "credit_cards", "loan_payments", "loan_installments", "loans",
            "journal_lines", "journal_entries", "ledger_accounts", "transaction_sources",
            "transactions", "account_payment_apps", "payment_apps", "categories", "accounts", "devices"
        )
        for (tbl in tablesInOrder) {
            val req = Request.Builder()
                .url("${baseUrl()}/rest/v1/$tbl?user_id=eq.$userId")
                .addHeader("apikey", anonKey())
                .addHeader("Authorization", "Bearer $token")
                .delete()
                .build()
            val ok = runCatching {
                http.newCall(req).execute().use { resp -> resp.isSuccessful || resp.code == 404 }
            }.getOrDefault(false)
            if (!ok) return@withContext AppResult.Error("Failed deleting cloud data from $tbl")
        }
        AppResult.Success(Unit)
    }

    suspend fun fetchUpdatedSince(table: String, sinceEpochMillis: Long): AppResult<JsonArray> =
        withContext(Dispatchers.IO) {
            val token = ensureValidToken() ?: return@withContext AppResult.Error("Not signed in")
            val req = Request.Builder()
                .url("${baseUrl()}/rest/v1/$table?updated_at=gt.$sinceEpochMillis&order=updated_at.asc")
                .addHeader("apikey", anonKey())
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            runCatching {
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        AppResult.Success(json.parseToJsonElement(raw).jsonArray)
                    } else {
                        AppResult.Error("Pull $table failed (${resp.code}): $raw")
                    }
                }
            }.getOrElse { AppResult.Error(it.message ?: "Network error", it) }
        }

    fun signOut() {
        prefs.clearSupabaseSession()
    }

    suspend fun handleAuthDeepLink(fragmentOrQuery: String): AppResult<SupabaseSession> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext AppResult.Error("Supabase not configured")
            val params = fragmentOrQuery.trimStart('#', '?')
                .split('&')
                .mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx > 0) part.substring(0, idx) to java.net.URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                    else null
                }.toMap()
            val accessToken = params["access_token"].orEmpty()
            val refreshToken = params["refresh_token"].orEmpty()
            val expiresIn = params["expires_in"]?.toLongOrNull() ?: 3600L
            if (accessToken.isBlank()) {
                return@withContext AppResult.Error(params["error_description"] ?: "No access token in callback")
            }

            val req = Request.Builder()
                .url("${baseUrl()}/auth/v1/user")
                .addHeader("apikey", anonKey())
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            runCatching {
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) return@use AppResult.Error("Verify user failed (${resp.code})")
                    val userObj = json.parseToJsonElement(raw).jsonObject
                    val userId = userObj["id"]?.jsonPrimitive?.content.orEmpty()
                    val email = userObj["email"]?.jsonPrimitive?.content.orEmpty()
                    val expiresAt = System.currentTimeMillis() / 1000L + expiresIn
                    if (userId.isBlank()) return@use AppResult.Error("Missing user id")
                    prefs.saveSupabaseSession(accessToken, refreshToken, userId, email, expiresAt)
                    AppResult.Success(SupabaseSession(accessToken, refreshToken, userId, email, expiresAt))
                }
            }.getOrElse { AppResult.Error(it.message ?: "Callback error", it) }
        }

    private fun executeAuthRequest(url: String, jsonBody: String): AppResult<SupabaseSession> {
        val req = Request.Builder()
            .url(url)
            .addHeader("apikey", anonKey())
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()

        return runCatching {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@use AppResult.Error("Auth failed (${resp.code}): $raw")
                }
                val obj = json.parseToJsonElement(raw).jsonObject
                val accessToken = obj["access_token"]?.jsonPrimitive?.content.orEmpty()
                val refreshToken = obj["refresh_token"]?.jsonPrimitive?.content.orEmpty()
                val expiresAt = obj["expires_at"]?.jsonPrimitive?.longOrNull ?: 0L
                val userObj = obj["user"]?.jsonObject
                val userId = userObj?.get("id")?.jsonPrimitive?.content.orEmpty()
                val email = userObj?.get("email")?.jsonPrimitive?.content.orEmpty()

                if (accessToken.isBlank() || userId.isBlank()) {
                    return@use AppResult.Error("Signup succeeded; please confirm your email before signing in.")
                }

                prefs.saveSupabaseSession(accessToken, refreshToken, userId, email, expiresAt)
                AppResult.Success(SupabaseSession(accessToken, refreshToken, userId, email, expiresAt))
            }
        }.getOrElse { AppResult.Error(it.message ?: "Authentication error", it) }
    }

    private fun ensureValidToken(): String? {
        if (!isConfigured()) return null
        val access = prefs.getSupabaseAccessToken()
        val expiresAt = prefs.getSupabaseExpiresAt()
        val nowSec = System.currentTimeMillis() / 1000L
        if (access.isNotBlank() && (expiresAt == 0L || expiresAt - nowSec > 60L)) {
            return access
        }
        val refresh = prefs.getSupabaseRefreshToken()
        if (refresh.isBlank()) return null

        val body = buildJsonObject { put("refresh_token", refresh) }.toString()
        val res = executeAuthRequest("${baseUrl()}/auth/v1/token?grant_type=refresh_token", body)
        return (res as? AppResult.Success)?.data?.accessToken
    }
}
