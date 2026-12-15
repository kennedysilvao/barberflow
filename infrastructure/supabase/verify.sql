-- =============================================================================
-- BarblyDigital — conferência do banco no Supabase (rodar no SQL Editor DEPOIS do
-- primeiro deploy do backend, quando o Flyway já aplicou as migrations).
-- Todas as linhas devem mostrar ok = true.
-- =============================================================================

SELECT 'usuário de runtime sem superusuário nem BYPASSRLS' AS verificacao,
       NOT rolsuper AND NOT rolbypassrls AND NOT rolcreaterole AS ok
FROM pg_roles WHERE rolname = 'barberflow_app'

UNION ALL
SELECT 'usuário de runtime não é dono de nenhuma tabela',
       NOT EXISTS (SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tableowner = 'barberflow_app')

UNION ALL
SELECT 'toda tabela com tenant_id tem RLS ligado',
       NOT EXISTS (
           SELECT 1 FROM information_schema.columns col
           JOIN pg_class c ON c.relname = col.table_name
           JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
           WHERE col.table_schema = 'public' AND col.column_name = 'tenant_id' AND NOT c.relrowsecurity)

UNION ALL
SELECT 'anon e authenticated não leem usuários nem sessões (Data API)',
       NOT has_table_privilege('anon', 'public.users', 'SELECT')
       AND NOT has_table_privilege('authenticated', 'public.users', 'SELECT')
       AND NOT has_table_privilege('anon', 'public.spring_session', 'SELECT')
       AND NOT has_table_privilege('authenticated', 'public.spring_session', 'SELECT')

UNION ALL
SELECT 'anon e authenticated sem privilégio em nenhuma tabela',
       NOT EXISTS (
           SELECT 1 FROM information_schema.role_table_grants
           WHERE table_schema = 'public' AND grantee IN ('anon', 'authenticated'))

UNION ALL
SELECT 'migrations aplicadas até a V10',
       EXISTS (SELECT 1 FROM flyway_schema_history WHERE version = '10' AND success);
