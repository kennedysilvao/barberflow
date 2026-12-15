# API

A documentação interativa (OpenAPI) é gerada pelo springdoc e fica disponível **somente no perfil `dev`**:

- UI: http://localhost:8080/api/docs/ui
- JSON: http://localhost:8080/api/docs/openapi

## Convenções

- Base: `/api`. JSON em UTF-8.
- Autenticação por cookie de sessão `BF_SESSION` (obtido no login/cadastro).
- Requisições que alteram estado (`POST/PUT/PATCH/DELETE`) exigem o header `X-XSRF-TOKEN` com o valor do cookie `XSRF-TOKEN`. `GET /api/auth/csrf` garante o cookie.
- Erros no formato RFC 9457 (Problem Details), com `code` estável para o frontend:

```json
{ "status": 422, "code": "WEAK_PASSWORD", "detail": "A senha deve conter letras e números." }
```

Erros de validação trazem `errors: { campo: mensagem }`.

| Status | Uso |
|---|---|
| 400 | `VALIDATION_ERROR`, `MALFORMED_REQUEST` |
| 401 | `UNAUTHENTICATED`, `INVALID_CREDENTIALS` |
| 403 | `FORBIDDEN`, `CSRF_INVALID`, `ACCOUNT_UNAVAILABLE` |
| 404 | `NOT_FOUND` (inclusive para recursos de outra barbearia) |
| 409 | `SLUG_TAKEN`, `EMAIL_TAKEN`, `CONFLICT`, `CONCURRENT_MODIFICATION`, `SERVICE_NAME_TAKEN`, `INVITATION_PENDING`, `MEMBER_ALREADY_LINKED` |
| 413 | `FILE_TOO_LARGE` (upload acima de 5 MB) |
| 422 | regras de negócio (`WEAK_PASSWORD`, `INVALID_SLUG`, `INVALID_RESET_TOKEN`, `INVALID_PHONE`, `INVALID_SCHEDULE`, `INVALID_TIME_OFF`, `INVALID_DURATION`, `INVALID_IMAGE`, `INVALID_INVITATION`, `OWNER_IMMUTABLE`…) |
| 429 | `TOO_MANY_REQUESTS` |

## Endpoints (Fase 1)

| Método | Caminho | Acesso | Descrição |
|---|---|---|---|
| GET | `/api/auth/csrf` | público | Emite/retorna o token CSRF |
| POST | `/api/auth/register` | público | Cadastra barbearia e proprietário, e já inicia a sessão |
| POST | `/api/auth/login` | público | Login por e-mail e senha |
| POST | `/api/auth/logout` | autenticado | Encerra a sessão (204) |
| POST | `/api/auth/password/forgot` | público | Envia e-mail de redefinição (sempre 202) |
| POST | `/api/auth/password/reset` | público | Redefine a senha com o token |
| POST | `/api/auth/password/change` | autenticado | Troca a senha e encerra as outras sessões |
| GET | `/api/me` | autenticado | Usuário, barbearia ativa e permissões |
| GET | `/api/tenant` | membro da barbearia | Dados da barbearia atual |
| PUT | `/api/tenant` | `TENANT_SETTINGS_MANAGE` | Atualiza os dados cadastrais |
| GET | `/api/team` | `TEAM_VIEW` | Lista a equipe |
| GET | `/api/team/{id}` | `TEAM_VIEW` | Detalha um membro |
| GET | `/actuator/health` | público | Saúde da aplicação |

## Endpoints (Fase 2)

Uploads usam `multipart/form-data` com a parte `file` (PNG ou JPEG, até 5 MB). Telefones aceitam máscara e são gravados como `55DDDNÚMERO`. Horários em `HH:mm` no fuso da barbearia; `weekday` de 1 (segunda) a 7 (domingo).

| Método | Caminho | Acesso | Descrição |
|---|---|---|---|
| POST | `/api/auth/invitations/preview` | público | Mostra barbearia, e-mail e perfil de um convite (`{token}`) |
| POST | `/api/auth/invitations/accept` | público | Cria a conta com senha própria e já inicia a sessão |
| PUT / DELETE | `/api/tenant/logo` | `TENANT_SETTINGS_MANAGE` | Envia ou remove o logo |
| GET / PUT | `/api/tenant/settings` | leitura: membros; escrita: `TENANT_SETTINGS_MANAGE` | Fuso, intervalo de horários, antecedência, cancelamento, permissão do gerente sobre barbeiros |
| GET / PUT | `/api/business-hours` | leitura: membros; escrita: `TENANT_SETTINGS_MANAGE` | Horário de funcionamento semanal |
| GET | `/api/media/{id}` | membros | Imagem (logo ou foto) da própria barbearia |
| GET / POST | `/api/barbers` | leitura: membros; escrita: `BARBERS_MANAGE` | Lista ou cadastra barbeiros |
| GET / PUT | `/api/barbers/{id}` | idem | Detalha ou altera um barbeiro |
| PUT | `/api/barbers/{id}/status` | `BARBERS_MANAGE` | Ativa ou desativa (não há exclusão) |
| PUT / DELETE | `/api/barbers/{id}/photo` | `BARBERS_MANAGE` | Envia ou remove a foto |
| GET / PUT | `/api/barbers/{id}/schedule` | leitura: membros; escrita: `BARBERS_MANAGE` | Jornada semanal com intervalos |
| GET / POST | `/api/barbers/{id}/time-off` | idem | Folgas e bloqueios |
| DELETE | `/api/barbers/{id}/time-off/{timeOffId}` | `BARBERS_MANAGE` | Remove uma folga |
| GET / PUT | `/api/barbers/{id}/services` | leitura: membros; escrita: `BARBERS_MANAGE` | Serviços que o barbeiro realiza |
| GET / POST | `/api/services` | leitura: membros; escrita: `SERVICES_MANAGE` | Lista ou cadastra serviços (preço em centavos, duração múltipla de 5 min) |
| GET / PUT | `/api/services/{id}` | idem | Detalha ou altera |
| PUT | `/api/services/{id}/status` | `SERVICES_MANAGE` | Ativa ou desativa (não há exclusão) |
| PUT | `/api/team/{id}` | `TEAM_MANAGE` | Altera perfil ou status de um membro (o proprietário é imutável) |
| GET / POST | `/api/team/invitations` | `TEAM_VIEW` / `TEAM_MANAGE` | Lista ou envia convites por e-mail |
| POST | `/api/team/invitations/{id}/resend` | `TEAM_MANAGE` | Gera novo link e reenvia |
| DELETE | `/api/team/invitations/{id}` | `TEAM_MANAGE` | Cancela o convite |

## Endpoints (Fase 3)

Datas e horas de agendamento trafegam como horário local da barbearia (`yyyy-MM-ddTHH:mm:ss`, sem fuso); o backend converte com o fuso configurado. Valores em centavos.

| Método | Caminho | Acesso | Descrição |
|---|---|---|---|
| GET | `/api/customers?q&page&size` | `CUSTOMERS_MANAGE` | Busca por nome ou, se `q` tiver só dígitos, por telefone. Resposta `{items, page, size, total}` (máx. 100 por página) |
| POST / GET / PUT | `/api/customers`, `/api/customers/{id}` | `CUSTOMERS_MANAGE` | Cadastra, detalha ou altera (nome, telefone, e-mail, nascimento, observações, consentimento de WhatsApp) |
| GET | `/api/customers/{id}/appointments` | `CUSTOMERS_MANAGE` | Histórico de atendimentos do cliente (até 200) |
| GET | `/api/appointments?from&to&barberId` | `APPOINTMENTS_OWN` | Agenda do período (máx. 42 dias). Sem `APPOINTMENTS_MANAGE`, só os do próprio barbeiro |
| GET | `/api/appointments/{id}` | `APPOINTMENTS_OWN` | Detalhe, histórico de status e observações do cliente |
| GET | `/api/appointments/availability?serviceId&barberId&date&ignoreAppointmentId` | `APPOINTMENTS_MANAGE` | Horários livres (`barberId` opcional = qualquer profissional) |
| POST | `/api/appointments` | `APPOINTMENTS_MANAGE` | Cria agendamento já confirmado. Aceita `idempotencyKey` |
| PUT | `/api/appointments/{id}` | `APPOINTMENTS_MANAGE` | Remarca (data, hora, barbeiro, serviço) ou altera observações |
| POST | `/api/appointments/{id}/status` | `APPOINTMENTS_OWN` | Confirma, conclui, marca falta ou cancela (com motivo). Barbeiro só conclui ou marca falta nos próprios |

Transições: `PENDING → CONFIRMED | CANCELLED`; `CONFIRMED → COMPLETED | NO_SHOW | CANCELLED`. Concluir e marcar falta só depois do início.

### Rotas públicas (sem login)

O tenant é resolvido no servidor a partir do `slug`; nenhum ID de barbearia vem do cliente.

| Método | Caminho | Descrição |
|---|---|---|
| GET | `/api/public/barbershops/{slug}` | Nome, logo, regras, serviços ativos e barbeiros ativos que os realizam (sem telefones) |
| GET | `/api/public/barbershops/{slug}/availability?serviceId&barberId&date` | Horários livres, respeitando antecedência mínima e limite de dias |
| GET | `/api/public/barbershops/{slug}/media/{id}` | Só o logo e fotos de barbeiros ativos |
| POST | `/api/public/barbershops/{slug}/appointments` | Agenda sem conta (nome, telefone e **e-mail obrigatório**, para onde vão os avisos do agendamento). Devolve o token de gestão **uma única vez** |
| POST | `/api/public/appointments/lookup` | Consulta um agendamento pelo token (`{token}` no corpo) |
| POST | `/api/public/appointments/cancel` | Cancela pelo token, dentro do prazo de cancelamento |

### Códigos de erro novos

| Código | HTTP | Quando |
|---|---|---|
| `CUSTOMER_PHONE_TAKEN` | 409 | Telefone já cadastrado na barbearia |
| `SLOT_UNAVAILABLE` | 409 | Horário ocupado (inclusive em corrida entre duas requisições) |
| `BARBER_UNAVAILABLE` | 409 | Fora da jornada, em intervalo ou folga |
| `CUSTOMER_OVERLAP` | 409 | O cliente já tem atendimento nesse horário |
| `DUPLICATE_REQUEST` | 409 | Mesma `idempotencyKey` com dados diferentes |
| `INVALID_TIME`, `TOO_SOON`, `TOO_FAR` | 422 | Horário fora da grade, no passado/antecedência mínima, além do limite de dias |
| `INVALID_SERVICE`, `INVALID_RANGE`, `INVALID_BIRTH_DATE` | 422 | Serviço inativo, período maior que 42 dias, data de nascimento inválida |
| `INVALID_STATUS_TRANSITION`, `APPOINTMENT_CLOSED`, `APPOINTMENT_NOT_STARTED` | 422 | Regras de status |
| `TOO_MANY_BOOKINGS` | 422 | Cliente já tem 3 agendamentos online em aberto |
| `CANCELLATION_WINDOW_CLOSED` | 422 | Cancelamento pelo cliente fora do prazo |
| `TOO_MANY_REQUESTS` | 429 | Limites das rotas públicas |

## Endpoints (Fase 4)

Nenhuma resposta contém o access token da Meta.

| Método | Caminho | Acesso | Descrição |
|---|---|---|---|
| GET | `/api/whatsapp` | `WHATSAPP_MANAGE` | Situação da integração: `NOT_CONFIGURED`, `PENDING`, `CONNECTED` ou `ERROR`; número, nome verificado, último erro |
| GET / PUT | `/api/whatsapp/templates` | `WHATSAPP_MANAGE` | Nome e idioma do modelo de cada finalidade (`CONFIRMATION`, `REMINDER`, `CANCELLATION`, `RESCHEDULE`) |
| POST | `/api/whatsapp/templates/check` | `WHATSAPP_MANAGE` | Consulta na Meta o status dos modelos configurados |
| GET / PUT | `/api/notifications/preferences` | `NOTIFICATIONS_MANAGE` | E-mails ativos e antecedência dos dois lembretes (1 a 168 h) |
| GET | `/api/notifications?status&page&size` | `NOTIFICATIONS_MANAGE` | Histórico: tipo, situação na fila, tentativas, motivo/erro (`deliveryStatus` só em envios antigos pelo WhatsApp) |
| GET | `/api/admin/whatsapp?q` | SUPER_ADMIN | Barbearias com a situação do WhatsApp e falhas dos últimos 7 dias |
| GET | `/api/admin/whatsapp/{tenantId}` | SUPER_ADMIN | Configuração (IDs, `tokenConfigured`), modelos e falhas recentes |
| PUT | `/api/admin/whatsapp/{tenantId}` | SUPER_ADMIN | Grava Phone Number ID, WABA ID e token (opcional ao corrigir só os IDs) e valida na Meta |
| POST | `/api/admin/whatsapp/{tenantId}/validate` | SUPER_ADMIN | Valida de novo credenciais e modelos |
| DELETE | `/api/admin/whatsapp/{tenantId}` | SUPER_ADMIN | Desconecta e apaga as credenciais |
| GET | `/api/webhooks/whatsapp` | público (Meta) | Verificação da URL (`hub.mode`, `hub.verify_token`, `hub.challenge`) |
| POST | `/api/webhooks/whatsapp` | público, com assinatura `X-Hub-Signature-256` | Status de entrega e mensagens recebidas. Sem CSRF; 401 se a assinatura for inválida, 503 se o webhook não estiver configurado |

### Códigos de erro novos

| Código | HTTP | Quando |
|---|---|---|
| `PHONE_NUMBER_IN_USE` | 409 | O Phone Number ID já está conectado a outra barbearia |
| `TOKEN_REQUIRED` | 422 | Primeira configuração sem access token |
| `WHATSAPP_NOT_CONFIGURED` | 422 | Validar, verificar modelos ou desconectar sem integração |
| `META_REQUEST_FAILED` | 422 | A Meta recusou a consulta de modelos (mensagem resumida, sem token) |
| `INVALID_TEMPLATES` | 422 | Não foram informados os quatro modelos |
| `INVALID_REMINDER`, `DUPLICATE_REMINDER` | 422 | Antecedência fora de 1 a 168 h, ou dois lembretes com a mesma antecedência |
| `ENCRYPTION_NOT_CONFIGURED` | 503 | Servidor sem `APP_CREDENTIALS_KEY` |
| `INVALID_SIGNATURE` | 401 | Webhook com assinatura ausente ou inválida |
| `WEBHOOK_NOT_CONFIGURED` | 503 | Servidor sem `META_APP_SECRET` |

## Endpoints (Fase 5)

Datas no fuso da barbearia, `yyyy-MM-dd`, inclusivas. Período de até 366 dias.

| Método | Caminho | Acesso | Descrição |
|---|---|---|---|
| GET | `/api/dashboard?from&to` | `DASHBOARD_VIEW` (proprietário e gerente) | Situação atual (`snapshot`: hoje, semana de segunda a domingo, futuros em aberto) e indicadores do período: totais por status, cancelamentos por quem cancelou, origem, série diária, serviços mais agendados e desempenho dos barbeiros |
| GET | `/api/dashboard/report?type&from&to` | `DASHBOARD_VIEW` | CSV (`;`, vírgula decimal, BOM UTF-8). `type`: `APPOINTMENTS` (um agendamento por linha), `BARBERS` ou `SERVICES`. Cada exportação é auditada (`REPORT_EXPORTED`) |

**Faturamento estimado.** `revenueCents`, `averageTicketCents` e os valores por dia, serviço e barbeiro vêm `null` para quem não tem `REVENUE_VIEW`; nesse caso o CSV não traz a coluna de valor. O proprietário sempre tem essa permissão. O gerente só a recebe se `managerCanViewRevenue` estiver ligado (novo campo obrigatório em `PUT /api/tenant/settings`).

**Regras de cálculo.**
- Um agendamento entra no período pela data de início.
- "Agendamentos" (`booked`) não inclui os cancelados.
- O faturamento estimado soma o preço registrado nos agendamentos concluídos.

**Novo código de erro:** `INVALID_PERIOD` (422), quando o período está invertido ou passa de 366 dias. Parâmetro ausente agora responde 400 `MALFORMED_REQUEST` em todos os endpoints; antes respondia 500.

## Endpoints (Fase 6)

Área da plataforma: todas as rotas `/api/admin/**` exigem SUPER_ADMIN (403 para os perfis de barbearia, 401 sem sessão).

| Método | Caminho | Acesso | Descrição |
|---|---|---|---|
| GET | `/api/admin/overview` | SUPER_ADMIN | Barbearias por situação e novas em 30 dias, assinaturas por situação, barbearias por plano, usuários e barbeiros ativos, agendamentos em 30 dias, WhatsApp por situação, falhas em 7 dias e as últimas barbearias |
| GET | `/api/admin/tenants?q&status&page&size` | SUPER_ADMIN | Busca paginada por nome, slug ou e-mail (curingas `% _ \\` são ignorados). Cada linha traz assinatura, uso e situação do WhatsApp (`null` = não configurado) |
| POST | `/api/admin/tenants` | SUPER_ADMIN | Cria a barbearia e o proprietário **sem senha**: ele recebe por e-mail um link (72 h) para defini-la. `planId` opcional (padrão: plano padrão) e `subscriptionStatus` obrigatório |
| GET | `/api/admin/tenants/{id}` | SUPER_ADMIN | Detalhe: resumo, dados cadastrais, motivo e data do bloqueio, proprietários e uso × limites do plano |
| PUT | `/api/admin/tenants/{id}` | SUPER_ADMIN | Edita os dados cadastrais (mesmo corpo de `PUT /api/tenant`; o slug não muda) |
| POST | `/api/admin/tenants/{id}/block` | SUPER_ADMIN | Bloqueia com motivo obrigatório (até 300 caracteres). Efeito imediato: sessões caem, login responde 403 `ACCOUNT_UNAVAILABLE`, página pública e link de gestão do cliente respondem 404 e as mensagens pendentes são descartadas |
| POST | `/api/admin/tenants/{id}/activate` | SUPER_ADMIN | Reativa e limpa o motivo |
| PUT | `/api/admin/tenants/{id}/subscription` | SUPER_ADMIN | Plano, situação (`TRIAL`, `ACTIVE`, `PAST_DUE`, `SUSPENDED`, `CANCELLED`), fim do teste, pago até e observações internas |
| GET | `/api/admin/tenants/{id}/users` | SUPER_ADMIN | Vínculos da barbearia (nome, e-mail, perfil, situação, último acesso) |
| POST | `/api/admin/tenants/{id}/owner-access` | SUPER_ADMIN | Reenvia ao proprietário o link para definir a senha (204) |
| GET | `/api/admin/plans` | SUPER_ADMIN | Planos com a quantidade de barbearias em cada um |
| POST | `/api/admin/plans` | SUPER_ADMIN | Cria (`code` imutável + `terms`: nome, descrição, preço informativo, máx. de barbeiros, máx. de acessos, WhatsApp) |
| PUT | `/api/admin/plans/{id}` | SUPER_ADMIN | Edita `terms` e `active` |
| POST | `/api/admin/plans/{id}/default` | SUPER_ADMIN | Define o plano usado em novos cadastros |
| GET | `/api/plan` | `TENANT_SETTINGS_MANAGE` | Plano, situação, datas e uso × limites da própria barbearia (sem observações internas) |

**Limites.** Valem só para o que é novo: cadastrar ou reativar barbeiro, convidar ou reativar acesso. Os acessos contam vínculos ativos e convites pendentes, incluindo o proprietário. Nada que já existe é desativado. Plano sem WhatsApp faz as mensagens serem descartadas com motivo `PLAN_RESTRICTED`; barbearia bloqueada, com `ACCOUNT_BLOCKED`.

**Cobrança.** Não há gateway nem cobrança automática. Preço, situação e datas são controlados manualmente pela plataforma. A situação da assinatura é informativa; o que libera ou bloqueia o acesso é a situação da barbearia.

### Códigos de erro novos

| Código | Status | Quando |
|---|---|---|
| `PLAN_LIMIT_REACHED` | 422 | Barbeiro ou acesso além do limite do plano |
| `PLAN_CODE_TAKEN` | 409 | Código de plano repetido |
| `DEFAULT_PLAN_REQUIRED` | 422 | Tentativa de desativar o plano padrão |
| `PLAN_INACTIVE` | 422 | Plano inativo escolhido como padrão ou para uma barbearia |
| `INVALID_SUBSCRIPTION_DATES` | 422 | "Pago até" anterior ao fim do teste |
| `REASON_REQUIRED` | 422 | Bloqueio sem motivo |
| `OWNER_NOT_FOUND` | 422 | Reenvio de acesso para barbearia sem proprietário ativo |

## Fase 7 — Privacidade (LGPD) e limites

| Método | Rota | Permissão | Descrição |
|---|---|---|---|
| POST | `/api/public/appointments/data-deletion` | pública (token) | Corpo `{ "token" }` (o mesmo do link de gestão). Registra o pedido de exclusão do cliente e responde **202**. Repetir não cria outro pedido. Token desconhecido → 404. Limite de 10 pedidos por IP por hora |
| GET | `/api/privacy/requests?status` | `CUSTOMER_DATA_ERASE` (proprietário) | Pedidos de exclusão da barbearia (`PENDING`, `COMPLETED`, `REJECTED`; sem filtro, os 200 mais recentes) |
| POST | `/api/privacy/customers/{customerId}/anonymize` | `CUSTOMER_DATA_ERASE` | Exclui os dados pessoais do cliente: nome vira "Cliente removido"; telefone, e-mail, nascimento, observações e autorização de WhatsApp são apagados, assim como observações e motivos do cliente nos agendamentos. A conversa do WhatsApp é esquecida. Conclui o pedido pendente ou registra um pedido da equipe. Os agendamentos ficam, sem dados pessoais, para os indicadores |
| POST | `/api/privacy/requests/{id}/reject` | `CUSTOMER_DATA_ERASE` | Recusa um pedido pendente com motivo obrigatório (até 300 caracteres), ex.: obrigação legal de guarda |

`customer.phone` passou a poder ser `null` (cliente anonimizado), e o cliente ganhou `anonymizedAt`. Cliente anonimizado não pode ser editado nem receber novos agendamentos da equipe.

**Descadastro pelo WhatsApp.** Uma mensagem recebida com `SAIR`, `PARAR`, `STOP`, `DESCADASTRAR`, `PARAR DE RECEBER` ou `CANCELAR MENSAGENS` (texto ou botão, sem diferença de acento ou maiúsculas) retira a autorização do cliente com aquele telefone e cancela os envios pendentes. O texto é lido só em memória.

**Limite geral.** Cada usuário autenticado tem até 600 requisições por minuto em toda a API (`app.security.api-rate-limit`). Acima disso: **429** `TOO_MANY_REQUESTS` com o header `Retry-After` (segundos).

### Códigos de erro novos

| Código | Status | Quando |
|---|---|---|
| `CUSTOMER_ANONYMIZED` | 409 / 422 | Anonimizar de novo (409); editar ou agendar para cliente já anonimizado (422) |
| `CUSTOMER_HAS_OPEN_APPOINTMENTS` | 422 | Cliente ainda tem agendamento pendente ou confirmado no futuro: cancele antes |
| `REQUEST_ALREADY_RESOLVED` | 409 | Recusar pedido que já foi atendido ou recusado |
| `REASON_REQUIRED` | 422 | Recusa sem motivo |
| `TOO_MANY_REQUESTS` | 429 | Limite geral por usuário ou limite das rotas públicas |
