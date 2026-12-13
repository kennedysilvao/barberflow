# Configuração local

## Pré-requisitos

| Ferramenta | Versão testada | Observação |
|---|---|---|
| JDK | Temurin 25 | O Maven vem pelo wrapper (`./mvnw`), sem instalação |
| Node.js | 24+ (testado com 26) | |
| Docker Desktop | 4.x (WSL2 no Windows) | Necessário para o Postgres e para os testes de integração |
| Git | 2.x | |

No Windows com mais de um JDK instalado, aponte o `JAVA_HOME` para o JDK 25 antes de usar o `mvnw`:

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot"
```

## Passo a passo

```bash
# 1. Variáveis de ambiente (o backend lê ../.env automaticamente)
cp .env.example .env
#    troque POSTGRES_PASSWORD e POSTGRES_APP_PASSWORD

# 2. Infraestrutura
docker compose up -d                 # Postgres :5432 e Mailpit :1025/:8025

# 3. Backend (aplica as migrations Flyway ao iniciar)
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# 4. Frontend
cd frontend
npm install
npm run dev                          # http://localhost:3000
```

Em desenvolvimento via `http://`, mantenha `APP_COOKIE_SECURE=false` no `.env`. Caso contrário, o navegador não envia o cookie de sessão.

## Primeiro acesso

1. Acesse http://localhost:3000/cadastro e cadastre uma barbearia.
2. Para testar a recuperação de senha, abra o e-mail em http://localhost:8025 (Mailpit).

### Criar um SUPER_ADMIN

Defina `APP_BOOTSTRAP_ADMIN_EMAIL` no `.env` com um e-mail que ainda não tenha conta e reinicie o backend. O link para definir a senha chega no Mailpit (http://localhost:8025). O administrador acessa **Plataforma**, **Barbearias** e **Planos**.

Alternativa manual (contas já existentes):

```bash
docker compose exec postgres psql -U barberflow_owner -d barberflow
```

Gere o hash pela aplicação (cadastre um usuário e copie `password_hash`) ou use um hash Argon2id com prefixo `{argon2}`. Depois:

```sql
UPDATE users SET platform_role = 'SUPER_ADMIN' WHERE email = 'seu@email.com';
```

## Recriar o banco do zero

```bash
docker compose down -v && docker compose up -d
```
