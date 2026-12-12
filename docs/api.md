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
