-- =============================================================================
-- BarberFlow — V8: proteção em Postgres gerenciado (Supabase)
--
-- O Supabase publica o schema public na Data API (REST) e, por privilégios padrão,
-- concede acesso a todas as tabelas novas para os papéis anon e authenticated.
-- Tabelas globais sem RLS (users, spring_session...) ficariam legíveis com a chave
-- pública do projeto. O BarberFlow não usa a Data API: só o backend acessa o banco.
--
-- Aqui esses papéis perdem todo acesso ao schema public, agora e no futuro.
-- Num PostgreSQL próprio (sem anon/authenticated) a migration não faz nada.
-- =============================================================================

DO $$
DECLARE
    r text;
BEGIN
    FOREACH r IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
            EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA public FROM %I', r);
            EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM %I', r);
            EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM %I', r);
            -- Objetos criados depois pelo usuário das migrations (o dono do schema).
            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I', r);
            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM %I', r);
            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON FUNCTIONS FROM %I', r);
            EXECUTE format('REVOKE USAGE ON SCHEMA public FROM %I', r);
        END IF;
    END LOOP;
END
$$;
