# Hisab 360 — Your Money. One Dashboard.

Native Android Personal Finance Manager built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, **Hilt**, **WorkManager**, and optional **Supabase** cloud backup & multi-device sync.

## Key Capabilities

- **Indian Locale Native:** INR (`₹`) with Indian numbering (`1,25,000.00`), `DD/MM/YYYY` dates, and exact integer paise storage (`Long`, never `Double`/`Float`).
- **Double-Entry Accounting Engine:** Atomic, balanced journal entries (`SUM(debits) == SUM(credits)`), immutable posted journals, auditable reversals, transfers without double-counting, credit card purchase vs. bill settlement separation, and EMI principal/interest/fee splitting.
- **Accounts & UPI:** Savings, Current, Cash, and Wallets with opening balance entries, reconciliation, archiving, and UPI apps (Google Pay, PhonePe, Paytm, BHIM) mapped cleanly to linked bank accounts.
- **Loans & Credit Cards:** Reducing-balance, fixed-flat, and zero-interest EMI schedules, partial prepayments, floating rate recalculation, foreclosure, credit card limits/utilization, statement reconciliation, and Card EMI conversions.
- **Statement Import (SAF) & SMS Detection:** CSV, XLSX, and text PDF parsing (with password-protected PDF support and explicit scanned-PDF notice), plus opt-in bank SMS parsing that strictly ignores OTPs and minimizes raw-message retention.
- **Budgets, Reports & Exports:** Overall and category monthly budgets, 6-month cash flow charts, and PDF / CSV / XLSX report exports.
- **Security & Offline-First Sync:** PBKDF2-SHA256 PIN lock, Android Keystore AES-256-GCM encryption, BiometricPrompt unlock, and offline-first Room storage with queued Supabase sync + conflict resolution UI.

## Installation & Build

1. Ensure JDK 17 and Android SDK (API 35) are configured (`local.properties` points `sdk.dir` to your SDK).
2. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
3. Run automated tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. Install the generated APK from `app/build/outputs/apk/debug/app-debug.apk` onto your Android device (Android 8.0 / API 26+).

## Optional Supabase Cloud Sync Setup

By default, Hisab 360 runs 100% offline with cloud sync disabled. To enable cloud backup and multi-device sync:

1. Create a Supabase project and run the SQL migrations in order in the Supabase SQL Editor:
   - [001_initial_schema.sql](supabase/migrations/001_initial_schema.sql)
   - [002_rls_policies.sql](supabase/migrations/002_rls_policies.sql)
   - [003_grants.sql](supabase/migrations/003_grants.sql)
2. Copy `supabase.properties.example` to `supabase.properties` (gitignored) and add your project URL and **anon/publishable** key (never commit or embed a service-role key):
   ```properties
   SUPABASE_URL=https://YOUR_PROJECT_ID.supabase.co
   SUPABASE_ANON_KEY=YOUR_SUPABASE_ANON_KEY
   ```
3. Rebuild the APK and sign in under **More -> Cloud Backup & Sync**.
