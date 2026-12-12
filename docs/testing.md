# Testes

## Executar

```bash
# Backend: requer Docker em execução (Testcontainers sobe um PostgreSQL 18)
cd backend
./mvnw test

# Frontend
cd frontend
npx tsc --noEmit && npm run lint && npm run build
```

Os testes de integração **não** usam H2. Eles rodam contra PostgreSQL real, com o mesmo arranjo de usuários de produção (owner para o Flyway e usuário de runtime sujeito a RLS), servidor HTTP real em porta aleatória e um cliente HTTP que guarda cookies e envia o CSRF como um navegador. Nenhum teste depende de serviços externos: o e-mail é substituído por `RecordingEmailSender`.

## Cobertura (Fase 1): 61 testes

| Classe | O que comprova |
|---|---|
| `AuthFlowIntegrationTest` (16) | Cadastro (normalização, duplicidade, validações); login/logout; cookie `HttpOnly`/`SameSite`; troca do ID de sessão; respostas idênticas para e-mail inexistente; bloqueio após falhas (inclusive com senha correta); CSRF obrigatório; recuperação de senha completa (uso único, só hash armazenado, encerra sessões); troca de senha; hash Argon2id |
| `AuthorizationIntegrationTest` (8) | Permissões de OWNER/MANAGER/BARBER; área `/api/admin` restrita; SUPER_ADMIN sem acesso a dados de barbearia; mudança de perfil vale na hora; barbearia bloqueada ou vínculo desativado encerram a sessão |
| `TenantIsolationIntegrationTest` (9) | **Isolamento entre barbearias**: troca manual de ID resulta em 404; listagens só do próprio tenant; `id`/`tenantId` no payload ou na query são ignorados; filtro do Hibernate funciona **mesmo com o RLS desligado**; inserção com tenant alheio é rejeitada; sem contexto nada é visível; auditoria isolada |
| `RowLevelSecurityIntegrationTest` (7) | **RLS com SQL puro**: sem contexto nada é visível; leitura, UPDATE, DELETE e INSERT restritos ao tenant; contexto não vaza entre transações na mesma conexão; usuário de runtime sem bypass; **toda tabela com `tenant_id` tem RLS** (protege migrations futuras) |
| `ArchitectureTest` (6) | Entidades com tenant ou marcadas `@GlobalEntity`; acesso de sistema só com `@SystemAccess`; sem SQL nativo em repositórios; controllers sem repositórios; `shared` sem dependência de domínio; sem ciclos |
| `PolicyUnitTest` (15) | Política de senha, slug, matriz de permissões, bloqueio de conta |

## Cobertura (Fase 2): 122 testes

| Classe | O que comprova |
|---|---|
| `BarberIntegrationTest` (8) | Cadastro com telefone normalizado; jornada inicial copiada do funcionamento; jornada com intervalos; folgas no fuso da barbearia; foto (re-codificada, EXIF removido); permissões |
| `ServiceIntegrationTest` (5) | Cadastro, nome duplicado sem diferenciar maiúsculas, duração inválida, vínculo com barbeiros, desativação |
| `ScheduleIntegrationTest` (8) | Horário de funcionamento, jornada e intervalos válidos/inválidos, folgas, permissões |
| `TeamIntegrationTest` (9) | Convite por e-mail, prévia, aceite com senha própria, uso único, expiração, reenvio, cancelamento, proprietário imutável, desativação encerra a sessão |
| `TenantSettingsIntegrationTest` (5) | Fuso e regras; permissão do gerente sobre barbeiros vale na hora; logo; arquivo grande (413) e não-imagem (422) |
| `CrossTenantEndpointsIntegrationTest` (4) | Todos os endpoints novos com IDs de outra barbearia → 404/422 |
| `WeeklySchedulesTest` (4), `PhonesTest` (12), `ImageProcessorTest` (5) | Validação de grade semanal, normalização de telefone, processamento de imagem |

## Cobertura (Fase 3): 149 testes

| Classe | O que comprova |
|---|---|
| `AppointmentIntegrationTest` (11) | Criação, conflito, fora da jornada, remarcação com histórico, transições de status, escopo do barbeiro, idempotência, **8 requisições simultâneas → só uma aceita**, *exclusion constraint* direto no banco |
| `AvailabilityTest` (4) | Grade de horários, intervalos, folgas e antecedência |
| `CustomerIntegrationTest` (4) | Cadastro, telefone duplicado, busca por nome e telefone, consentimento |
| `PublicBookingIntegrationTest` (8) | Página pública sem dados sensíveis, reserva sem conta, aprovação manual, token só em hash, consulta e cancelamento pelo link, prazo de cancelamento, slug inexistente, imagens permitidas |
| `CrossTenantEndpointsIntegrationTest` | Ampliado com clientes e agendamentos de outra barbearia → 404/422 |

## Validação ponta a ponta

A cada fase, o fluxo principal também é exercitado contra a stack em containers (`docker compose --profile app up`), passando pelo proxy do Next.js: cadastro, sessão, CSRF, edição, recuperação de senha via Mailpit e logout. Na Fase 2: logo por multipart pelo proxy, barbeiros, jornadas, folgas, serviços, convites recebidos no Mailpit e aceitos, permissões de gerente e barbeiro, isolamento entre duas barbearias e carregamento de todas as páginas. Na Fase 3: clientes, agenda da equipe, conflito e remarcação, página pública com reserva sem conta, consulta/cancelamento pelo link em outro navegador, aprovação manual, reservas simultâneas, barbeiro convidado restrito aos próprios agendamentos e isolamento entre barbearias.
