# Progresso do projeto BarblyDigital

| Fase | Status | Data |
|---|---|---|
| 0. Ambiente | ✅ Concluída | 2026-12-12 |
| 1. Fundação | ✅ Concluída | 2026-12-12 |
| 2. Gestão da barbearia | ✅ Concluída | 2026-12-12 |
| 3. Agendamentos | ✅ Concluída | 2026-12-12 |
| 4. WhatsApp | ✅ Concluída | 2026-12-12 |
| 5. Dashboard | ✅ Concluída | 2026-12-12 |
| 6. Administração SaaS | ✅ Concluída | 2026-12-12 |
| 7. Qualidade e lançamento | ✅ Concluída | 2026-12-12 |
| Ambiente de testes gratuito (Netlify + Render + Supabase) | 🟡 Código pronto; falta criar as contas e publicar | 2026-12-13 |
| Notificações por e-mail (no lugar do WhatsApp) | ✅ Concluída | 2026-12-14 |
| Remoção do WhatsApp (telefone só para contato) | ✅ Concluída | 2026-12-14 |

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
- Cadastro de SUPER_ADMIN é manual (SQL) até a Fase 6 (resolvido na Fase 6 com o bootstrap por e-mail).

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

## Fase 4 — WhatsApp (2026-12-12)

**Entregue**
- Flyway V4: `whatsapp_integrations`, `whatsapp_templates`, `whatsapp_messages`, `whatsapp_conversations`, `notification_preferences`, `notification_outbox`, e `appointments.schedule_changed_at`. Todas com RLS.
- Módulos `whatsapp` (WhatsAppIntegration) e `notification`.
- Cloud API oficial:
  - cliente HTTP (token só no header);
  - validação do número, da conta (WABA) e dos modelos;
  - token criptografado (AES-256-GCM).
- Configuração assistida pelo SUPER_ADMIN, pronta para receber o Embedded Signup no futuro.
- Mensagens: confirmação, remarcação, cancelamento e dois lembretes configuráveis (padrão 24 h e 2 h), cada uma ativável. Regras de envio:
  - só modelos aprovados;
  - só para clientes com consentimento;
  - validade conferida no envio.
- Fila (outbox):
  - gravada na transação do agendamento e enviada em segundo plano;
  - `SKIP LOCKED` e chave de deduplicação;
  - até 5 tentativas com espera crescente;
  - pausa quando o token é recusado;
  - expira no horário do agendamento.
- Webhooks: verificação da URL, assinatura HMAC, status de entrega idempotente e janela de atendimento, sem guardar conteúdo.
- Frontend:
  - **WhatsApp** (proprietário): conexão, mensagens automáticas, modelos com status na Meta, histórico de envios;
  - **WhatsApp (plataforma)** (SUPER_ADMIN): lista com falhas dos últimos 7 dias, credenciais, validação e desconexão.
- Guia [docs/whatsapp.md](docs/whatsapp.md).

**Testes:** 174 testes no backend (25 novos), todos passando, com a Graph API simulada (`MetaStub`). Frontend: typecheck, lint e build sem erros.

Ponta a ponta contra a stack em containers: 52 verificações, todas OK. O backend apontou para um simulador local apenas durante o teste. Entre as verificações:
- confirmação enviada pelo processo agendado em ~5 s;
- cancelamento enviado na 2ª tentativa depois de falha simulada;
- lembrete criado pelo processo periódico;
- webhooks assinados passando pelo proxy do Next.js;
- token ausente das respostas e dos logs.

**Problemas encontrados e resolvidos**
- O PostgreSQL limita repetições em expressões regulares a 255 (`{1,512}` era inválido); o CHECK do nome do modelo passou a `+` com o tamanho limitado pela coluna.
- O registro da mensagem era inserido antes de receber o nome do modelo (flush automático); o construtor passou a recebê-lo.
- Testes antigos inserem agendamentos direto no banco: `schedule_changed_at` ganhou `DEFAULT now()`.
- Duas checagens do script ponta a ponta falharam por erro do próprio script: uma contava a tentativa proposital com token errado, a outra fazia a reserva pública sem o cookie CSRF. O script foi corrigido e rodado de novo: 52/52.

**Pendências / configuração necessária (não inventada)**
- **Credenciais reais da Meta:** app Business com WhatsApp, `META_APP_SECRET`, `META_WEBHOOK_VERIFY_TOKEN`, URL pública HTTPS para o webhook, e, para cada barbearia, Phone Number ID, WABA ID e token de usuário do sistema. Passo a passo em `docs/whatsapp.md`.
- **Modelos:** os quatro modelos precisam ser criados e aprovados na Meta com as 6 variáveis documentadas.
- **`APP_CREDENTIALS_KEY`:** em produção, gerar e guardar em cofre. Localmente foi gerada no `.env` (fora do Git).
- **Nunca testado contra a Meta real** (não há credenciais). Só o formato documentado foi exercitado, via simulador.
- **Link de gestão:** não vai nas mensagens. O token só existe em hash; incluí-lo exigiria modelo com botão de URL dinâmica e guardar o token cifrado.
- Opt-out por resposta do cliente ("SAIR"), retenção do histórico e rotação da chave: Fase 7.
- Duplicata possível só se o processo cair entre a resposta da Meta e a gravação do resultado: a Cloud API não tem chave de idempotência.
- Verificação visual manual das telas.

## Fase 5 — Dashboard (2026-12-12)

**Entregue**
- Módulo `dashboard`:
  - `GET /api/dashboard`: situação atual (hoje, semana, futuros) e indicadores do período;
  - `GET /api/dashboard/report`: CSV de agendamentos, barbeiros ou serviços.
- Indicadores pedidos:
  - agendamentos do dia, da semana e futuros;
  - cancelamentos (pelo cliente ou pela barbearia);
  - atendimentos concluídos e não comparecimentos;
  - faturamento estimado e ticket médio;
  - serviços mais agendados;
  - desempenho dos barbeiros;
  - filtro por período (até 366 dias).
- O faturamento estimado considera só os concluídos, pelo preço registrado no agendamento. A tela deixa claro que não é fluxo de caixa nem lucro.
- Permissão `REVENUE_VIEW`: o gerente vê as quantidades, e os valores só se o proprietário liberar em Configurações (Flyway V5).
- Frontend:
  - página **Indicadores**: períodos prontos ou personalizado; cartões; gráfico por dia, semana ou mês com detalhes ao passar o mouse e tabela equivalente; serviços; barbeiros; menu de relatórios;
  - resumo no início do painel;
  - opção nova em Configurações.
- Correção que já existia antes desta fase: parâmetro obrigatório ausente respondia 500; agora responde 400.

**Testes:** 184 testes no backend (10 novos), todos passando. Frontend: typecheck, lint e build sem erros.

Ponta a ponta contra a stack em containers: 50 verificações, todas OK. Os dados foram criados pela API, com agendamentos movidos para o passado no banco e concluídos pela API. Foram conferidos:
- números e reajuste de preço;
- CSV pelo proxy, com BOM e acentos;
- auditoria e permissões;
- isolamento e páginas.

**Problemas encontrados e resolvidos**
- `MissingServletRequestParameterException` caía no tratamento genérico (500): agora 400 `MALFORMED_REQUEST`.
- Na primeira execução do teste ponta a ponta, o próprio script falhou de duas formas:
  - marcou o mesmo cliente em dois barbeiros no mesmo horário, e a aplicação recusou corretamente com `CUSTOMER_OVERLAP`;
  - três números esperados estavam errados.
- Depois de corrigido, o script deu 50/50.

**Pendências**
- Verificação visual manual das telas (o gráfico e o menu de relatórios não foram vistos em navegador).
- Indicadores somam em memória (até 366 dias). Se o volume crescer muito, criar resumo diário.
- Indicadores gerais da plataforma (SUPER_ADMIN): resolvido na Fase 6.

## Fase 6 — Administração SaaS (2026-12-12)

**Entregue**
- Flyway V6: motivo e data do bloqueio em `tenants`; `subscription_plans` (plano "Padrão" sem limites); `tenant_subscriptions` com RLS.
- Módulos `subscription` (planos, assinatura, limites) e `platform` (painel SUPER_ADMIN).
- Painel exclusivo do SUPER_ADMIN:
  - **Plataforma**: barbearias por situação, novas em 30 dias, assinaturas por situação e por plano, usuários e barbeiros ativos, agendamentos em 30 dias, WhatsApp por situação e falhas em 7 dias, últimas barbearias;
  - **Barbearias**: busca, filtro, paginação e criação (proprietário recebe link de boas-vindas para definir a senha);
  - detalhe da barbearia: bloqueio com motivo e reativação, uso × limites, WhatsApp, assinatura (plano, situação, datas, observações internas), acessos com reenvio de link e edição de dados;
  - **Planos**: cadastro, edição, ativação e plano padrão.
- Limites básicos por plano: barbeiros ativos, acessos da equipe e WhatsApp. Valem para o que é novo.
- Assinatura com controle manual (sem gateway, sem cobrança automática). Autocadastro entra em teste no plano padrão.
- Proprietário vê o plano, a situação e o uso na página **Barbearia** (`GET /api/plan`).
- Bootstrap opcional do primeiro SUPER_ADMIN por `APP_BOOTSTRAP_ADMIN_EMAIL`, sem senha no ambiente.
- Todas as ações administrativas auditadas.

**Testes:** 192 testes no backend (8 novos), todos passando. Frontend: typecheck, lint e build sem erros.

Ponta a ponta contra a stack em containers: 70 verificações, todas OK (painel restrito, planos, criação com link lido no Mailpit, limites, assinatura, edição, bloqueio e reativação, auditoria, páginas, token ausente dos logs).

**Problemas encontrados e resolvidos**
- Falha anterior a esta fase: com a barbearia bloqueada, o link de gestão do agendamento (cliente) ainda funcionava. Agora responde 404, como a página pública.
- O cartão do plano usava um formatador de data inexistente; criado `formatDate` para datas de calendário, sem conversão de fuso.
- No ponta a ponta, três expectativas do próprio script estavam erradas (busca só com curinga devolve tudo, data de teste no passado é permitida, WhatsApp sem integração vem `null`). A aplicação estava correta.

**Pendências**
- Verificação visual manual das telas novas em navegador.
- Outros SUPER_ADMIN além do primeiro continuam manuais (SQL).
- Cobrança automática e gateway ficam fora do MVP, como pedido.

## Fase 7 — Qualidade e lançamento (2026-12-12)

**Entregue**
- **LGPD:**
  - pedido de exclusão pelo link do agendamento, com atendimento ou recusa fundamentada pelo proprietário (cartão em Clientes) e exclusão direta pela ficha do cliente;
  - anonimização preserva agendamentos sem dados pessoais;
  - descadastro respondendo "SAIR" no WhatsApp;
  - limpeza diária por prazo de retenção;
  - páginas `/privacidade` e `/termos` (modelos) com links no cadastro, convite, agendamento e rodapé;
  - Flyway V7.
- **Segurança:**
  - limite geral de 600 requisições/min por usuário (429);
  - rotação da chave de credenciais sem reconfigurar integrações;
  - Content-Security-Policy;
  - cookie XSRF `Secure`;
  - verificação de prontidão no perfil `prod`;
  - desligamento gracioso.
- **Revisão multi-tenant:** inventário automático das 99 rotas. Cada rota precisa estar classificada, e toda rota de dados de barbearia aponta para o teste cross-tenant que a cobre. Também verifica 401 sem sessão e 403 da plataforma para o proprietário.
- **Produção:**
  - compose com Caddy (HTTPS automático, HSTS, IP real, actuator bloqueado);
  - scripts de backup e restauração;
  - healthcheck do frontend;
  - `.env.production.example`.
- **Documentação:**
  - guia de publicação completo;
  - prazos de retenção e direitos do titular em `security.md`;
  - API, banco, arquitetura, testes e variáveis atualizados.

**Testes:** 206 testes no backend (14 novos), todos passando. Frontend: typecheck, lint e build sem erros. `npm audit`: 0 vulnerabilidades.

**Ponta a ponta:**
- Fase 7: 49 verificações OK.
- Roteiros das Fases 2 a 6 repetidos: 272 verificações OK.
- Navegador Edge headless: 14 páginas no desktop e no celular, sem erros de console ou CSP e sem rolagem horizontal; fluxo de exclusão do link até o proprietário.
- Backup e restauração na base local: dados revertidos, RLS e privilégios intactos.

**Problemas encontrados e resolvidos**
- Os roteiros antigos de ponta a ponta tinham defeitos (campo novo da Fase 5 ausente, telefone fixo entre execuções, consultas sem filtro de barbearia, contador do simulador da Meta reiniciado). A aplicação estava correta.
- O primeiro teste do limite geral não chegou ao 429 porque disparava as requisições devagar e o token bucket recarregava no meio. O filtro estava correto. Criado teste de integração na cadeia real e rajada concorrente no ponta a ponta.
- O padrão `.env.*` do `.gitignore` escondia o `.env.production.example`. Adicionada a exceção.

**Pendências (configuração externa)**
- Credenciais reais da Meta (WABA, número, modelos aprovados) e webhook no domínio final.
- SMTP transacional com SPF/DKIM.
- Domínio, DNS e servidor.
- Revisão jurídica e preenchimento dos textos de privacidade e termos.
- Antes de escalar o backend para mais de uma instância: Bucket4j distribuído.

## Ambiente de testes gratuito — Netlify + Render + Supabase (2026-12-13)

**Entregue**
- `netlify.toml` (frontend), `render.yaml` (backend no plano Free, Dockerfile existente), `infrastructure/supabase/setup.sql` e `verify.sql`, guia em `docs/deployment-free.md`.
- `TrustedProxyFilter`: com `APP_PROXY_SECRET`, o backend só atende o proxy do Next.js (404 para as demais chamadas, exceto `/actuator/health`) e recebe o IP real do cliente em `X-BF-Client-IP`. O proxy preenche esse header com `x-nf-client-connection-ip` do Netlify e descarta os mesmos headers vindos do navegador. Sem o segredo, nada muda.
- Flyway V8: em Postgres gerenciado, remove o acesso de `anon`/`authenticated` (Data API do Supabase) a todas as tabelas, agora e no futuro. No Postgres próprio, não faz nada.
- Porta por `PORT` e tamanho do pool por `DB_POOL_SIZE`.

**Testes:** 212 testes no backend, todos passando (6 novos do filtro). Frontend: typecheck, lint e build sem erros. Validado localmente:
- migrations V1 a V8 num Postgres 17 que simula o Supabase (papéis `anon`/`authenticated` com os privilégios padrão de lá): de 210 privilégios para 0; RLS valendo para `barberflow_app`;
- proxy com segredo: chamada direta 404, pelo Next.js 200; 31 logins errados do IP A dão 429 e o IP B segue livre; headers forjados pelo navegador são descartados;
- imagem Docker com 512 MB, perfil `prod`, porta 10000 e as opções de JVM do `render.yaml`: inicia em cerca de 8 s, health UP, 394 MB depois de 200 requisições, desligamento gracioso.

**Problemas encontrados e resolvidos**
- O health check incluía o SMTP: falha no e-mail derrubaria o backend no Render → `MANAGEMENT_HEALTH_MAIL_ENABLED=false` no `render.yaml`.
- No Supabase, o login pelo pooler é `barberflow_app.<ref>`, mas o papel é `barberflow_app`: os `GRANT` das migrations quebravam (V1 revertida pelo Flyway) → placeholder `app_role` vem de `DB_APP_ROLE`.
- `ALTER ROLE ... NOSUPERUSER` exige superusuário no Postgres 16+ (o `postgres` do Supabase não é): para trocar a senha, altere só a senha.
- Netlify e Render não compartilham rede interna: sem o filtro, os limites por IP valeriam para todos os usuários juntos (ex.: 10 agendamentos online por hora no total).

**Supabase configurado (2026-12-13):** projeto em us-west-2 com Postgres 17.12; `barberflow_app` criado; migrations V1 a V8 aplicadas; `verify.sql` com todas as verificações OK; login do runtime pelo Session Pooler conferido, com RLS ativo.

**Troca do projeto do Supabase (2026-12-14):** novo projeto em us-east-1 (Session Pooler `aws-2-us-east-1.pooler.supabase.com:5432`). `.env.supabase` e `.env.render` (locais, fora do Git) apontam para ele; a senha do `postgres` foi apagada dos arquivos e precisa ser preenchida. Render passa para a região `virginia`, a mesma do banco. No projeto novo: `barberflow_app` com senha própria (diferente da do `postgres`), migrations V1 a V9 aplicadas pela imagem do backend, `verify.sql` (agora até a V9) com todas as verificações OK e login do runtime conferido com RLS ativo (0 clientes visíveis sem barbearia na sessão). Falta desligar a Data API no painel do projeto novo.

**Pendências**
- Publicar o backend no Render e o frontend no Netlify seguindo `docs/deployment-free.md`; validar ponta a ponta na internet.
- Não verificado na prática: adaptador do Netlify com Next.js 16.5 e `cacheComponents`; presença de `x-nf-client-connection-ip` nas funções do Netlify; bloqueio SMTP do Render (porta 2587 do Resend).

## Notificações por e-mail, no lugar do WhatsApp (2026-12-14)

Pedido do proprietário do produto: o cliente passa a receber a confirmação do agendamento por e-mail. Decidido junto: **todas** as mensagens automáticas (confirmação, remarcação, cancelamento e lembretes) vão por e-mail, e o e-mail é **obrigatório** no agendamento online.

**Entregue**
- Flyway V9: `appointments.contact_email`, o e-mail informado na página pública, para onde vão os avisos daquele agendamento.
- Backend:
  - a fila (outbox) continua igual: mesma transação, `SKIP LOCKED`, deduplicação, 5 tentativas, expiração no horário;
  - o envio passa a ser por SMTP (`EmailSender.deliver`), com o texto montado em `NotificationMailer`;
  - falha temporária volta para a fila; endereço malformado ou recusado é falha definitiva;
  - não depende mais de WhatsApp conectado, do consentimento de WhatsApp nem do plano: depende de o cliente ter e-mail (novo motivo de descarte `NO_EMAIL`);
  - lembretes rodam para todas as barbearias ativas;
  - nova permissão `NOTIFICATIONS_MANAGE` (só o proprietário) para `/api/notifications`.
- Reserva online: e-mail obrigatório e validado. Cliente novo recebe o e-mail no cadastro. Cliente existente só ganha o e-mail se não tinha um; o cadastro nunca é sobrescrito, para que quem sabe apenas o telefone não desvie os avisos de outra pessoa. A caixa de consentimento de WhatsApp saiu da página pública.
- LGPD: a anonimização apaga também o `contact_email`; política de privacidade, termos e página inicial atualizados.
- Frontend:
  - nova página **Notificações** (preferências e histórico), saindo da página do WhatsApp;
  - a página **WhatsApp** mostra só a conexão e os modelos, com aviso de que os avisos vão por e-mail;
  - campo de e-mail na reserva pública e dica no cadastro do cliente.
- O módulo `whatsapp` (conexão, modelos, webhooks, "SAIR") foi mantido, mas não envia mais nada; o `WhatsAppSender` está marcado como fora de uso.

**Testes:** 215 testes no backend, todos passando. `NotificationIntegrationTest` foi reescrito para e-mail, com falhas temporárias e definitivas simuladas, permissão do gerente e e-mail da reserva online. Novos: `SmtpEmailSenderTest` e verificações de e-mail na reserva, na anonimização e no plano. Frontend: typecheck, lint e build sem erros.

**Ponta a ponta:** 19 verificações OK contra a stack em containers, com o backend apontando para o Mailpit só durante o teste. Inclui confirmação e cancelamento recebidos com acentos, reserva sem e-mail ou com e-mail inválido recusada (400), histórico e isolamento.

**Problemas encontrados e resolvidos**
- O evento de criação do agendamento é publicado dentro de `book()`, antes do retorno: o `contact_email` precisou ser gravado antes do evento, senão a confirmação da reserva online não entrava na fila.
- O `.env` local aponta o backend em container para o Resend. A primeira rodada do teste ponta a ponta tentou enviar para endereços fictícios por ele e foi recusada. As duas notificações de teste foram retiradas da fila, e o teste foi refeito com o backend apontando para o Mailpit. A configuração do Resend foi restaurada no fim.
- O roteiro ponta a ponta lia os erros de campo em `fieldErrors`, mas a API devolve `errors` (erro do roteiro; o frontend já lia `errors`).

**Pendências**
- **Resend em modo de teste:** com o remetente `onboarding@resend.dev`, o Resend só entrega ao dono da conta. Para os clientes receberem os e-mails, é preciso verificar um domínio e ajustar `MAIL_FROM` (ver `docs/deployment-free.md`).
- Link de gestão (consultar e cancelar) ainda não vai nos e-mails: o token só existe em hash. Incluí-lo exige guardá-lo cifrado ou gerar um novo no envio.
- Sem link de descadastro nos e-mails: o cliente pede à barbearia.
- ~~Decidir se o módulo WhatsApp será removido ou reativado como segundo canal.~~ Removido (ver a seção seguinte).
- Verificação visual manual das telas alteradas (Notificações, reserva pública).

## Remoção do WhatsApp; telefone só para contato (2026-12-14)

Pedido do proprietário do produto: tirar o WhatsApp do projeto. O telefone do cliente continua sendo informado, mas serve apenas para contato. Decidido junto:
- o **e-mail** passa a identificar o cliente no agendamento online (um cliente por e-mail em cada barbearia);
- o telefone continua **obrigatório** (reserva online e cadastro pela equipe) e validado como telefone brasileiro;
- a busca de clientes por telefone fica;
- os dados de WhatsApp gravados no banco são **apagados**.

**Entregue**
- Flyway V10:
  - apaga as tabelas `whatsapp_*`, o consentimento de WhatsApp dos clientes, `tenants.whatsapp` e `subscription_plans.whatsapp_enabled`;
  - troca `customers_phone_uk` por `customers_email_uk`; e-mails repetidos ficam com o cadastro mais antigo;
  - remove `appointments.contact_email`, levando o e-mail da reserva para o cadastro que não tinha um.
- Backend:
  - removidos o módulo `whatsapp` (conexão, modelos, webhooks, "SAIR"), `SecretCipher`, a permissão `WHATSAPP_MANAGE`, a rota pública `/api/webhooks/**`, `APP_CREDENTIALS_KEY` e as variáveis `META_*`;
  - reserva online: localiza o cliente pelo e-mail e nunca troca nome nem telefone de um cadastro existente; o limite de 5 reservas por hora passa a ser por e-mail (`bookings-per-email`);
  - cadastro pela equipe: `CUSTOMER_EMAIL_TAKEN` (409) no lugar de `CUSTOMER_PHONE_TAKEN`; telefone repetido é aceito;
  - os avisos vão sempre para o e-mail do cadastro;
  - planos, painel da plataforma, histórico de notificações e retenção sem os campos e prazos do WhatsApp; `ProductionReadiness` só avisa sobre SMTP de testes.
- Frontend:
  - removidas as páginas WhatsApp (barbearia e plataforma) e os itens do menu;
  - cliente sem a caixa de autorização; a lista mostra o e-mail no lugar da coluna WhatsApp;
  - barbearia sem o campo WhatsApp; a página pública mostra só o telefone;
  - planos e painel da plataforma sem WhatsApp; textos de login, privacidade e reserva ajustados ("Telefone: apenas para a barbearia falar com você").
- Infra e docs: `.env.example`, composes, `render.yaml` e `verify.sql` (agora até a V10); `docs/whatsapp.md` apagado; arquitetura, API, banco, segurança, variáveis, implantação e testes atualizados.

**Testes:** 198 testes no backend, todos passando. Saíram 17 testes: os do WhatsApp (integração, regras, cifra) e o do "SAIR". Novos casos cobrem e-mail único com telefone repetido, identidade por e-mail na reserva online e o limite por e-mail. Frontend: typecheck, lint e build sem erros.

**Ponta a ponta:** 27 verificações OK contra a stack em containers, com o backend apontando para o Mailpit só durante o teste:
- a V10 rodou sobre o banco local com dados;
- permissões, API e página pública sem WhatsApp; webhook não é mais público;
- mesmo e-mail com outro telefone reaproveita o cliente sem trocar o telefone; mesmo telefone com outro e-mail cria outro cliente;
- 409 para e-mail repetido; busca por telefone; confirmações recebidas;
- limite por e-mail; isolamento entre barbearias;
- páginas antigas do WhatsApp respondem 404.

A configuração do Resend foi restaurada no fim.

**Problemas encontrados e resolvidos**
- As rodadas do roteiro esgotaram o limite de 10 reservas por IP/hora (todas as chamadas vêm do mesmo IP). O backend local foi reiniciado para zerar os limites em memória, e o roteiro rodou uma vez do início.

**Pendências**
- A V10 roda no Supabase na próxima inicialização do backend no Render (apaga os dados de WhatsApp de lá, se houver). Depois, rodar `infrastructure/supabase/verify.sql`.
- Verificação visual manual das telas alteradas (clientes, barbearia, planos, painel da plataforma, reserva pública).

## Decisões registradas
- Perfis/permissões em enum + matriz em código, em vez de tabelas `roles`/`permissions` (ver `docs/architecture.md`).
- Sessão server-side em vez de JWT (revogação imediata, nada no `localStorage`).
- Outbox de notificações no PostgreSQL, sem Redis no MVP (Fase 4).
- Equipe entra por convite; ninguém define a senha de outra pessoa.
- `SCHEDULE_MANAGE` removida: jornada é parte de `BARBERS_MANAGE`; funcionamento é `TENANT_SETTINGS_MANAGE`.
- Barbeiros e serviços são desativados, nunca excluídos (preserva o histórico da Fase 3).
- Imagens processadas e guardadas no PostgreSQL (`media_files`) no MVP.
- Consentimento de WhatsApp: caixa opcional e desmarcada; nunca revogado por omissão em uma nova reserva. (Removido com o WhatsApp em 2026-12-14.)
- Cliente cancela pelo link; remarca pela equipe.
- A equipe pode marcar em qualquer múltiplo de 5 min, sem antecedência mínima; o cliente segue a grade e as regras.
- Concluído continua ocupando o horário; cancelado e falta liberam.
- Agendamento guarda cópia de nome, preço e duração do serviço.
- Limites das rotas públicas são por instância (mesma pendência do Bucket4j distribuído).
- WhatsApp: credenciais por barbearia, gravadas só pelo SUPER_ADMIN (configuração assistida). O proprietário cuida de modelos e mensagens.
- Mensagens só por modelos aprovados, sempre com as mesmas 6 variáveis (primeiro nome, barbearia, serviço, data, hora, profissional).
- Agendamento pendente não recebe mensagem. A confirmação sai quando a barbearia aprova.
- Lembretes criados na hora do envio (processo periódico), e não na marcação: respeitam remarcações e mudanças de configuração.
- Token recusado pela Meta pausa a fila sem gastar tentativas. A validação seguinte retoma os envios.
- Sem Redis: fila no PostgreSQL com `SKIP LOCKED`.
- Indicadores calculados na hora a partir dos agendamentos (sem tabela de resumo), no fuso da barbearia; agendamento entra no período pela data de início.
- Faturamento do gerente desligado por padrão (`REVENUE_VIEW` configurável), atendendo a "indicadores permitidos" da especificação.
- Relatórios em CSV para Excel em português (`;`, vírgula decimal, BOM), sem PDF no MVP.
- Acesso controlado pela situação da barbearia; a situação da assinatura é informativa e manual.
- Limites do plano barram só o que é novo; rebaixar o plano não desativa barbeiros nem acessos.
- Slug não é alterado pelo administrador (quebraria links já divulgados).
- Preço do plano é informativo; não há cobrança automática.
- Exclusão de cliente por anonimização (a linha fica, sem dados pessoais), para não distorcer agenda e indicadores.
- Exclusão só pelo proprietário e só sem agendamento em aberto no futuro.
- Descadastro por palavra-chave no WhatsApp, lida em memória (nada do texto é gravado).
- Prazos de retenção configuráveis; padrão de 5 anos para auditoria (a confirmar juridicamente).
- CSP estática por causa da pré-renderização parcial do Next.js (sem nonce).
- Produção em um servidor com Docker Compose e Caddy; limites por instância até haver Bucket4j distribuído.
- Avisos aos clientes por e-mail (SMTP), não mais pelo WhatsApp; e-mail obrigatório na reserva online (2026-12-14).
- E-mail da reserva online guardado no agendamento (`contact_email`), sem sobrescrever o cadastro de cliente já existente.
- Avisos sobre o próprio agendamento não pedem caixa de consentimento (execução de contrato); o consentimento de WhatsApp fica só como registro.
- WhatsApp removido (2026-12-14): os avisos são só por e-mail, o telefone do cliente serve apenas para contato (pode se repetir), e o e-mail identifica o cliente no agendamento online.
- Marca trocada de BarberFlow para BarblyDigital (2026-12-15) em telas, e-mails, textos jurídicos e documentação. Identificadores técnicos (pacote `br.com.barberflow`, papel e banco `barberflow*`, nomes de serviços) e migrations já aplicadas não mudam.
