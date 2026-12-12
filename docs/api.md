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
| 409 | `SLUG_TAKEN`, `EMAIL_TAKEN`, `CONFLICT`, `CONCURRENT_MODIFICATION` |
| 422 | regras de negócio (`WEAK_PASSWORD`, `INVALID_SLUG`, `INVALID_RESET_TOKEN`…) |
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
