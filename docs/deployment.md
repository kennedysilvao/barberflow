# Publicação em produção

Caminho pronto: um servidor Linux com Docker, usando `infrastructure/production/`. Em outro provedor (ex.: banco gerenciado, contêineres gerenciados), mantenha os mesmos requisitos.

Ambiente de testes sem custo (Netlify + Render + Supabase): [deployment-free.md](deployment-free.md).

## Componentes

| Serviço | Papel | Exposto |
|---|---|---|
| `caddy` | HTTPS automático (Let's Encrypt), HSTS, bloqueio de `/actuator`, sobrescreve `X-Forwarded-For` com o IP real | **80 e 443** (único) |
| `frontend` | Next.js; repassa `/api/*` ao backend | rede interna |
| `backend` | Spring Boot no perfil `prod` (logs JSON, sem Swagger, verificação de prontidão) | rede interna |
| `postgres` | PostgreSQL 18 com RLS; dados no volume `pgdata` | rede interna |

## Passo a passo

1. **Domínio:** aponte o DNS (registro A/AAAA) para o servidor e libere as portas 80 e 443.
2. **Configuração:**

   ```bash
   cp infrastructure/production/.env.production.example infrastructure/production/.env.production
   chmod 600 infrastructure/production/.env.production
   ```

   Preencha todos os valores. Senhas e chaves fortes: `openssl rand -base64 32`. O arquivo é ignorado pelo Git; nunca o versione.
3. **SMTP transacional real** (Amazon SES, Resend, Postmark...) com SPF e DKIM no domínio. Sem e-mail, não há convites, recuperação de senha nem o link do primeiro administrador.

   Com o **Resend**:
   1. Em *Domains*, adicione o domínio do remetente (de preferência um subdomínio, como `mail.seudominio.com.br`) e crie no DNS os registros que o Resend mostrar (DKIM e SPF/MX). Aguarde o status *Verified*.
   2. Crie o registro DMARC: `_dmarc.seudominio.com.br`, tipo TXT, valor `v=DMARC1; p=none;`.
   3. Em *API Keys*, crie uma chave com permissão *Sending access*, restrita a esse domínio.
   4. No `.env.production`: `MAIL_HOST=smtp.resend.com`, `MAIL_PORT=587`, `MAIL_USERNAME=resend`, `MAIL_PASSWORD=<chave re_...>`, `MAIL_STARTTLS_REQUIRED=true`, `MAIL_FROM=BarberFlow <nao-responda@mail.seudominio.com.br>`.
   5. Teste pela tela *Esqueci minha senha* e confira a entrega em *Emails*, no painel do Resend.
4. **Subir:**

   ```bash
   docker compose -f infrastructure/production/docker-compose.prod.yml \
                  --env-file infrastructure/production/.env.production up -d --build
   ```

   O Flyway cria o banco na primeira inicialização. O backend **se recusa a subir** no perfil `prod` se o cookie não for `Secure` ou se o endereço não for HTTPS, e avisa no log se faltar SMTP real, `APP_CREDENTIALS_KEY` ou os segredos da Meta.
5. **Primeiro administrador:** com `APP_BOOTSTRAP_ADMIN_EMAIL` preenchido, o link para definir a senha chega por e-mail. A variável não promove contas existentes; pode ficar ou ser esvaziada.
6. **WhatsApp:** cadastre o webhook `https://SEU-DOMINIO/api/webhooks/whatsapp` na Meta com o `META_WEBHOOK_VERIFY_TOKEN`. Ver [whatsapp.md](whatsapp.md).
7. **Textos jurídicos:** preencha os campos entre colchetes em `/privacidade` e `/termos` (`frontend/src/app/(public)/`) e faça a revisão jurídica antes de abrir para clientes.

## Requisitos (para qualquer hospedagem)

1. HTTPS para o usuário, com `APP_COOKIE_SECURE=true`.
2. Proxy de borda que **sobrescreva** `X-Forwarded-For` com o IP real. O Caddy faz isso sem `trusted_proxies`; no Nginx, use `proxy_set_header X-Forwarded-For $remote_addr;`. Sem isso, o limite por IP pode ser burlado.
3. Backend e banco fora da internet. `/actuator` não deve ser público.
4. Banco:
   - o dono do schema não é superusuário;
   - o usuário de runtime é `NOSUPERUSER NOBYPASSRLS` e não é dono das tabelas (o script em `infrastructure/postgres/init` já cria assim);
   - em banco gerenciado, ative TLS na conexão.
5. Segredos só em variáveis de ambiente ou gerenciador de segredos.

## Backup e restauração

```bash
# backup (agende diariamente, ex.: cron às 02:00)
infrastructure/scripts/backup.sh /var/backups/barberflow 14

# restauração: APAGA os dados atuais
docker compose -f infrastructure/production/docker-compose.prod.yml --env-file infrastructure/production/.env.production stop backend
infrastructure/scripts/restore.sh /var/backups/barberflow/barberflow-AAAAMMDDTHHMMSSZ.dump --confirmar
docker compose -f infrastructure/production/docker-compose.prod.yml --env-file infrastructure/production/.env.production start backend
```

- O backup usa `pg_dump` em formato custom, é validado com `pg_restore --list` e fica com permissão 600. Arquivos com mais de N dias (padrão 14) são removidos.
- **Copie os backups para fora do servidor** (bucket com criptografia e acesso restrito). Eles contêm dados pessoais.
- A restauração reaplica os privilégios do usuário de runtime. Teste a restauração periodicamente em outro ambiente.
- Para usar os scripts com o compose de desenvolvimento: `COMPOSE_FILE=docker-compose.yml ENV_FILE=.env`.
- Guarde `APP_CREDENTIALS_KEY` **separada** dos backups. Sem ela, os tokens do WhatsApp restaurados não abrem.

## Rotação da chave de credenciais

1. Gere a nova chave (`openssl rand -base64 32`).
2. Coloque a chave atual em `APP_CREDENTIALS_KEY_PREVIOUS` e a nova em `APP_CREDENTIALS_KEY`.
3. Reinicie o backend. Os tokens são recifrados com a nova chave na inicialização, e o log informa quantos.
4. Esvazie `APP_CREDENTIALS_KEY_PREVIOUS` e reinicie de novo.

## Atualizações

```bash
git pull
docker compose -f infrastructure/production/docker-compose.prod.yml --env-file infrastructure/production/.env.production up -d --build
```

Faça um backup antes. O backend termina as requisições em andamento antes de parar (desligamento gracioso). As migrations rodam na inicialização.

## Instância única vs. múltiplas

A fila de notificações suporta várias instâncias (`SKIP LOCKED` e chave única). Os limites de tentativas e de requisições ficam em memória, por instância. Antes de escalar o backend horizontalmente, migre para o backend distribuído do Bucket4j (PostgreSQL ou Redis).

## Monitoramento

- **Saúde:** `docker compose ... ps` mostra os healthchecks de banco, backend e frontend.
- **Logs:** JSON (ECS) com `requestId`, `tenantId` e `userId`, sem senhas nem tokens. Envie-os a um agregador e configure alertas para:
  - erros (`ERROR`);
  - falhas de envio do WhatsApp;
  - o resumo diário `Retenção de dados`.
