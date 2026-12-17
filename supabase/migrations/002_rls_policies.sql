-- Hisab 360 Row Level Security Policies (002_rls_policies.sql)
-- Strict per-user isolation enforced server-side via auth.uid().

ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;
CREATE POLICY users_owner_policy ON public.users
    USING (auth.uid() = id)
    WITH CHECK (auth.uid() = id);

DO $$
DECLARE
    tbl TEXT;
    tables TEXT[] := ARRAY[
        'devices', 'accounts', 'payment_apps', 'account_payment_apps',
        'categories', 'transactions', 'transaction_sources',
        'ledger_accounts', 'journal_entries', 'journal_lines',
        'loans', 'loan_installments', 'loan_payments',
        'credit_cards', 'card_statements', 'card_transactions',
        'card_payments', 'card_emi_plans', 'card_emi_installments',
        'budgets', 'budget_categories', 'recurring_transactions',
        'reminders', 'import_batches', 'import_rows',
        'sync_operations', 'audit_events'
    ];
BEGIN
    FOREACH tbl IN ARRAY tables LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY;', tbl);
        EXECUTE format(
            'CREATE POLICY %I_owner_select ON public.%I FOR SELECT USING (auth.uid() = user_id);',
            tbl, tbl
        );
        EXECUTE format(
            'CREATE POLICY %I_owner_insert ON public.%I FOR INSERT WITH CHECK (auth.uid() = user_id);',
            tbl, tbl
        );
        EXECUTE format(
            'CREATE POLICY %I_owner_update ON public.%I FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);',
            tbl, tbl
        );
        EXECUTE format(
            'CREATE POLICY %I_owner_delete ON public.%I FOR DELETE USING (auth.uid() = user_id);',
            tbl, tbl
        );
    END LOOP;
END $$;

-- Posted journal entries are immutable once created; disallow updates to debit/credit totals.
CREATE OR REPLACE FUNCTION public.prevent_journal_mutation()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.total_debits_paise <> NEW.total_debits_paise
       OR OLD.total_credits_paise <> NEW.total_credits_paise
       OR OLD.idempotency_key <> NEW.idempotency_key THEN
        RAISE EXCEPTION 'Posted journal entries are immutable; post a reversing entry instead.';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_immutable_journal_entries ON public.journal_entries;
CREATE TRIGGER trg_immutable_journal_entries
    BEFORE UPDATE ON public.journal_entries
    FOR EACH ROW
    EXECUTE FUNCTION public.prevent_journal_mutation();

-- Ensure authenticated role has table privileges (strictly filtered by RLS above)
GRANT USAGE ON SCHEMA public TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO authenticated;
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon;
