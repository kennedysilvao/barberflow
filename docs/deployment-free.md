# Ambiente de testes gratuito (Netlify + Render + Supabase)

Versão do BarblyDigital na internet **sem nenhum custo**, para testes e validação. Nenhum dos serviços pede cartão de crédito nos planos usados aqui. Para produção, use o caminho de [deployment.md](deployment.md).

```
Navegador ──HTTPS──▶ Netlify (Next.js) ──HTTPS + segredo──▶ Render (Spring Boot) ──SSL──▶ Supabase (PostgreSQL)
```

- O navegador fala **só** com o Netlify. As chamadas `/api/*` são repassadas pelo proxy do Next.js (`frontend/src/app/api/[...path]/route.ts`). Assim o cookie de sessão continua first-party e não há CORS: o backend mantém o CORS desligado, e nenhuma outra origem consegue chamá-lo pelo navegador.
- O backend no Render só atende quem envia o segredo `APP_PROXY_SECRET` (qualquer outra chamada recebe 404). A exceção é `/actuator/health`, usado pelo Render.
- O proxy envia o IP real do usuário (`x-nf-client-connection-ip`, garantido pelo Netlify) no header `X-BF-Client-IP`. Sem isso, todos os usuários teriam o IP do Netlify, e os limites por IP (login, agendamento online) valeriam para todos juntos.
- O banco continua com RLS e com o usuário de runtime `barberflow_app`, sem BYPASSRLS. A Data API do Supabase não é usada.

## Limites dos planos gratuitos

| Serviço | Limite | Efeito no BarblyDigital |
|---|---|---|
| Render Free | Dorme após 15 min sem requisições; leva cerca de 1 min para acordar. 512 MB de RAM, 750 h/mês | O primeiro acesso depois de um tempo parado pode falhar ou demorar: recarregue a página. Enquanto dorme, lembretes e e-mails aos clientes ficam parados (saem quando ele acordar, se o horário ainda não passou) |
| Render Free | Portas SMTP padrão (25/465/587) bloqueadas | Use a porta 2587 do Resend (já configurada no `render.yaml`) |
| Netlify Free | Funções com tempo máximo de cerca de 10 s | Com o backend dormindo, a primeira requisição pode estourar esse tempo |
| Supabase Free | Projeto pausado após 7 dias sem atividade; 500 MB de banco | Reative pelo painel. As imagens ficam no banco, então evite muitos uploads grandes |
| Resend Free | Sem domínio verificado, só envia para o e-mail dono da conta | Convites e recuperação de senha só chegam a esse e-mail até verificar o domínio |

**Manter o backend acordado (opcional, gratuito):** crie em [cron-job.org](https://cron-job.org) uma tarefa que chama `https://<seu-backend>.onrender.com/actuator/health` a cada 10 minutos. Um único serviço ligado o mês inteiro fica dentro das 750 h do Render.

## Ordem

1. Supabase (banco e usuário da aplicação)
2. Render (backend, que aplica as migrations)
3. Netlify (frontend)
4. Ajustar a URL do frontend no Render e conferir tudo

Gere antes o segredo compartilhado entre Netlify e Render e guarde-o no seu cofre de senhas:

```bash
openssl rand -hex 32
```

## 1. Supabase

1. Em [supabase.com](https://supabase.com), crie um projeto no plano Free. Em **Region**, escolha uma região dos EUA e use a mesma no `region` do `render.yaml` (este projeto usa **East US (North Virginia)** = `virginia`). Cada requisição faz várias consultas, e um banco em São Paulo com o backend nos EUA ficaria lento. Guarde a senha do banco: é a senha do usuário `postgres`.
2. **Desligue a Data API:** nas configurações do projeto, abra *Data API* e desative a opção que habilita a API (o nome do menu muda entre versões do painel). O BarblyDigital não usa a API REST do Supabase. A migration V8 também remove o acesso dos papéis `anon` e `authenticated` às tabelas, como segunda proteção.
3. **Crie o usuário da aplicação:** no *SQL Editor*, cole [`infrastructure/supabase/setup.sql`](../infrastructure/supabase/setup.sql), troque a senha de exemplo por uma senha forte e execute. Depois, apague a senha do editor.
4. **Pegue a conexão:** clique em *Connect* no topo do painel e copie os dados do pooler (Supavisor). Ele funciona com IPv4 (a conexão direta do plano gratuito é só IPv6). Use a porta **6543** (*Transaction pooler*). A partir do Render, o pooler às vezes corta a conexão logo no SSL (`08001`/`08006`, `Broken pipe`), nas duas portas. Por isso o Flyway tenta conectar de novo até 10 vezes, a cada 10 s (`DB_CONNECT_RETRIES`), antes de desistir. O backend é compatível com o modo transação: o contexto da barbearia para o RLS usa `set_config(..., true)` (vale só na transação) e o Flyway usa trava de transação. Você vai precisar de:
   - host, por exemplo `aws-2-us-east-1.pooler.supabase.com` (o prefixo `aws-0`, `aws-1`... varia por projeto), e porta `6543`;
   - a referência do projeto (`<ref>`), que aparece no usuário `postgres.<ref>`.

## 2. Render (backend)

1. Em [render.com](https://render.com), entre com o GitHub. Escolha *New → Blueprint* e selecione o repositório. O Render lê o [`render.yaml`](../render.yaml): Dockerfile existente, plano Free, região Virginia, health check em `/actuator/health`.
2. Preencha as variáveis pedidas:

| Variável | Valor |
|---|---|
| `DB_URL` | `jdbc:postgresql://<host-do-pooler>:6543/postgres?sslmode=require&prepareThreshold=0` (`prepareThreshold=0` desliga os *prepared statements* do servidor, que o modo transação não garante) |
| `DB_APP_USER` | `barberflow_app.<ref>` |
| `DB_APP_PASSWORD` | senha definida no `setup.sql` |
| `DB_OWNER_USER` | `postgres.<ref>` |
| `DB_OWNER_PASSWORD` | senha do banco do Supabase |
| `APP_FRONTEND_URL` | por enquanto `https://exemplo.netlify.app`; ajuste no passo 4 |
| `APP_PROXY_SECRET` | o segredo gerado acima |
| `MAIL_HOST` / `MAIL_USERNAME` / `MAIL_PASSWORD` | `smtp.resend.com` / `resend` / chave de API do Resend (use uma chave só para este ambiente) |
| `MAIL_FROM` | `BarblyDigital <onboarding@resend.dev>` enquanto o domínio não estiver verificado. **Atenção:** com esse remetente de teste, o Resend só entrega para o e-mail dono da conta. Os avisos de agendamento aos clientes (confirmação, lembretes etc.) só chegam a outros endereços depois de verificar um domínio no Resend e usar um remetente desse domínio; até lá, eles aparecem como falha no histórico de **Notificações** |
| `APP_BOOTSTRAP_ADMIN_EMAIL` | seu e-mail (vira o primeiro SUPER_ADMIN) |

3. Aguarde o deploy. Na primeira inicialização, o Flyway aplica no Supabase as migrations que faltam (até a V10). O log deve mostrar `Successfully applied N migrations` (ou `Schema "public" is up to date`) e `Started BarberflowApplication`. Anote a URL do serviço, por exemplo `https://barberflow-backend.onrender.com`.
4. Conferência: `https://<backend>.onrender.com/actuator/health` responde `{"status":"UP"}`, e `https://<backend>.onrender.com/api/auth/csrf` responde **404**, porque está sem o segredo.

O `sslmode=require` criptografa a conexão com o banco. Para validar também o certificado, baixe o certificado do Supabase (*Project Settings → Database → SSL*) e use `sslmode=verify-full`. Isso exige incluir o arquivo na imagem e fica para a produção.

## 3. Netlify (frontend)

1. Em [netlify.com](https://netlify.com), entre com o GitHub. Escolha *Add new site → Import an existing project* e selecione o repositório. O [`netlify.toml`](../netlify.toml) já informa a pasta `frontend` e o Node 22.
2. Em *Environment variables*, crie:
   - `BACKEND_URL` = URL do Render, sem barra no final;
   - `BACKEND_PROXY_SECRET` = o mesmo segredo de `APP_PROXY_SECRET`.
3. Faça o deploy e anote a URL do site, por exemplo `https://barberflow-teste.netlify.app`.

## 4. Ajustes finais e conferência

1. No Render, troque `APP_FRONTEND_URL` pela URL do Netlify. Ela é usada nos links dos e-mails. O Render faz um novo deploy.
2. No *SQL Editor* do Supabase, rode [`infrastructure/supabase/verify.sql`](../infrastructure/supabase/verify.sql): todas as linhas devem mostrar `ok = true`.
3. No site:
   - cadastre uma barbearia, faça login e logout;
   - envie a logo (upload pelo proxy);
   - faça um agendamento pela página pública;
   - cadastre uma segunda barbearia e confirme que uma não vê os dados da outra;
   - peça a recuperação de senha e confirme que o e-mail chega (para o e-mail dono da conta no Resend).

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| Deploy do Render falha com `APP_FRONTEND_URL deve começar com https://` | Preencha a variável com `https://` |
| `APP_PROXY_SECRET deve ter pelo menos 32 caracteres` | Gere o segredo com `openssl rand -hex 32` |
| Site abre, mas tudo dá 404 ao chamar a API | `BACKEND_PROXY_SECRET` no Netlify diferente de `APP_PROXY_SECRET` no Render |
| Site abre, mas a API dá 502 ou demora | Backend dormindo (aguarde cerca de 1 min) ou `BACKEND_URL` errado |
| `password authentication failed` no log do Render | Usuário sem o sufixo `.<ref>` ou senha errada |
| Migration V1 falha com `role "barberflow_app" does not exist` | `setup.sql` não foi executado antes do primeiro deploy. Rode-o e faça o deploy de novo |
| Backend reinicia sozinho por falta de memória | Confira se `JAVA_TOOL_OPTIONS` do `render.yaml` foi aplicado |
