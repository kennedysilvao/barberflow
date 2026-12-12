# Variáveis de ambiente

Modelo: [`.env.example`](../.env.example). **Nunca** versione o `.env`.

## PostgreSQL / Compose

| Variável | Obrigatória | Descrição |
|---|---|---|
| `POSTGRES_DB` | sim | Nome do banco |
| `POSTGRES_USER` / `POSTGRES_PASSWORD` | sim | Dono do schema (Flyway) |
| `POSTGRES_APP_USER` / `POSTGRES_APP_PASSWORD` | sim | Usuário de runtime (sujeito a RLS) |
| `POSTGRES_PORT` | não | Porta publicada no host (padrão 5432) |

## Backend

| Variável | Padrão | Descrição |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | — | `dev` (Swagger habilitado) ou `prod` (logs JSON) |
| `DB_URL` | `jdbc:postgresql://localhost:5432/barberflow` | URL JDBC |
| `DB_APP_USER` / `DB_APP_PASSWORD` | `POSTGRES_APP_*` | Credenciais de runtime |
| `DB_OWNER_USER` / `DB_OWNER_PASSWORD` | `POSTGRES_USER` / `POSTGRES_PASSWORD` | Credenciais do Flyway |
| `APP_FRONTEND_URL` | `http://localhost:3000` | Base dos links enviados por e-mail |
| `APP_COOKIE_SECURE` | `true` | Cookie de sessão só por HTTPS. Use `false` apenas em desenvolvimento via http |
| `MAIL_HOST` / `MAIL_PORT` | `localhost` / `1025` | Servidor SMTP |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | vazio | Autenticação SMTP |
| `MAIL_FROM` | `BarberFlow <nao-responda@barberflow.local>` | Remetente |

Limites de segurança (ajustáveis em `application.yml`, prefixo `app.security`): falhas por e-mail e por IP, janela, bloqueio da conta, validade do token de redefinição.

## Frontend

| Variável | Padrão | Descrição |
|---|---|---|
| `BACKEND_URL` | `http://localhost:8080` | Endereço do backend visto pelo servidor Next.js (runtime) |
