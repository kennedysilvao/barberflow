#!/bin/sh
# Executado pelo entrypoint oficial do Postgres somente na PRIMEIRA inicialização
# do volume. Cria o usuário de runtime da aplicação, que não é dono das tabelas
# e, por isso, fica sujeito às políticas de Row Level Security.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v app_user="$POSTGRES_APP_USER" -v app_password="$POSTGRES_APP_PASSWORD" -v db="$POSTGRES_DB" <<-'EOSQL'
	CREATE ROLE :"app_user" LOGIN PASSWORD :'app_password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
	GRANT CONNECT ON DATABASE :"db" TO :"app_user";
	GRANT USAGE ON SCHEMA public TO :"app_user";
EOSQL
