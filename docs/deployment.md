# Publicação em produção

> Guia preliminar. A preparação completa para produção é a Fase 7.

## Requisitos obrigatórios

1. **HTTPS** de ponta a ponta para o usuário, com `APP_COOKIE_SECURE=true` (padrão).
2. **Proxy reverso na frente do Next.js** (Nginx, Caddy ou load balancer gerenciado) que **sobrescreva** o `X-Forwarded-For` com o IP real do cliente. Exemplo com Nginx:

   ```nginx
   proxy_set_header X-Forwarded-For $remote_addr;   # sobrescreve, não concatena
   proxy_set_header X-Forwarded-Proto $scheme;
   ```

   Sem isso, um cliente pode forjar o IP e contornar o limite de tentativas por IP.
3. **Backend em rede privada**, acessível somente pelo frontend. Não exponha a porta 8080.
4. **Banco:** o dono do schema (`DB_OWNER_USER`) **não** deve ser superusuário. O usuário de runtime precisa ser `NOSUPERUSER NOBYPASSRLS` e não pode ser dono das tabelas. Habilite backups e TLS na conexão.
5. `SPRING_PROFILES_ACTIVE=prod`: Swagger desabilitado e logs JSON (ECS).
6. **SMTP** transacional real (ex.: Amazon SES, Resend, Postmark) com SPF/DKIM configurados.
7. Segredos fora do repositório (variáveis do provedor ou gerenciador de segredos).
8. **WhatsApp:**
   - defina `APP_CREDENTIALS_KEY` (guarde a chave: sem ela, os tokens salvos não abrem), `META_APP_SECRET` e `META_WEBHOOK_VERIFY_TOKEN`;
   - cadastre o webhook `https://SEU-DOMINIO/api/webhooks/whatsapp` na Meta.
   - Ver [whatsapp.md](whatsapp.md).
9. **Primeiro administrador:** defina `APP_BOOTSTRAP_ADMIN_EMAIL` (com SMTP funcionando), suba o backend e use o link recebido por e-mail para criar a senha. Depois disso a variável pode ficar como está (não recria nem promove contas) ou ser esvaziada.

## Instância única vs. múltiplas

A fila de notificações já suporta várias instâncias (`SKIP LOCKED` e chave única). Os limites de tentativas de login hoje ficam em memória. Com mais de uma instância do backend, migre para o backend distribuído do Bucket4j (Redis ou PostgreSQL) antes de escalar horizontalmente.
