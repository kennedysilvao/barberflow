-- Executado pelo Testcontainers ao iniciar o Postgres de teste (como superusuário).
-- Espelha infrastructure/postgres/init/01-app-role.sh.
CREATE ROLE barberflow_app LOGIN PASSWORD 'app-test' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
GRANT USAGE ON SCHEMA public TO barberflow_app;
