# BarberFlow

Plataforma SaaS multiempresa para gestão de barbearias: agenda por barbeiro, clientes, serviços, agendamento online e notificações pelo WhatsApp (API oficial da Meta).

> **Status:** Fase 1 (fundação) concluída. Veja [PROGRESS.md](PROGRESS.md).

## Stack

| Camada | Tecnologias |
|---|---|
| Backend | Java 25, Spring Boot 4.2, Spring Security 7, Spring Session JDBC, JPA/Hibernate 7, Flyway, springdoc |
| Frontend | Next.js 16 (App Router), React 19, TypeScript, Tailwind CSS 4, shadcn/ui, React Hook Form, Zod, TanStack Query |
| Banco | PostgreSQL 18 com Row Level Security |
| Infra | Docker, Docker Compose |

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
| [WhatsApp](docs/whatsapp.md) | Configuração da Cloud API, modelos e mensagens automáticas |
| [Testes](docs/testing.md) | Como executar e o que cobrem |
| [Produção](docs/deployment.md) | Requisitos de publicação |

## Estrutura

```
backend/         API Spring Boot (monólito modular)
frontend/        Next.js (painel + futura página pública /b/<slug>)
infrastructure/  Dockerfiles e scripts de inicialização do Postgres
docs/            Documentação
```
