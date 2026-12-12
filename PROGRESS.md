# Progresso do projeto BarberFlow

| Fase | Status | Data |
|---|---|---|
| 0. Ambiente | ✅ Concluída | 2026-12-12 |
| 1. Fundação | ✅ Concluída | 2026-12-12 |
| 2. Gestão da barbearia | ✅ Concluída | 2026-12-12 |
| 3. Agendamentos | ✅ Concluída | 2026-12-12 |
| 4. WhatsApp | ⏳ Aguardando autorização | |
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

## Fase 2 — Gestão da barbearia (2026-12-12)

**Entregue**
- Flyway V2: `media_files`, `barbers`, `services`, `barber_services`, `business_hours`, `barber_working_hours`, `barber_breaks`, `barber_time_off`, `team_invitations`; logo da barbearia como imagem própria. Todas com RLS e FKs compostas.
- Novos módulos no backend: `media`, `barber`, `catalog`, `schedule`, `team`.
- Barbearia: logo, fuso horário, intervalo dos horários, regras de agendamento, horário de funcionamento, permissão configurável do gerente sobre barbeiros.
- Barbeiros: cadastro, foto, telefone normalizado, ativação/desativação, jornada semanal com intervalos (inicia igual ao funcionamento), folgas e bloqueios, serviços realizados, vínculo opcional com um acesso.
- Serviços: nome, descrição, preço, duração, barbeiros que realizam, ativação/desativação.
- Equipe: convite por e-mail com aceite em `/convite`, reenvio, cancelamento, troca de perfil, desativação de acesso.
- Frontend: telas Barbeiros (lista e detalhe com abas), Serviços, Equipe, Configurações, logo em Barbearia; início do painel com os passos de configuração.

**Testes:** 122 testes no backend (61 novos), todos passando. Frontend: typecheck, lint e build sem erros. Ponta a ponta contra a stack em containers: 51 verificações, todas OK (inclui upload multipart pelo proxy, e-mail de convite no Mailpit e isolamento entre duas barbearias).

**Problemas encontrados e resolvidos**
- Next.js 16 com `cacheComponents`: `params` da rota dinâmica e `usePathname` no layout precisam de `<Suspense>` (o build falhava).
- Upload acima do limite: o Tomcat descarta corpos muito grandes antes da resposta; o limite (5 MB) gera 413 `FILE_TOO_LARGE` com mensagem própria.
- Script de validação no Git Bash corrompia acentos ao passar JSON como argumento; o corpo passou a ir por stdin (problema do script, não da aplicação).

**Pendências**
- As mesmas da Fase 1 (X-Forwarded-For no deploy, rate limit distribuído, textos jurídicos, SMTP de produção, SUPER_ADMIN manual).
- Usuário em várias barbearias: o banco permite, mas falta a troca de barbearia na interface; por isso um e-mail com conta existente não pode ser convidado.
- Verificação visual manual das telas no navegador (as validações automáticas cobrem API, build e carregamento das páginas).

## Fase 3 — Agendamentos (2026-12-12)

**Entregue**
- Flyway V3: `customers`, `appointments` (com *exclusion constraint* `btree_gist` contra conflito de horário), `appointment_status_history`. Todas com RLS e FKs compostas.
- Novos módulos no backend: `customer`, `appointment`, `booking`.
- Clientes: busca por nome ou telefone, cadastro, edição, consentimento de WhatsApp, ficha com histórico.
- Agenda administrativa: dia em grade por barbeiro (desktop) e lista (celular), clique para marcar, remarcação, confirmação, conclusão, falta, cancelamento com motivo, histórico de cada agendamento.
- Disponibilidade: funcionamento ∩ jornada − intervalos − folgas − agendamentos, opção "qualquer profissional".
- Página pública `/b/{slug}` (mobile first): serviço → profissional → dia → horário → dados, sem criar conta; aprovação automática ou manual conforme a configuração.
- `/agendamento#token`: o cliente consulta e cancela pelo link recebido.
- Início do painel com os atendimentos de hoje e o link da página pública.

**Testes:** 149 testes no backend (27 novos), todos passando. Frontend: typecheck, lint e build sem erros. Ponta a ponta contra a stack em containers: todas as verificações OK. Uma checagem do script de reservas simultâneas falhou por erro do próprio script (os códigos HTTP eram concatenados sem quebra de linha). Os códigos reais foram 1×201 e 5×409, e o banco tinha exatamente um agendamento no horário. O script foi corrigido.

**Problemas encontrados e resolvidos**
- Jackson 3 rejeita campo primitivo ausente no JSON (400); campos opcionais passaram a `Boolean`.
- Regra de pureza do lint do React proíbe `Date.now()` na renderização → hook `useNow`.
- `AttemptLimiter` movido para `shared.ratelimit` para ser usado pelo agendamento público sem dependência de `auth`.

**Pendências**
- As das fases anteriores (X-Forwarded-For no deploy, rate limit distribuído, textos jurídicos, SMTP de produção, SUPER_ADMIN manual).
- O link de gestão só é mostrado na confirmação da reserva. Para enviá-lo por WhatsApp, a Fase 4 deve decidir entre gerar um novo token no envio ou guardá-lo criptografado.
- Remarcação online pelo próprio cliente não foi implementada (ele cancela e agenda de novo).
- Verificação visual manual das telas no navegador.

## Decisões registradas
- Perfis/permissões em enum + matriz em código, em vez de tabelas `roles`/`permissions` (ver `docs/architecture.md`).
- Sessão server-side em vez de JWT (revogação imediata, nada no `localStorage`).
- Outbox de notificações no PostgreSQL, sem Redis no MVP (Fase 4).
- Equipe entra por convite; ninguém define a senha de outra pessoa.
- `SCHEDULE_MANAGE` removida: jornada é parte de `BARBERS_MANAGE`; funcionamento é `TENANT_SETTINGS_MANAGE`.
- Barbeiros e serviços são desativados, nunca excluídos (preserva o histórico da Fase 3).
- Imagens processadas e guardadas no PostgreSQL (`media_files`) no MVP.
- Consentimento de WhatsApp: caixa opcional e desmarcada; nunca revogado por omissão em uma nova reserva.
- Cliente cancela pelo link; remarca pela equipe.
- A equipe pode marcar em qualquer múltiplo de 5 min, sem antecedência mínima; o cliente segue a grade e as regras.
- Concluído continua ocupando o horário; cancelado e falta liberam.
- Agendamento guarda cópia de nome, preço e duração do serviço.
- Limites das rotas públicas são por instância (mesma pendência do Bucket4j distribuído).
