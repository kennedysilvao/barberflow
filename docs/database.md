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
- Valores monetários em centavos (`integer`).
- Horários semanais em `time` (fuso da barbearia), dia da semana ISO (1 = segunda … 7 = domingo). Folgas em `timestamptz`.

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

## Tabelas (Fase 2, migration V2)

Todas com RLS e FKs compostas `(tenant_id, x_id)`.

| Tabela | Descrição |
|---|---|
| `media_files` | Imagens já processadas (PNG/JPEG, até 2 MB e 2048 px por CHECK). `tenants.logo_media_id` substituiu `logo_url` |
| `barbers` | Nome, telefone (`55` + DDD + número, CHECK), foto, status. `tenant_user_id` opcional e único liga o barbeiro a um acesso |
| `services` | Nome único por barbearia (sem diferenciar maiúsculas), preço em centavos, duração de 5 a 480 min em múltiplos de 5, status |
| `barber_services` | Serviços que cada barbeiro realiza |
| `business_hours` | Horário de funcionamento: um registro por dia aberto |
| `barber_working_hours` / `barber_breaks` | Jornada por dia e intervalos (almoço etc.) |
| `barber_time_off` | Folgas e bloqueios (`starts_at` < `ends_at`, motivo opcional) |
| `team_invitations` | Convites: e-mail, perfil, barbeiro a vincular, **hash** do token, expiração, aceite. Um convite pendente por e-mail e barbearia |

## Tabelas (Fase 3, migration V3)

Todas com RLS e FKs compostas. A migration cria a extensão `btree_gist` (extensão *trusted*: o dono do banco pode criá-la sem superusuário).

| Tabela | Descrição |
|---|---|
| `customers` | Nome, telefone `55DDDNÚMERO` (CHECK, único por barbearia), e-mail em minúsculas, nascimento, observações. Consentimento de WhatsApp: `whatsapp_opt_in`, data e origem (`ONLINE_BOOKING` ou `STAFF`), com CHECK de consistência |
| `appointments` | Cliente, barbeiro, serviço, início/fim (`timestamptz`), **cópia** de nome, preço e duração do serviço no momento do agendamento, status, origem (`STAFF`/`ONLINE`), observações, dados do cancelamento, `idempotency_key` (única por barbearia), `manage_token_hash` (SHA-256, único) |
| `appointment_status_history` | Criação, mudanças de status, remarcações (horário e barbeiro anteriores) e edições, com quem fez (equipe ou cliente) e motivo |

**Conflito de horário garantido pelo banco:**

```sql
EXCLUDE USING gist (tenant_id WITH =, barber_id WITH =,
                    tstzrange(starts_at, ends_at, '[)') WITH &&)
  WHERE (status IN ('PENDING', 'CONFIRMED', 'COMPLETED'))
```

Cancelados e faltas liberam o horário; concluídos continuam ocupando.

## Row Level Security

Funções auxiliares: `app_current_tenant()` lê `app.tenant_id` e `app_is_system()` lê `app.system`. Política padrão:

```sql
USING (app_is_system() OR tenant_id = app_current_tenant())
WITH CHECK (app_is_system() OR tenant_id = app_current_tenant())
```

**Regra para novas migrations:** toda tabela com `tenant_id` precisa de `ENABLE ROW LEVEL SECURITY` e de uma política. O teste `everyTenantTableHasRowLevelSecurity` falha se alguma ficar de fora.

## Modelo planejado (próximas fases)

`whatsapp_integrations`, `whatsapp_templates`, `whatsapp_messages`, `notification_preferences`, `notification_outbox`, `subscription_plans`, `tenant_subscriptions`, `data_deletion_requests`.
