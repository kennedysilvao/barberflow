# Banco de dados

PostgreSQL 18. Schema versionado **somente** por Flyway (`backend/src/main/resources/db/migration`). O Hibernate roda em `ddl-auto: validate` e nunca cria tabelas.

## Usuários do banco

| Usuário | Uso | Observações |
|---|---|---|
| `POSTGRES_USER` (ex.: `barberflow_owner`) | Flyway (migrations) | Dono das tabelas. Em produção, **não** use superusuário. |
| `POSTGRES_APP_USER` (ex.: `barberflow_app`) | Aplicação em execução | Não é dono e não tem `BYPASSRLS`, portanto está sujeito às políticas de RLS. Recebe `SELECT/INSERT/UPDATE/DELETE` via `ALTER DEFAULT PRIVILEGES`. |

O usuário de aplicação é criado por `infrastructure/postgres/init/01-app-role.sh` na primeira inicialização do volume.

## Convenções

- PK `uuid` gerado na aplicação (**UUID v7**, ordenável no tempo e seguro para expor).
- `created_at`, `updated_at` (`timestamptz`, UTC) e `version` (lock otimista).
- Textos normalizados: e-mail e slug em minúsculas, garantido por CHECK. CNPJ e CEP só com dígitos.
- Valores monetários (próximas fases) em centavos (`integer`).

## Tabelas (Fase 1)

| Tabela | RLS | Descrição |
|---|---|---|
| `tenants` | `id = tenant atual` | Barbearia: dados cadastrais, `slug` único (página pública), fuso horário, status |
| `tenant_settings` | sim | Regras de agendamento (antecedência, dias futuros, cancelamento, confirmação automática) |
| `users` | não (global) | Conta de acesso: e-mail único, hash Argon2id, `platform_role`, bloqueio por tentativas |
| `tenant_users` | sim | Vínculo usuário × barbearia com perfil (`OWNER`/`MANAGER`/`BARBER`). Permite um usuário em várias barbearias |
| `password_reset_tokens` | não (do usuário) | Apenas o **hash SHA-256** do token, uso único, expiração |
| `audit_logs` | sim (`tenant_id` nulo = evento da plataforma) | Eventos administrativos, sem dados sensíveis |
| `spring_session`, `spring_session_attributes` | não | Sessões HTTP |

## Row Level Security

Funções auxiliares: `app_current_tenant()` lê `app.tenant_id` e `app_is_system()` lê `app.system`. Política padrão:

```sql
USING (app_is_system() OR tenant_id = app_current_tenant())
WITH CHECK (app_is_system() OR tenant_id = app_current_tenant())
```

**Regra para novas migrations:** toda tabela com `tenant_id` precisa de `ENABLE ROW LEVEL SECURITY` e de uma política. O teste `everyTenantTableHasRowLevelSecurity` falha se alguma ficar de fora.

## Modelo planejado (próximas fases)

`barbers`, `services`, `barber_services`, `business_hours`, `barber_working_hours`, `barber_breaks`, `barber_time_off`, `customers`, `appointments` (com *exclusion constraint* `btree_gist` contra conflito de horário), `appointment_status_history`, `whatsapp_integrations`, `whatsapp_templates`, `whatsapp_messages`, `notification_preferences`, `notification_outbox`, `subscription_plans`, `tenant_subscriptions`, `data_deletion_requests`.
