# Docker

## Perfis do Compose

| Comando | Sobe |
|---|---|
| `docker compose up -d` | `postgres` + `mailpit` (para desenvolver backend/frontend localmente) |
| `docker compose --profile app up -d --build` | Tudo acima + `backend` + `frontend` em containers |

As portas são publicadas apenas em `127.0.0.1`.

| Serviço | Porta | Imagem |
|---|---|---|
| postgres | 5432 | `postgres:18-alpine` (volume `pgdata`) |
| mailpit | 1025 (SMTP), 8025 (web) | `axllent/mailpit` (somente desenvolvimento) |
| backend | 8080 | `infrastructure/docker/backend.Dockerfile` |
| frontend | 3000 | `infrastructure/docker/frontend.Dockerfile` |

## Imagens

- **Backend:** build multi-stage com JDK 25 e runtime JRE 25. Camadas extraídas do Spring Boot (cache eficiente), usuário não-root e healthcheck em `/actuator/health`.
- **Frontend:** build multi-stage com Node 24 e saída `standalone` do Next.js, usuário `node`. `BACKEND_URL` é lido em **tempo de execução** pelo proxy `/api/*`.

## Inicialização do Postgres

`infrastructure/postgres/init/01-app-role.sh` cria o usuário de runtime (`POSTGRES_APP_USER`). Ele roda **apenas** quando o volume é criado. Para reaplicar: `docker compose down -v`.

## Logs

```bash
docker compose logs -f backend
```

## Produção

`infrastructure/production/docker-compose.prod.yml`:

- usa as mesmas imagens, com `caddy` na frente;
- só o Caddy publica portas (80/443); banco, backend e frontend ficam na rede interna;
- variáveis obrigatórias falham cedo (`${VAR:?}`);
- o frontend só sobe com o backend saudável.

O frontend também tem healthcheck (`/login`).

Passo a passo, backup e restauração: [deployment.md](deployment.md).
