# Arquitetura

## Visão geral

```
Navegador ──► Next.js (:3000) ──/api/*──► Spring Boot (:8080) ──► PostgreSQL
              páginas + proxy              monólito modular         RLS por tenant
```

O navegador conversa **somente** com o Next.js. O Route Handler `frontend/src/app/api/[...path]/route.ts` repassa `/api/*` ao backend. Com isso, o cookie de sessão é first-party, não existe CORS e o backend pode ficar em rede privada.

## Backend: monólito modular

Pacotes por domínio em `br.com.barberflow`:

| Módulo | Responsabilidade |
|---|---|
| `shared` | Núcleo técnico: tenancy, persistência base, erros, segurança comum, e-mail. **Não depende de módulos de domínio.** |
| `auth` | Login, cadastro, senhas, sessão, configuração de segurança, matriz de permissões |
| `tenant` | Barbearia (tenant) e suas configurações |
| `user` | Usuários e vínculos com barbearias (`tenant_users`) |
| `audit` | Registro de eventos administrativos |

Próximas fases adicionam `barber`, `catalog` (serviços), `customer`, `appointment`, `scheduling`, `notification`, `whatsapp`, `dashboard`, `subscription` e `platformadmin`.

As regras ficam em `ArchitectureTest` (ArchUnit): sem ciclos entre módulos, controllers sem acesso direto a repositórios, `shared` independente do domínio.

## Multi-tenancy (banco e tabelas compartilhados, `tenant_id`)

O isolamento tem três camadas independentes. Cada uma, sozinha, já impede o vazamento.

1. **Hibernate `@TenantId`.** Toda entidade de barbearia estende `TenantScopedEntity`. O Hibernate adiciona `tenant_id = :atual` em todo SELECT/UPDATE/DELETE, inclusive na busca por ID, e preenche o campo no INSERT. Gravar uma linha com tenant diferente do atual gera exceção.
2. **Row Level Security (PostgreSQL).** A aplicação conecta com `barberflow_app`, que **não é dono** das tabelas e não tem `BYPASSRLS`. No início de cada transação, `TenantAwareJpaTransactionManager` executa `set_config('app.tenant_id', …, true)`, e as políticas filtram e validam cada linha. O valor vale só dentro da transação, então não vaza entre requisições que reutilizam a conexão.
3. **Integridade.** Restrições `UNIQUE (tenant_id, id)` preparam FKs compostas entre entidades do tenant, que serão usadas a partir da Fase 2.

### De onde vem o tenant

- **Requisição autenticada:** da **sessão no servidor**, revalidada a cada requisição por `SessionValidationFilter`, que confere usuário ativo, vínculo ativo, barbearia ativa e perfil atual. O tenant nunca vem de parâmetros, headers ou corpo.
- **Sem contexto:** nenhuma linha é visível (falha fechada).
- **Contexto de sistema** (login, cadastro, validação de sessão e, no futuro, rotas públicas, webhooks e workers): só via `TenantTransactions.inSystem(...)`, permitido apenas em classes anotadas com `@SystemAccess("motivo")`. Um teste de arquitetura impõe essa regra.

Um ID de outra barbearia resulta em **404**, sem revelar se o recurso existe.

## Autenticação e sessão

- Sessão no servidor com **Spring Session JDBC**. O cookie `BF_SESSION` é `HttpOnly`, `SameSite=Lax` e `Secure` em produção. Nenhum token fica acessível ao JavaScript nem em `localStorage`.
- **CSRF** por double-submit: cookie `XSRF-TOKEN` (legível) e header `X-XSRF-TOKEN` em requisições que alteram estado.
- O ID da sessão é trocado no login (proteção contra fixação de sessão). Troca e redefinição de senha encerram as outras sessões do usuário.
- Senhas com **Argon2id** (`{argon2}` via `DelegatingPasswordEncoder`, o que permite migrar de algoritmo).
- **RBAC:** perfis `OWNER`, `MANAGER` e `BARBER` por barbearia, mais `SUPER_ADMIN` na plataforma. Permissões em `auth.security.Permission`, aplicadas com `@PreAuthorize`. O perfil é relido do banco a cada requisição, então mudanças valem imediatamente.

### Decisão: perfis em enum, não em tabelas `roles`/`permissions`

Os perfis do MVP são fixos. Manter a matriz no código a deixa versionada, revisável e coberta por teste (`PolicyUnitTest.permissionMatrix`). Tabelas editáveis só fazem sentido quando houver perfis customizáveis por barbearia. A estrutura `tenant_users.role` permite essa evolução sem quebra.

### Decisão: Spring Modulith não foi adotado

Na data da Fase 1, o Initializr oferecia apenas versão milestone compatível com o Boot 4.2. As mesmas garantias estruturais vêm de testes ArchUnit.

## Frontend

- App Router com grupos `(auth)` (login, cadastro, recuperação) e `(app)/app` (painel).
- `src/proxy.ts` faz um redirecionamento *otimista* para o login quando não há cookie. A verificação real é sempre do backend.
- Estado de servidor com TanStack Query. Formulários com React Hook Form e Zod, com regras espelhadas do backend (que sempre valida de novo).
- Identidade visual: neutros com destaque dourado discreto (`--gold`), sidebar escura.
