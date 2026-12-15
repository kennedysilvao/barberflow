# BarblyDigital — instruções para agentes

SaaS multiempresa de gestão de barbearias. Leia `PROGRESS.md` (fase atual) e `docs/architecture.md` antes de mudar algo.

## Regras do projeto
- Trabalho por fases; **não iniciar uma fase sem autorização do usuário**. Ao fim de cada fase: rodar todos os testes, validar ponta a ponta, atualizar `PROGRESS.md` e fazer commit.
- Idioma: código em inglês; mensagens ao usuário final, docs e commits em português.
- Não inventar credenciais nem respostas da API da Meta. Nunca versionar `.env`.

## Multi-tenancy (obrigatório)
- Toda entidade de barbearia **estende `TenantScopedEntity`**. Exceções exigem `@GlobalEntity("motivo")`.
- Toda nova tabela com `tenant_id` precisa de `ENABLE ROW LEVEL SECURITY` + política `tenant_isolation` na migration (o teste `everyTenantTableHasRowLevelSecurity` cobra isso).
- Relações entre entidades do tenant usam FK composta `(tenant_id, x_id)` → `UNIQUE (tenant_id, id)`.
- O tenant vem **só** da sessão (`TenantContext`). Nunca aceite `tenantId` vindo do cliente.
- Acesso sem filtro de tenant: somente `TenantTransactions.inSystem(...)` em classe com `@SystemAccess("motivo")`.
- Proibido `@Query(nativeQuery = true)` em repositórios.
- Cada endpoint novo de dados de barbearia precisa de teste cross-tenant (outro tenant → 404).

## Comandos
- Backend (no Windows, `JAVA_HOME` apontando para o JDK 25): `cd backend && ./mvnw test`. Precisa do Docker em execução.
- Frontend: `cd frontend && npx tsc --noEmit && npm run lint && npm run build`.
- Infra local: `docker compose up -d`; stack completa: `docker compose --profile app up -d --build`.
- O frontend usa Next.js 16, que tem mudanças incompatíveis: consulte `frontend/node_modules/next/dist/docs/` (ex.: `middleware` agora é `proxy.ts`).
- Com `cacheComponents`, resolva `params` de rotas dinâmicas e use `usePathname` em layouts **dentro de `<Suspense>`**, senão o build falha.
