-- Hisab 360 PostgreSQL Schema Migration (001_initial_schema.sql)
-- Exact integer paise (BIGINT), UUID primary keys, explicit timezones, immutable balanced journals.

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE IF NOT EXISTS public.users (
    id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    email TEXT NOT NULL DEFAULT '',
    display_name TEXT NOT NULL DEFAULT 'Personal Profile',
    default_currency TEXT NOT NULL DEFAULT 'INR',
    date_format TEXT NOT NULL DEFAULT 'dd/MM/yyyy',
    timezone TEXT NOT NULL DEFAULT 'Asia/Kolkata',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.devices (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    device_name TEXT NOT NULL,
    platform TEXT NOT NULL DEFAULT 'ANDROID',
    app_version TEXT NOT NULL,
    last_active_at BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.accounts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    bank_name TEXT NOT NULL DEFAULT '',
    type TEXT NOT NULL,
    masked_number TEXT NOT NULL DEFAULT '',
    opening_balance_paise BIGINT NOT NULL DEFAULT 0,
    opening_date_epoch_millis BIGINT NOT NULL,
    current_balance_paise BIGINT NOT NULL DEFAULT 0,
    reconciled_balance_paise BIGINT NOT NULL DEFAULT 0,
    last_reconciled_at BIGINT,
    currency TEXT NOT NULL DEFAULT 'INR',
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    include_in_total_balance BOOLEAN NOT NULL DEFAULT TRUE,
    timezone TEXT NOT NULL DEFAULT 'Asia/Kolkata',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.payment_apps (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    provider TEXT NOT NULL,
    display_name TEXT NOT NULL,
    upi_handle TEXT NOT NULL DEFAULT '',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.account_payment_apps (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES public.accounts(id) ON DELETE CASCADE,
    payment_app_id UUID NOT NULL REFERENCES public.payment_apps(id) ON DELETE CASCADE,
    is_default_for_app BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (account_id, payment_app_id)
);

CREATE TABLE IF NOT EXISTS public.categories (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    icon_key TEXT NOT NULL DEFAULT '',
    color_hex BIGINT NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1,
    UNIQUE (user_id, name, kind)
);

CREATE TABLE IF NOT EXISTS public.transactions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    source_account_id UUID REFERENCES public.accounts(id),
    destination_account_id UUID REFERENCES public.accounts(id),
    credit_card_id UUID,
    loan_id UUID,
    amount_paise BIGINT NOT NULL CHECK (amount_paise > 0),
    type TEXT NOT NULL,
    category_id UUID REFERENCES public.categories(id),
    category_name TEXT NOT NULL,
    merchant TEXT NOT NULL DEFAULT '',
    description TEXT NOT NULL DEFAULT '',
    effective_at BIGINT NOT NULL,
    effective_timezone TEXT NOT NULL DEFAULT 'Asia/Kolkata',
    payment_method TEXT NOT NULL,
    upi_app_id UUID REFERENCES public.payment_apps(id),
    reference_number TEXT NOT NULL DEFAULT '',
    capture_source TEXT NOT NULL DEFAULT 'MANUAL',
    verification_status TEXT NOT NULL DEFAULT 'VERIFIED',
    reversed_transaction_id UUID,
    is_recurring_instance BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.transaction_sources (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    transaction_id UUID NOT NULL REFERENCES public.transactions(id) ON DELETE CASCADE,
    capture_source TEXT NOT NULL,
    source_fingerprint TEXT NOT NULL,
    import_batch_id UUID,
    raw_snippet_redacted TEXT NOT NULL DEFAULT '',
    match_confidence INT NOT NULL DEFAULT 100,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (user_id, source_fingerprint)
);

CREATE TABLE IF NOT EXISTS public.ledger_accounts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    code TEXT NOT NULL,
    name TEXT NOT NULL,
    type TEXT NOT NULL,
    linked_entity_id UUID,
    linked_entity_kind TEXT,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (user_id, code)
);

CREATE TABLE IF NOT EXISTS public.journal_entries (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    transaction_id UUID REFERENCES public.transactions(id),
    idempotency_key TEXT NOT NULL,
    entry_date BIGINT NOT NULL,
    timezone TEXT NOT NULL DEFAULT 'Asia/Kolkata',
    description TEXT NOT NULL,
    is_reversal BOOLEAN NOT NULL DEFAULT FALSE,
    reverses_entry_id UUID,
    total_debits_paise BIGINT NOT NULL CHECK (total_debits_paise > 0),
    total_credits_paise BIGINT NOT NULL CHECK (total_credits_paise = total_debits_paise),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (user_id, idempotency_key)
);

CREATE TABLE IF NOT EXISTS public.journal_lines (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    journal_entry_id UUID NOT NULL REFERENCES public.journal_entries(id) ON DELETE RESTRICT,
    ledger_account_id UUID NOT NULL REFERENCES public.ledger_accounts(id) ON DELETE RESTRICT,
    debit_paise BIGINT NOT NULL CHECK (debit_paise >= 0),
    credit_paise BIGINT NOT NULL CHECK (credit_paise >= 0),
    line_order INT NOT NULL,
    memo TEXT NOT NULL DEFAULT '',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.loans (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    lender_name TEXT NOT NULL,
    reference_number TEXT NOT NULL DEFAULT '',
    loan_type TEXT NOT NULL,
    linked_bank_account_id UUID REFERENCES public.accounts(id),
    original_principal_paise BIGINT NOT NULL CHECK (original_principal_paise > 0),
    outstanding_principal_paise BIGINT NOT NULL CHECK (outstanding_principal_paise >= 0),
    interest_rate_bps INT NOT NULL CHECK (interest_rate_bps >= 0),
    rate_type TEXT NOT NULL,
    start_date_epoch_millis BIGINT NOT NULL,
    tenure_months INT NOT NULL CHECK (tenure_months > 0),
    emi_amount_paise BIGINT NOT NULL CHECK (emi_amount_paise >= 0),
    due_day_of_month INT NOT NULL CHECK (due_day_of_month BETWEEN 1 AND 31),
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    processing_fee_paise BIGINT NOT NULL DEFAULT 0,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.loan_installments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    loan_id UUID NOT NULL REFERENCES public.loans(id) ON DELETE CASCADE,
    installment_number INT NOT NULL,
    due_date_epoch_millis BIGINT NOT NULL,
    opening_principal_paise BIGINT NOT NULL,
    principal_component_paise BIGINT NOT NULL,
    interest_component_paise BIGINT NOT NULL,
    fee_component_paise BIGINT NOT NULL DEFAULT 0,
    total_due_paise BIGINT NOT NULL,
    paid_amount_paise BIGINT NOT NULL DEFAULT 0,
    closing_principal_paise BIGINT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING',
    paid_at_epoch_millis BIGINT,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (loan_id, installment_number)
);

CREATE TABLE IF NOT EXISTS public.loan_payments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    loan_id UUID NOT NULL REFERENCES public.loans(id) ON DELETE CASCADE,
    installment_id UUID REFERENCES public.loan_installments(id),
    transaction_id UUID NOT NULL REFERENCES public.transactions(id),
    payment_date_epoch_millis BIGINT NOT NULL,
    principal_paid_paise BIGINT NOT NULL,
    interest_paid_paise BIGINT NOT NULL,
    fees_paid_paise BIGINT NOT NULL DEFAULT 0,
    total_paid_paise BIGINT NOT NULL,
    is_prepayment BOOLEAN NOT NULL DEFAULT FALSE,
    is_foreclosure BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.credit_cards (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    bank_name TEXT NOT NULL,
    nickname TEXT NOT NULL,
    masked_number TEXT NOT NULL DEFAULT '',
    credit_limit_paise BIGINT NOT NULL CHECK (credit_limit_paise > 0),
    outstanding_paise BIGINT NOT NULL DEFAULT 0,
    unbilled_paise BIGINT NOT NULL DEFAULT 0,
    billing_cycle_day INT NOT NULL CHECK (billing_cycle_day BETWEEN 1 AND 28),
    due_day_of_month INT NOT NULL CHECK (due_day_of_month BETWEEN 1 AND 31),
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.card_statements (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    credit_card_id UUID NOT NULL REFERENCES public.credit_cards(id) ON DELETE CASCADE,
    cycle_start_epoch_millis BIGINT NOT NULL,
    cycle_end_epoch_millis BIGINT NOT NULL,
    statement_date_epoch_millis BIGINT NOT NULL,
    due_date_epoch_millis BIGINT NOT NULL,
    total_due_paise BIGINT NOT NULL,
    minimum_due_paise BIGINT NOT NULL,
    paid_amount_paise BIGINT NOT NULL DEFAULT 0,
    is_reconciled BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.card_transactions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    credit_card_id UUID NOT NULL REFERENCES public.credit_cards(id) ON DELETE CASCADE,
    transaction_id UUID NOT NULL REFERENCES public.transactions(id),
    statement_id UUID REFERENCES public.card_statements(id),
    amount_paise BIGINT NOT NULL,
    is_refund BOOLEAN NOT NULL DEFAULT FALSE,
    is_converted_to_emi BOOLEAN NOT NULL DEFAULT FALSE,
    merchant TEXT NOT NULL DEFAULT '',
    transaction_date_epoch_millis BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.card_payments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    credit_card_id UUID NOT NULL REFERENCES public.credit_cards(id) ON DELETE CASCADE,
    statement_id UUID REFERENCES public.card_statements(id),
    transaction_id UUID NOT NULL REFERENCES public.transactions(id),
    source_account_id UUID NOT NULL REFERENCES public.accounts(id),
    amount_paise BIGINT NOT NULL,
    payment_date_epoch_millis BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.card_emi_plans (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    credit_card_id UUID NOT NULL REFERENCES public.credit_cards(id) ON DELETE CASCADE,
    original_card_transaction_id UUID REFERENCES public.card_transactions(id),
    title TEXT NOT NULL,
    conversion_date_epoch_millis BIGINT NOT NULL,
    principal_paise BIGINT NOT NULL,
    interest_rate_bps INT NOT NULL,
    processing_fee_paise BIGINT NOT NULL DEFAULT 0,
    tenure_months INT NOT NULL,
    monthly_emi_paise BIGINT NOT NULL,
    remaining_installments INT NOT NULL,
    outstanding_liability_paise BIGINT NOT NULL,
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.card_emi_installments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    plan_id UUID NOT NULL REFERENCES public.card_emi_plans(id) ON DELETE CASCADE,
    installment_number INT NOT NULL,
    due_date_epoch_millis BIGINT NOT NULL,
    principal_component_paise BIGINT NOT NULL,
    interest_component_paise BIGINT NOT NULL,
    total_due_paise BIGINT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING',
    billed_in_statement_id UUID REFERENCES public.card_statements(id),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (plan_id, installment_number)
);

CREATE TABLE IF NOT EXISTS public.budgets (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    year_month TEXT NOT NULL,
    overall_limit_paise BIGINT NOT NULL,
    alert_threshold_percent INT NOT NULL DEFAULT 80,
    is_recurring BOOLEAN NOT NULL DEFAULT TRUE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    version BIGINT NOT NULL DEFAULT 1,
    UNIQUE (user_id, year_month)
);

CREATE TABLE IF NOT EXISTS public.budget_categories (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    budget_id UUID NOT NULL REFERENCES public.budgets(id) ON DELETE CASCADE,
    category_id UUID REFERENCES public.categories(id),
    category_name TEXT NOT NULL,
    limit_paise BIGINT NOT NULL,
    alert_threshold_percent INT NOT NULL DEFAULT 80,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (budget_id, category_name)
);

CREATE TABLE IF NOT EXISTS public.recurring_transactions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    type TEXT NOT NULL,
    amount_paise BIGINT NOT NULL,
    source_account_id UUID REFERENCES public.accounts(id),
    destination_account_id UUID REFERENCES public.accounts(id),
    credit_card_id UUID REFERENCES public.credit_cards(id),
    category_name TEXT NOT NULL,
    payment_method TEXT NOT NULL,
    frequency TEXT NOT NULL,
    next_due_date_epoch_millis BIGINT NOT NULL,
    auto_post BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.reminders (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    type TEXT NOT NULL,
    dedupe_key TEXT NOT NULL,
    title TEXT NOT NULL,
    message TEXT NOT NULL,
    related_entity_id UUID,
    trigger_at_epoch_millis BIGINT NOT NULL,
    is_triggered BOOLEAN NOT NULL DEFAULT FALSE,
    is_dismissed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT,
    UNIQUE (user_id, dedupe_key)
);

CREATE TABLE IF NOT EXISTS public.import_batches (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    file_name TEXT NOT NULL,
    file_format TEXT NOT NULL,
    target_account_id UUID REFERENCES public.accounts(id),
    target_credit_card_id UUID REFERENCES public.credit_cards(id),
    bank_parser_key TEXT NOT NULL DEFAULT 'GENERIC',
    total_rows INT NOT NULL,
    imported_rows INT NOT NULL,
    duplicate_rows INT NOT NULL,
    skipped_rows INT NOT NULL,
    status TEXT NOT NULL,
    error_summary TEXT,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.import_rows (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    batch_id UUID NOT NULL REFERENCES public.import_batches(id) ON DELETE CASCADE,
    row_index INT NOT NULL,
    effective_date_epoch_millis BIGINT NOT NULL,
    amount_paise BIGINT NOT NULL,
    is_credit BOOLEAN NOT NULL,
    merchant_or_narration TEXT NOT NULL,
    reference_number TEXT NOT NULL DEFAULT '',
    suggested_category TEXT NOT NULL,
    running_balance_paise BIGINT,
    row_hash TEXT NOT NULL,
    status TEXT NOT NULL,
    matched_transaction_id UUID REFERENCES public.transactions(id),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT
);

CREATE TABLE IF NOT EXISTS public.sync_operations (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    entity_type TEXT NOT NULL,
    entity_id UUID NOT NULL,
    op_type TEXT NOT NULL,
    payload_json JSONB NOT NULL,
    base_version BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS public.audit_events (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    entity_type TEXT NOT NULL,
    entity_id UUID NOT NULL,
    action TEXT NOT NULL,
    summary TEXT NOT NULL,
    device_id UUID NOT NULL,
    created_at BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_transactions_user_effective ON public.transactions (user_id, effective_at DESC);
CREATE INDEX IF NOT EXISTS idx_journal_entries_user_date ON public.journal_entries (user_id, entry_date DESC);
CREATE INDEX IF NOT EXISTS idx_loan_installments_due ON public.loan_installments (user_id, due_date_epoch_millis);
CREATE INDEX IF NOT EXISTS idx_card_statements_due ON public.card_statements (user_id, due_date_epoch_millis);
