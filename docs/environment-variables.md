# Variáveis de ambiente

Modelo: [`.env.example`](../.env.example). **Nunca** versione o `.env`.

## PostgreSQL / Compose

| Variável | Obrigatória | Descrição |
|---|---|---|
| `POSTGRES_DB` | sim | Nome do banco |
| `POSTGRES_USER` / `POSTGRES_PASSWORD` | sim | Dono do schema (Flyway) |
| `POSTGRES_APP_USER` / `POSTGRES_APP_PASSWORD` | sim | Usuário de runtime (sujeito a RLS) |
| `POSTGRES_PORT` | não | Porta publicada no host (padrão 5432) |

## Backend

| Variável | Padrão | Descrição |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | — | `dev` (Swagger habilitado) ou `prod` (logs JSON) |
| `DB_URL` | `jdbc:postgresql://localhost:5432/barberflow` | URL JDBC |
| `DB_APP_USER` / `DB_APP_PASSWORD` | `POSTGRES_APP_*` | Credenciais de runtime |
| `DB_OWNER_USER` / `DB_OWNER_PASSWORD` | `POSTGRES_USER` / `POSTGRES_PASSWORD` | Credenciais do Flyway |
| `APP_FRONTEND_URL` | `http://localhost:3000` | Base dos links enviados por e-mail |
| `APP_COOKIE_SECURE` | `true` | Cookie de sessão só por HTTPS. Use `false` apenas em desenvolvimento via http |
| `MAIL_HOST` / `MAIL_PORT` | `localhost` / `1025` | Servidor SMTP |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | vazio | Autenticação SMTP |
| `MAIL_FROM` | `BarberFlow <nao-responda@barberflow.local>` | Remetente |
| `MAIL_STARTTLS_REQUIRED` | `false` (`true` no compose de produção) | Recusa enviar sem STARTTLS. O STARTTLS é sempre usado quando o servidor oferece |
| `DOCKER_MAIL_HOST` / `DOCKER_MAIL_PORT` | vazio (Mailpit) | Só na stack local em containers: servidor SMTP real no lugar do Mailpit |

| `APP_CREDENTIALS_KEY` | vazio | Chave AES-256 (32 bytes em Base64) que criptografa os tokens da Meta. Gere com `openssl rand -base64 32`. Sem ela, não é possível salvar credenciais do WhatsApp |
| `META_APP_SECRET` | vazio | App Secret do app da Meta; valida a assinatura dos webhooks. Vazio = webhook desativado (503) |
| `META_WEBHOOK_VERIFY_TOKEN` | vazio | Texto combinado com a Meta ao cadastrar a URL do webhook |
| `META_GRAPH_API_VERSION` | `v23.0` | Versão da Graph API |
| `META_GRAPH_BASE_URL` | `https://graph.facebook.com` | Só para testes locais com simulador. Não altere em produção |
| `APP_NOTIFICATION_JOBS_ENABLED` | `true` | Liga os processos de envio e lembretes |
| `APP_BOOTSTRAP_ADMIN_EMAIL` | vazio | Se preenchido e o e-mail ainda não existir, cria o primeiro SUPER_ADMIN na inicialização e envia por e-mail o link para ele definir a senha. Nunca promove uma conta existente |
| `APP_BOOTSTRAP_ADMIN_NAME` | `Administrador da plataforma` | Nome desse administrador |
| `APP_CREDENTIALS_KEY_PREVIOUS` | vazio | Só durante a rotação: chave **antiga**. Na inicialização, os tokens são recifrados com `APP_CREDENTIALS_KEY`; depois esvazie |
| `APP_RETENTION_ENABLED` | `true` | Limpeza diária dos dados vencidos (prazos em `app.privacy` e em [security.md](security.md)) |
| `PORT` | `8080` | Porta HTTP. Render e similares definem automaticamente |
| `DB_APP_ROLE` | valor de `DB_APP_USER` | Nome do papel de runtime nos `GRANT` das migrations. No Supabase o login tem sufixo (`barberflow_app.<ref>`) e o papel não: use `barberflow_app` |
| `DB_POOL_SIZE` | `10` | Conexões no pool. No Session Pooler do Supabase gratuito, use `5` |
| `APP_PROXY_SECRET` | vazio | Só com backend separado do frontend ([deployment-free.md](deployment-free.md)): segredo compartilhado com o proxy do Next.js (mínimo 32 caracteres). Com ele, o backend só atende chamadas do proxy (resposta 404 para as demais, exceto `/actuator/health`) e lê o IP do cliente do header `X-BF-Client-IP`. Vazio = desligado |

Fila de notificações por e-mail (`application.yml`, prefixo `app.notifications`): lote por rodada, tentativas, esperas, reserva e tolerância de atraso dos lembretes. Os avisos aos clientes usam o mesmo SMTP (`MAIL_*`) dos convites e da recuperação de senha. Detalhes em [architecture.md](architecture.md#notificações-por-e-mail-outbox).

Limites de segurança (ajustáveis em `application.yml`, prefixo `app.security`): falhas por e-mail e por IP, janela, bloqueio da conta, validade do token de redefinição.

## Frontend

| Variável | Padrão | Descrição |
|---|---|---|
| `BACKEND_URL` | `http://localhost:8080` | Endereço do backend visto pelo servidor Next.js (runtime) |
| `BACKEND_PROXY_SECRET` | vazio | Só no Netlify: mesmo valor de `APP_PROXY_SECRET` do backend. O proxy passa a enviar o segredo e o IP real do cliente (`x-nf-client-connection-ip`) |
