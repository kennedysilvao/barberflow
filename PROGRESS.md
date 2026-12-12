# Progresso do projeto BarberFlow

| Fase | Status | Data |
|---|---|---|
| 0. Ambiente | ✅ Concluída | 2026-12-12 |
| 1. Fundação | ✅ Concluída | 2026-12-12 |
| 2. Gestão da barbearia | ⏳ Aguardando autorização | |
| 3. Agendamentos | — | |
| 4. WhatsApp | — | |
| 5. Dashboard | — | |
| 6. Administração SaaS | — | |
| 7. Qualidade e lançamento | — | |

## Fase 1 — Fundação (2026-12-12)

**Entregue**
- Monorepo com `backend/`, `frontend/`, `infrastructure/`, `docs/`; Docker Compose (Postgres 18, Mailpit, backend, frontend).
- Backend Spring Boot 4.2 / Java 25: módulos `shared`, `auth`, `tenant`, `user`, `audit`.
- Flyway V1: `tenants`, `tenant_settings`, `users`, `tenant_users`, `password_reset_tokens`, `audit_logs`, sessões.
- Multi-tenancy em 3 camadas: Hibernate `@TenantId`, Row Level Security no PostgreSQL, constraints para FKs compostas.
- Autenticação: cadastro de barbearia + proprietário, login, logout, recuperação e troca de senha, sessão JDBC com cookie HttpOnly, CSRF, Argon2id, limite de tentativas, bloqueio de conta.
- RBAC: OWNER / MANAGER / BARBER / SUPER_ADMIN, com matriz de permissões em código.
- Auditoria de eventos administrativos.
- Frontend Next.js 16: landing, login, cadastro, recuperação/redefinição de senha, painel com sidebar responsiva, Minha conta, dados da Barbearia, Equipe (somente leitura).
- Documentação inicial completa (`docs/`).

**Testes:** 61 testes no backend, todos passando (unitários, integração com PostgreSQL real, isolamento multi-tenant, RLS, arquitetura). Frontend: typecheck, lint e build de produção sem erros. Fluxo ponta a ponta validado contra a stack em containers.

**Problemas encontrados e resolvidos**
- Spring Modulith compatível só em milestone → substituído por regras ArchUnit.
- `citext`/`char(n)` incompatíveis com binding JDBC/validação do Hibernate → `varchar` + normalização + CHECK.
- Rewrite externo do Next.js não repassava o IP do cliente (o limite por IP seria global) → proxy próprio em Route Handler.
- Spring Boot criava usuário padrão em memória → autoconfiguração desativada.
- Imagem JRE sem `wget` → healthcheck via `/dev/tcp` do bash.

**Pendências**
- Em produção, o proxy reverso deve sobrescrever `X-Forwarded-For` (ver `docs/deployment.md`).
- Textos de termos de uso e política de privacidade (jurídico).
- SMTP de produção.
- Cadastro de SUPER_ADMIN é manual (SQL) até a Fase 6.

## Decisões registradas
- Perfis/permissões em enum + matriz em código, em vez de tabelas `roles`/`permissions` (ver `docs/architecture.md`).
- Sessão server-side em vez de JWT (revogação imediata, nada no `localStorage`).
- Outbox de notificações no PostgreSQL, sem Redis no MVP (Fase 4).
