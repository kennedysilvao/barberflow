# BarberFlow

Plataforma SaaS multiempresa para gestão de barbearias: agenda por barbeiro, clientes, serviços, agendamento online e notificações por e-mail (confirmação, remarcação, cancelamento e lembretes).

> **Status:** Fases 1 a 7 concluídas (MVP pronto para publicação, pendente de credenciais reais e revisão jurídica). Veja [PROGRESS.md](PROGRESS.md).

## Stack

| Camada | Tecnologias |
|---|---|
| Backend | Java 25, Spring Boot 4.2, Spring Security 7, Spring Session JDBC, JPA/Hibernate 7, Flyway, springdoc |
| Frontend | Next.js 16 (App Router), React 19, TypeScript, Tailwind CSS 4, shadcn/ui, React Hook Form, Zod, TanStack Query |
| Banco | PostgreSQL 18 com Row Level Security |
| Infra | Docker, Docker Compose, Caddy (produção) |

## Início rápido

Pré-requisitos: Docker Desktop, JDK 25, Node.js 24+.

```bash
cp .env.example .env          # ajuste as senhas
docker compose up -d          # Postgres + Mailpit
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
cd frontend && npm install && npm run dev
```

- Aplicação: http://localhost:3000
- API (Swagger, perfil dev): http://localhost:8080/api/docs/ui
- E-mails de desenvolvimento (Mailpit): http://localhost:8025

Stack completa em containers: `docker compose --profile app up -d --build`.

## Documentação

| Guia | Conteúdo |
|---|---|
| [Arquitetura](docs/architecture.md) | Módulos, multi-tenancy, autenticação, decisões |
| [Banco de dados](docs/database.md) | Modelo, RLS, migrations |
| [API](docs/api.md) | Endpoints e convenções de erro |
| [Segurança e LGPD](docs/security.md) | Medidas de proteção implementadas e pendentes |
| [Configuração local](docs/local-setup.md) | Ambiente de desenvolvimento |
| [Docker](docs/docker.md) | Compose, imagens, perfis |
| [Variáveis de ambiente](docs/environment-variables.md) | Referência completa |
| [WhatsApp](docs/whatsapp.md) | Integração com a Cloud API (fora de uso para avisos: os clientes recebem e-mails) |
| [Testes](docs/testing.md) | Como executar e o que cobrem |
| [Produção](docs/deployment.md) | Publicação, backup, restauração e rotação de chaves |

## Estrutura

```
backend/         API Spring Boot (monólito modular)
frontend/        Next.js (painel, página pública /b/<slug>, páginas legais)
infrastructure/  Dockerfiles, init do Postgres, compose de produção (Caddy), backup e restauração
docs/            Documentação
```
