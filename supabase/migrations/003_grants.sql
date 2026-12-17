-- Hisab 360 Role Grants (003_grants.sql)
-- Required in PostgreSQL alongside RLS policies so authenticated users can read/write
-- their own rows (still strictly restricted by auth.uid() = user_id RLS policies).

GRANT USAGE ON SCHEMA public TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO authenticated;
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon;
