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
| `customers` | Nome, telefone `55DDDNÚMERO` (CHECK; só para contato, pode se repetir desde a V10), e-mail em minúsculas (único por barbearia desde a V10), nascimento, observações |
| `appointments` | Cliente, barbeiro, serviço, início/fim (`timestamptz`), **cópia** de nome, preço e duração do serviço no momento do agendamento, status, origem (`STAFF`/`ONLINE`), observações, dados do cancelamento, `idempotency_key` (única por barbearia), `manage_token_hash` (SHA-256, único) |
| `appointment_status_history` | Criação, mudanças de status, remarcações (horário e barbeiro anteriores) e edições, com quem fez (equipe ou cliente) e motivo |

**Conflito de horário garantido pelo banco:**

```sql
EXCLUDE USING gist (tenant_id WITH =, barber_id WITH =,
                    tstzrange(starts_at, ends_at, '[)') WITH &&)
  WHERE (status IN ('PENDING', 'CONFIRMED', 'COMPLETED'))
```

Cancelados e faltas liberam o horário; concluídos continuam ocupando.

## Tabelas (Fase 4, migration V4)

Todas com RLS. `appointments` ganhou `schedule_changed_at` (quando o horário foi definido; evita lembrete atrasado para quem marcou depois do momento do lembrete).

| Tabela | Descrição |
|---|---|
| `whatsapp_integrations`, `whatsapp_templates`, `whatsapp_messages`, `whatsapp_conversations` | Integração com o WhatsApp. Removidas na V10 |
| `notification_preferences` | Mensagens ativas e antecedência dos lembretes (em minutos, múltiplos de 60, de 1 h a 7 dias) |
| `notification_outbox` | Fila: agendamento, tipo, `dedup_key` (única por barbearia), horário esperado, status (`PENDING`, `PROCESSING`, `SENT`, `FAILED`, `SKIPPED`), tentativas, próxima tentativa, reserva (`lease_until`), motivo/erro. Índices parciais para a fila |

## Alterações da Fase 5 (migration V5)

- `tenant_settings.manager_can_view_revenue` (padrão `false`): o gerente só vê o faturamento estimado se o proprietário permitir.
- Os indicadores não têm tabela própria. São calculados a partir de `appointments`, usando o índice `appointments_time_ix` (`tenant_id, starts_at`). O preço vem de `price_cents`, copiado na marcação.

## Tabelas (Fase 6, migration V6)

| Tabela | Conteúdo |
|---|---|
| `tenants` (novas colunas) | `status_reason` (motivo do bloqueio) e `status_changed_at` |
| `subscription_plans` | Global, sem `tenant_id` nem RLS (`@GlobalEntity`): código único e imutável, nome, descrição, preço informativo, `max_barbers` e `max_staff_users` (1–1000 ou sem limite), `is_default` (índice único parcial: um só padrão; o padrão precisa estar ativo), `active`. Semente: "Padrão", sem limites |
| `tenant_subscriptions` | Uma por barbearia (`tenant_id` único, RLS): plano, situação (`TRIAL`, `ACTIVE`, `PAST_DUE`, `SUSPENDED`, `CANCELLED`), início, fim do teste, pago até e observações internas. Barbearias existentes receberam o plano padrão como `ACTIVE` |

## Row Level Security

Funções auxiliares: `app_current_tenant()` lê `app.tenant_id` e `app_is_system()` lê `app.system`. Política padrão:

```sql
USING (app_is_system() OR tenant_id = app_current_tenant())
WITH CHECK (app_is_system() OR tenant_id = app_current_tenant())
```

**Regra para novas migrations:** toda tabela com `tenant_id` precisa de `ENABLE ROW LEVEL SECURITY` e de uma política. O teste `everyTenantTableHasRowLevelSecurity` falha se alguma ficar de fora.

## V7 — Privacidade (Fase 7)

- `customers.phone` passa a aceitar `NULL`, só para clientes anonimizados (`customers_phone_required_ck`); nova coluna `anonymized_at`, e `customers_anonymized_ck` garante que um cliente anonimizado não guarda telefone, e-mail, nascimento, observações nem (até a V10) autorização de WhatsApp.
- `data_deletion_requests`: `tenant_id`, `customer_id` (FK composta), `source` (`CUSTOMER_LINK`, `STAFF`), `status` (`PENDING`, `COMPLETED`, `REJECTED`), `requested_at`, `resolved_at`, `resolved_by`, `resolution_note` (até 300). Índice único parcial: no máximo um pedido pendente por cliente. RLS com a política `tenant_isolation`.
- Índices para a limpeza por prazo: `audit_logs(created_at)` e, até a V10, os das tabelas do WhatsApp.

## V8 — Proteção em Postgres gerenciado

- Se existirem os papéis `anon` e `authenticated` (Supabase), eles perdem todo privilégio em tabelas, sequências e funções do schema `public`, inclusive nos privilégios padrão de objetos futuros, e o `USAGE` no schema. Isso fecha a Data API do Supabase sobre tabelas globais sem RLS (`users`, `spring_session`).
- Num PostgreSQL próprio (local, testes, servidor único) a migration não faz nada.
- Preparação e conferência no Supabase: [`infrastructure/supabase/`](../infrastructure/supabase/) e [deployment-free.md](deployment-free.md).

## V9 — Notificações por e-mail

- `appointments.contact_email` (removida na V10; até 254, minúsculo por *check constraint*): e-mail informado pelo cliente na página pública. As notificações daquele agendamento vão para ele; agendamentos da equipe usam `customers.email`. Fica no agendamento, e não no cadastro, para que quem agenda com o telefone de um cliente existente não troque o e-mail dele. O cadastro recebe esse e-mail só se ainda não tinha um.
- A anonimização (LGPD) apaga `contact_email` junto com as observações do agendamento.
- `notification_outbox.last_error` ganha o motivo `NO_EMAIL` (cliente sem e-mail). `NO_CONSENT` e `PLAN_RESTRICTED` ficam só no histórico dos envios antigos pelo WhatsApp.

## V10 — Remoção do WhatsApp

- Apaga as tabelas `whatsapp_integrations`, `whatsapp_templates`, `whatsapp_messages` e `whatsapp_conversations`, e os descartes `NO_CONSENT` e `PLAN_RESTRICTED` da `notification_outbox`.
- Remove o consentimento de WhatsApp de `customers` (`whatsapp_opt_in`, `_at`, `_source` e `customers_opt_in_ck`), `tenants.whatsapp` e `subscription_plans.whatsapp_enabled`. `customers_anonymized_ck` é recriada sem a autorização.
- O telefone do cliente passa a ser só contato: sai `customers_phone_uk`. Entra `customers_email_uk` (`tenant_id`, `email`), que identifica o cliente no agendamento online. Se já houver e-mails repetidos na barbearia, o cadastro mais antigo fica com o e-mail e os outros ficam sem.
- Sai `appointments.contact_email`. Antes, o e-mail informado na reserva vai para o cadastro do cliente que não tinha e-mail, se nenhum outro cliente da barbearia o usa. Os avisos passam a ir sempre para `customers.email`.
