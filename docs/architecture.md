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
| `media` | Imagens (logo, fotos): validação, redimensionamento e armazenamento |
| `barber` | Barbeiros (podem existir sem acesso ao sistema) |
| `catalog` | Serviços e vínculo barbeiro × serviço |
| `schedule` | Horário de funcionamento, jornada, intervalos e folgas |
| `team` | Equipe com acesso ao sistema e convites |
| `customer` | Clientes da barbearia e consentimento de WhatsApp |
| `appointment` | Agendamentos, disponibilidade, status e histórico |
| `booking` | Página pública de agendamento (sem login) |
| `whatsapp` | Integração com a Cloud API da Meta (WhatsAppIntegration): cliente HTTP, credenciais, modelos, envio, webhooks, registro de mensagens |
| `notification` | Preferências, outbox, lembretes e envio dos e-mails aos clientes em segundo plano |
| `dashboard` | Indicadores do período e relatórios CSV |
| `subscription` | Planos, assinatura de cada barbearia e verificação de limites |
| `platform` | Painel SUPER_ADMIN: visão geral, barbearias, planos e bootstrap do primeiro administrador |

Dependências permitidas (sem ciclos): `auth` → `team`, `user`, `tenant`; `team` → `barber`, `tenant`, `user`; `barber` → `user`, `media`; `catalog` → `barber`; `schedule` → `barber`, `tenant`; `tenant` → `media`; `customer` → (só `audit`); `appointment` → `customer`, `barber`, `catalog`, `schedule`, `tenant`, `media`; `booking` → `appointment`, `customer`, `catalog`, `barber`, `schedule`, `tenant`, `media`. `whatsapp` → `tenant`; `notification` → `appointment`, `customer`, `tenant`, `whatsapp`; `dashboard` → `appointment`, `barber`, `customer`, `tenant`; `subscription` → `tenant`; `barber`, `team`, `notification` e `auth` → `subscription`; `platform` → `auth`, `subscription`, `tenant`, `user`, `barber`, `team`, `appointment`, `whatsapp`. `privacy` → `customer`, `appointment`, `whatsapp`, `notification`, `auth`, `team`, `tenant`. Todos podem usar `audit` e `shared`. Quando um módulo precisa reagir a outro sem depender dele, usa evento do Spring (ex.: `BarberCreatedEvent` faz o `schedule` copiar o horário de funcionamento para a jornada do novo barbeiro).

### Administração da plataforma

O SUPER_ADMIN não pertence a nenhuma barbearia. As consultas entre barbearias ficam em classes `@SystemAccess` (`TenantAdministration`, `PlanCatalog`, `PlatformMetrics`), que usam `inSystem` e agregam por `tenant_id` em JPQL. Dados de uma barbearia específica (proprietários, uso do plano) são lidos com `inTenant`, sob o RLS normal. Toda ação administrativa é auditada na barbearia afetada.

**Decisões:**
- O acesso é controlado pela situação da barbearia (ativa/bloqueada). A situação da assinatura só informa; trocar para "em atraso" não bloqueia nada sozinho.
- Limites barram só o que é novo; não desativam o que já existe ao rebaixar o plano.
- Ninguém define senha de outra pessoa: barbearia criada pela plataforma recebe link de boas-vindas.
- O primeiro SUPER_ADMIN vem de `APP_BOOTSTRAP_ADMIN_EMAIL` (só cria conta nova, nunca promove uma existente). Outros administradores continuam manuais.

### Indicadores (dashboard)

O `AppointmentService.factsBetween` devolve uma projeção JPQL enxuta dos agendamentos do período. A consulta é filtrada pelo tenant e pelo RLS. O `DashboardService` agrega em memória, convertendo cada início para o fuso da barbearia. Isso resolve a divisão por dia sem SQL nativo, que é proibido. O período máximo de 366 dias limita o volume. Se uma barbearia crescer a ponto de pesar, o passo seguinte é uma tabela de resumo diário, sem mudar a API.

As regras ficam em `ArchitectureTest` (ArchUnit): sem ciclos entre módulos, controllers sem acesso direto a repositórios, `shared` independente do domínio.

## Multi-tenancy (banco e tabelas compartilhados, `tenant_id`)

O isolamento tem três camadas independentes. Cada uma, sozinha, já impede o vazamento.

1. **Hibernate `@TenantId`.** Toda entidade de barbearia estende `TenantScopedEntity`. O Hibernate adiciona `tenant_id = :atual` em todo SELECT/UPDATE/DELETE, inclusive na busca por ID, e preenche o campo no INSERT. Gravar uma linha com tenant diferente do atual gera exceção.
2. **Row Level Security (PostgreSQL).** A aplicação conecta com `barberflow_app`, que **não é dono** das tabelas e não tem `BYPASSRLS`. No início de cada transação, `TenantAwareJpaTransactionManager` executa `set_config('app.tenant_id', …, true)`, e as políticas filtram e validam cada linha. O valor vale só dentro da transação, então não vaza entre requisições que reutilizam a conexão.
3. **Integridade.** Restrições `UNIQUE (tenant_id, id)` e FKs compostas `(tenant_id, x_id)` entre entidades do tenant: o banco recusa, por exemplo, vincular um serviço de uma barbearia a um barbeiro de outra.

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

### Decisão: equipe entra por convite

O proprietário não define a senha de outra pessoa. Ele envia um convite por e-mail (token de 256 bits, uso único, válido por 7 dias, só o hash é guardado) e o convidado cria a própria senha e aceita os termos. Um e-mail que já tem conta no BarberFlow não pode ser convidado enquanto não existir troca de barbearia ativa na interface (o modelo de dados já permite várias barbearias por usuário).

### Decisão: permissões configuráveis

`SCHEDULE_MANAGE` foi removida: a jornada é parte do cadastro do barbeiro (`BARBERS_MANAGE`) e o horário de funcionamento é configuração da barbearia (`TENANT_SETTINGS_MANAGE`). O gerente perde `BARBERS_MANAGE` quando a barbearia desliga essa opção nas configurações (`Permission.resolve`). A mudança vale na próxima requisição.

### Decisão: desativar em vez de excluir

Barbeiros e serviços só são desativados. Assim, agendamentos e histórico (Fase 3) continuam íntegros.

### Decisão: imagens no banco

Logos e fotos ficam em `media_files` (bytea, no máximo 512 px e algumas dezenas de KB), sob RLS como o resto. Evita um serviço de armazenamento externo no MVP. A migração para armazenamento de objetos fica isolada no módulo `media`.

### Decisão: Spring Modulith não foi adotado

Na data da Fase 1, o Initializr oferecia apenas versão milestone compatível com o Boot 4.2. As mesmas garantias estruturais vêm de testes ArchUnit.

### Agendamentos: disponibilidade e concorrência

- **Disponibilidade** = funcionamento ∩ jornada − intervalos − folgas − agendamentos que ocupam horário. Os horários oferecidos seguem uma grade a partir da meia-noite com o intervalo configurado. A equipe pode marcar em qualquer múltiplo de 5 min e sem antecedência mínima; o cliente, só na grade e respeitando antecedência e limite de dias.
- **Corrida entre duas reservas:** a transação trava as linhas dos barbeiros envolvidos (`SELECT … FOR UPDATE`, sempre em ordem de ID para não gerar deadlock) antes de verificar e gravar. A *exclusion constraint* no banco é a última garantia: se algo escapar, vira 409 `SLOT_UNAVAILABLE`. Testado com 8 requisições simultâneas para o mesmo horário: exatamente uma é aceita.
- **Repetição de envio:** `idempotencyKey` única por barbearia devolve o mesmo agendamento em vez de duplicar.
- O agendamento guarda cópia de nome, preço e duração do serviço: alterar o catálogo depois não muda o histórico.

### Agendamento público

`/b/{slug}` não tem sessão. `PublicTenantDirectory` (`@SystemAccess`) converte o slug em ID de barbearia ativa e todo o resto roda em `TenantTransactions.inTenant`, com as mesmas três camadas de isolamento. Para consultar ou cancelar, o cliente recebe um link `/agendamento#token`: o token fica no fragmento da URL (não vai para logs de servidor nem para o header `Referer`) e é enviado no corpo de um POST. `ManageTokenDirectory` encontra o agendamento pelo hash.

### Notificações por e-mail (outbox)

Confirmação, remarcação, cancelamento e lembretes vão ao cliente **por e-mail** (SMTP). Até dezembro de 2026 saíam pelo WhatsApp; a integração com a Meta continua no código (conexão, modelos, webhooks), mas a fila não envia mais por ela.

```
Agendamento (transação) ──AppointmentEvent──► NotificationPlanner ──► notification_outbox
                                                                         │ (mesma transação)
NotificationJobs (a cada 5 s) ──► NotificationDispatcher ──reserva (SKIP LOCKED)──┘
        │                               │ confere validade e monta o e-mail (tenant)
        │                               ▼
        │                         EmailSender.deliver ──SMTP, fora de transação──► provedor de e-mail
        └─ a cada 1 min (barbearias ativas): lembretes vencidos ──► notification_outbox
```

- **Para onde vai:** o e-mail informado na página pública fica no agendamento (`appointments.contact_email`) e tem prioridade; agendamentos da equipe usam o e-mail do cadastro do cliente. Um cliente já cadastrado não tem o e-mail trocado por quem agenda com o telefone dele: isso desviaria os avisos dos outros agendamentos. Sem e-mail, nada entra na fila.
- **Nada se perde:**
  - a notificação é gravada na transação do agendamento;
  - se o processo cair durante o envio, a reserva (`lease_until`) expira e outra rodada retoma.
- **Nada se duplica:**
  - `dedup_key` única por barbearia (evento de histórico, ou lembrete + horário);
  - `FOR UPDATE SKIP LOCKED` deixa várias instâncias dividirem a fila.
  - O único caso possível de e-mail duplicado é o processo cair entre o aceite do SMTP e a gravação.
- **Nada fica velho:**
  - no envio, confere status e horário atuais, e-mail do cliente e mensagem ativa;
  - remarcado ou cancelado descarta a notificação antiga (`SKIPPED`).
- **Nada repete para sempre:**
  - até 5 tentativas, com espera crescente, para falhas temporárias (servidor fora do ar, tempo esgotado, autenticação);
  - endereço malformado ou recusado pelo servidor é falha definitiva (`FAILED`, sem nova tentativa);
  - o que não sair até o horário do agendamento expira.
- **Lembretes** não são agendados na marcação. O processo periódico cria o lembrete quando chega a hora, com o horário atual. A chave inclui esse horário, então remarcar gera um lembrete novo e nunca envia o antigo.
- **Multiempresa:** a fila é única (`@SystemAccess`), mas cada envio roda no contexto RLS da própria barbearia.
- **Permissão:** `NOTIFICATIONS_MANAGE` (somente o proprietário) para preferências e histórico.

### Decisão: credenciais da Meta por barbearia, criptografadas na aplicação

Cada barbearia tem o próprio número e token. O token é cifrado com AES-256-GCM. A chave fica fora do banco, em `APP_CREDENTIALS_KEY`. O ID da barbearia entra como dado autenticado, o que impede reutilizar o valor cifrado em outra linha. A configuração é assistida pelo SUPER_ADMIN; o `WhatsAppConnector` (`configure` → `validate`) foi desenhado para servir também ao Embedded Signup.

### Privacidade (LGPD)

O módulo `privacy` reúne os direitos do titular e a retenção:

- **Pedido de exclusão:** o cliente pede pelo link de gestão do agendamento (o token identifica barbearia e cliente, sem login). O proprietário atende ou recusa com motivo.
- **Anonimização em vez de apagar a linha:** o cliente vira "Cliente removido" e perde todos os dados pessoais. Os agendamentos ficam, sem observações nem motivos escritos pelo cliente, para que agenda e indicadores continuem corretos. A conversa do WhatsApp com aquele telefone é apagada. A auditoria registra só o ID do pedido, nunca o dado removido.
- **Descadastro pelo WhatsApp:** o webhook publica `WhatsAppOptOutReceived` ao receber "SAIR" e equivalentes; o `customer` retira a autorização (tentando também a variação com e sem o 9º dígito) e o `privacy` audita. O `whatsapp` não depende de `customer`.
- **Retenção:** `RetentionJob` (`@SystemAccess`) roda todo dia às 03:30 (horário de Brasília) e apaga o que passou do prazo, por meio de serviços de cada módulo. Prazos em `app.privacy` e em [security.md](security.md).

### Decisão: CSP estática

O Next.js com `cacheComponents` (pré-renderização parcial) gera HTML estático que não recebe um *nonce* por requisição. Por isso a Content-Security-Policy é estática (`next.config.ts`): `script-src self unsafe-inline`, sem `unsafe-eval` em produção, `connect-src self` (o navegador só fala com o próprio domínio; a API passa pelo proxy), `object-src none`, `frame-ancestors none`. A proteção contra XSS continua vindo principalmente do React, que escapa a saída.

## Frontend

- App Router com grupos `(auth)` (login, cadastro, recuperação, aceite de convite) e `(app)/app` (painel: barbearia, barbeiros, serviços, equipe, configurações).
- Com `cacheComponents`, `params` de rotas dinâmicas e `usePathname` no layout precisam ficar dentro de `<Suspense>`.
- `src/proxy.ts` faz um redirecionamento *otimista* para o login quando não há cookie. A verificação real é sempre do backend.
- Estado de servidor com TanStack Query. Formulários com React Hook Form e Zod, com regras espelhadas do backend (que sempre valida de novo).
- Identidade visual: neutros com destaque dourado discreto (`--gold`), sidebar escura.
