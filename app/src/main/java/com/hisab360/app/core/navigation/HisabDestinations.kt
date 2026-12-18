package com.hisab360.app.core.navigation

sealed class HisabTab(val route: String, val label: String) {
    data object Home : HisabTab("home", "Home")
    data object Activity : HisabTab("activity", "Activity")
    data object Accounts : HisabTab("accounts", "Accounts")
    data object Insights : HisabTab("insights", "Insights")
    data object More : HisabTab("more", "More")

    companion object {
        val entries = listOf(Home, Activity, Accounts, Insights, More)
    }
}

sealed class HisabRoute(val route: String) {
    data object Emis : HisabRoute("emis")
    data object CreditCards : HisabRoute("credit_cards?cardId={cardId}") {
        fun createRoute(cardId: String? = null): String =
            if (cardId.isNullOrBlank()) "credit_cards" else "credit_cards?cardId=$cardId"
    }
    data object Budgets : HisabRoute("budgets")
    data object Recurring : HisabRoute("recurring")
    data object Reports : HisabRoute("reports")
    data object ImportStatement : HisabRoute("import_statement")
    data object CloudSync : HisabRoute("cloud_sync")
    data object AccountSettings : HisabRoute("account_settings")
    data object SecuritySettings : HisabRoute("security_settings")
    data object SmsSettings : HisabRoute("sms_settings")
    data object GmailSync : HisabRoute("gmail_sync")
}
