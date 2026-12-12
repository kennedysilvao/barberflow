# Testes

## Executar

```bash
# Backend: requer Docker em execução (Testcontainers sobe um PostgreSQL 18)
cd backend
./mvnw test

# Frontend
cd frontend
npx tsc --noEmit && npm run lint && npm run build
```

Os testes de integração **não** usam H2. Eles rodam contra PostgreSQL real, com o mesmo arranjo de usuários de produção (owner para o Flyway e usuário de runtime sujeito a RLS), servidor HTTP real em porta aleatória e um cliente HTTP que guarda cookies e envia o CSRF como um navegador. Nenhum teste depende de serviços externos: o e-mail é substituído por `RecordingEmailSender`.

## Cobertura (Fase 1): 61 testes

| Classe | O que comprova |
|---|---|
| `AuthFlowIntegrationTest` (16) | Cadastro (normalização, duplicidade, validações); login/logout; cookie `HttpOnly`/`SameSite`; troca do ID de sessão; respostas idênticas para e-mail inexistente; bloqueio após falhas (inclusive com senha correta); CSRF obrigatório; recuperação de senha completa (uso único, só hash armazenado, encerra sessões); troca de senha; hash Argon2id |
| `AuthorizationIntegrationTest` (8) | Permissões de OWNER/MANAGER/BARBER; área `/api/admin` restrita; SUPER_ADMIN sem acesso a dados de barbearia; mudança de perfil vale na hora; barbearia bloqueada ou vínculo desativado encerram a sessão |
| `TenantIsolationIntegrationTest` (9) | **Isolamento entre barbearias**: troca manual de ID resulta em 404; listagens só do próprio tenant; `id`/`tenantId` no payload ou na query são ignorados; filtro do Hibernate funciona **mesmo com o RLS desligado**; inserção com tenant alheio é rejeitada; sem contexto nada é visível; auditoria isolada |
| `RowLevelSecurityIntegrationTest` (7) | **RLS com SQL puro**: sem contexto nada é visível; leitura, UPDATE, DELETE e INSERT restritos ao tenant; contexto não vaza entre transações na mesma conexão; usuário de runtime sem bypass; **toda tabela com `tenant_id` tem RLS** (protege migrations futuras) |
| `ArchitectureTest` (6) | Entidades com tenant ou marcadas `@GlobalEntity`; acesso de sistema só com `@SystemAccess`; sem SQL nativo em repositórios; controllers sem repositórios; `shared` sem dependência de domínio; sem ciclos |
| `PolicyUnitTest` (15) | Política de senha, slug, matriz de permissões, bloqueio de conta |

## Validação ponta a ponta

A cada fase, o fluxo principal também é exercitado contra a stack em containers (`docker compose --profile app up`), passando pelo proxy do Next.js: cadastro, sessão, CSRF, edição, recuperação de senha via Mailpit e logout.
