-- =============================================================================
-- BarblyDigital — preparação do banco no Supabase (rodar UMA vez, no SQL Editor,
-- ANTES do primeiro deploy do backend). Guia: docs/deployment-free.md.
--
-- Cria o usuário de runtime da aplicação. Ele não é dono das tabelas e não tem
-- BYPASSRLS, então as políticas de Row Level Security valem para ele. As tabelas
-- são criadas pelo Flyway com o usuário postgres (dono do schema).
--
-- Antes de rodar: troque a senha abaixo por uma senha forte e guarde-a no cofre.
-- Ela vai para DB_APP_PASSWORD no Render. Depois de rodar, apague-a do editor.
-- =============================================================================

CREATE ROLE barberflow_app LOGIN PASSWORD 'TROQUE-POR-UMA-SENHA-FORTE'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;

GRANT CONNECT ON DATABASE postgres TO barberflow_app;
GRANT USAGE ON SCHEMA public TO barberflow_app;
