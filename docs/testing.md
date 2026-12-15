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

## Cobertura (Fase 4): 174 testes

Os testes do WhatsApp desta fase (`WhatsAppIntegrationTest`, `WhatsAppRulesTest`, `SecretCipherTest` e o simulador `MetaStub`) foram removidos com a integração, em dezembro de 2026. O `NotificationIntegrationTest` foi reescrito para os e-mails.

| Classe | O que comprova |
|---|---|
| `WhatsAppIntegrationTest` (8) | Configuração pelo SUPER_ADMIN; token cifrado no banco e ausente de respostas, auditoria e URLs; token errado e número de outra conta viram ERROR; número único entre barbearias; desconexão; permissões; modelos e verificação na Meta; webhook: verificação, assinatura, número desconhecido, mensagem recebida sem conteúdo |
| `NotificationIntegrationTest` (10) | Confirmação gravada com o agendamento e enviada como modelo com os 6 parâmetros; webhooks avançam o status sem regredir e não cruzam barbearias; sem consentimento, sem integração ou desativada não envia; consentimento retirado depois descarta; aprovação manual; remarcação descarta a confirmação antiga; lembretes no horário, sem duplicata, nem depois de cancelar; nada de lembrete atrasado; tentativas com espera e limite de 5; erro definitivo sem nova tentativa; token recusado pausa a fila até validar; **4 processos em paralelo não enviam nada duas vezes** |
| `SecretCipherTest` (3) | AES-GCM: ida e volta, outro contexto, adulteração ou outra chave falham; chave obrigatória com 32 bytes |
| `WhatsAppRulesTest` (4) | Assinatura HMAC, classificação dos erros da Meta, ordem dos status de entrega, janela de 24 h |

## Cobertura (Fase 5): 184 testes

| Classe | O que comprova |
|---|---|
| `DashboardIntegrationTest` (6) | Somas por status, cancelamento por quem cancelou, origem; faturamento só de concluídos, com o preço registrado; atendimento às 23:30 de São Paulo conta no dia certo (fuso); serviços e barbeiros ordenados; situação de hoje, semana e futuros; outra barbearia nunca entra; gerente sem valores até o proprietário liberar (sem novo login); barbeiro 403; período inválido 422; parâmetro ausente 400; CSV com cabeçalho, BOM, nome do arquivo, sem cache, fórmula neutralizada e exportação auditada |
| `DashboardReportsTest` (3) | Escape de CSV (fórmulas, `;`, aspas, quebra de linha) e valores com vírgula decimal |
| `PolicyUnitTest` (+1) | Matriz da permissão `REVENUE_VIEW` |

## Cobertura (Fase 6): 192 testes

| Classe | O que comprova |
|---|---|
| `PlatformAdminIntegrationTest` (8) | Área da plataforma só para SUPER_ADMIN (403/401); autocadastro no plano padrão em teste, sem observações para o proprietário; criação pela plataforma com link de boas-vindas, definição de senha, login, slug/e-mail repetidos e reenvio; bloqueio derruba sessão, login, página pública e link de gestão, e a reativação devolve tudo; limites de barbeiros, acessos e WhatsApp (outbox vazia); cadastro de planos e troca do padrão; listagem, detalhe, visão geral e edição; bootstrap do primeiro administrador |
| `ArchitectureTest` | `shared` também independente de `subscription` e `platform` |

## Cobertura (Fase 7): 206 testes

| Classe | O que comprova |
|---|---|
| `RouteInventoryTest` (3) | Todas as 99 rotas da API estão classificadas (pública, plataforma, própria sessão ou teste cross-tenant nomeado); rota nova sem classificação falha. Toda rota não pública responde 401 sem sessão; toda rota de plataforma responde 403 ao proprietário |
| `PrivacyIntegrationTest` (5) | Pedido pelo link (idempotente, token errado 404), só o proprietário vê e atende, bloqueio com agendamento em aberto, anonimização completa (cliente, agendamentos, histórico, conversa, autorização) e auditoria sem dado pessoal; outra barbearia não vê nem anonimiza (404); recusa com motivo; "SAIR" pelo WhatsApp em texto e botão, inclusive telefone sem o 9º dígito; limpeza por prazo apaga só o que venceu |
| `ApiRateLimitIntegrationTest` (1) | 429 com `Retry-After` na cadeia real de filtros; outro usuário não é afetado |
| `ApiRateLimitFilterTest` (2) | Orçamento separado por usuário; requisições anônimas ficam com os limites próprios |
| `ProductionReadinessTest` (2) | Perfil `prod` recusa cookie sem `Secure` e endereço sem HTTPS; avisa sobre SMTP de desenvolvimento e segredos ausentes |
| `SecretCipherTest` | Rotação: lê com a chave antiga e recifra com a nova |
| `ArchitectureTest` | `shared` também independente de `privacy` |

## Remoção do WhatsApp (dezembro de 2026): 198 testes

| Classe | O que comprova |
|---|---|
| `CustomerIntegrationTest` | E-mail único por barbearia (cadastro e edição, sem diferença de maiúsculas), telefone repetido permitido, mesmo e-mail em outra barbearia |
| `PublicBookingIntegrationTest` | O e-mail identifica o cliente na reserva online: mesmo e-mail com outro telefone reaproveita o cadastro sem trocar nome nem telefone; mesmo telefone com outro e-mail cria outro cliente; limite de 3 agendamentos em aberto e de 5 tentativas por hora contados por e-mail |
| `NotificationIntegrationTest` | Histórico sem campos de entrega do WhatsApp |
| `RouteInventoryTest` | Rotas do WhatsApp e do webhook fora do inventário |
| `PrivacyIntegrationTest` (4) | Sem o teste do "SAIR" pelo WhatsApp; a anonimização e a limpeza por prazo seguem cobertas |
| `ProductionReadinessTest` | Só o aviso de SMTP de testes (sem chave de credenciais nem segredos da Meta) |

## Validação ponta a ponta

A cada fase, o fluxo principal também é exercitado contra a stack em containers (`docker compose --profile app up`), passando pelo proxy do Next.js: cadastro, sessão, CSRF, edição, recuperação de senha via Mailpit e logout. Na Fase 2: logo por multipart pelo proxy, barbeiros, jornadas, folgas, serviços, convites recebidos no Mailpit e aceitos, permissões de gerente e barbeiro, isolamento entre duas barbearias e carregamento de todas as páginas. Na Fase 3: clientes, agenda da equipe, conflito e remarcação, página pública com reserva sem conta, consulta/cancelamento pelo link em outro navegador, aprovação manual, reservas simultâneas, barbeiro convidado restrito aos próprios agendamentos e isolamento entre barbearias. Na Fase 4 (Graph API simulada em Node no host, backend apontando para ela só durante o teste): configuração assistida, token errado, token cifrado, envio real pelo processo agendado com acentos, webhooks assinados pelo proxy do Next.js, remarcação, cancelamento com falha temporária e 2ª tentativa, lembrete criado pelo processo periódico, agendamento online, permissões, isolamento, páginas, desconexão e ausência do token nos logs. Na Fase 5: indicadores com dados reais criados pela API (incluindo reajuste de preço depois da marcação), download dos três CSVs pelo proxy do Next.js (cabeçalhos, BOM e acentos), auditoria, liberação do faturamento ao gerente, barbeiro 403, isolamento e páginas. Na Fase 6 (70 verificações): painel restrito, visão geral, busca, planos (código repetido, padrão não desativável), barbearia criada pela plataforma com link de boas-vindas lido no Mailpit, limites de barbeiro e de acessos, troca de plano liberando o limite, observações ocultas ao proprietário, edição de dados, bloqueio (sessão 401, login 403, página pública 404) e reativação, auditoria, páginas e ausência do token nos logs.

Na Fase 7 (49 verificações, além de repetir os roteiros das Fases 2 a 6: 51, 49, 52, 50 e 70 verificações, todas OK): headers de segurança e CSP, cookies, actuator não exposto, páginas legais, pedido de exclusão pelo link (repetido, token inválido), permissão (gerente 403) e isolamento entre barbearias, bloqueio com horário em aberto, anonimização (cadastro, observação, link, auditoria sem dado pessoal, valor mantido no histórico), "SAIR" pelo WhatsApp com webhook assinado (texto não gravado), limite geral (429 com `Retry-After` em uma rajada de 700 requisições), páginas e ausência de token nos logs. A recusa de pedidos e a rotação da chave são cobertas pelos testes automatizados. Também:

- **Navegador (Edge headless):** login e as 14 páginas principais em desktop e celular, sem erro de console nem violação da CSP e sem rolagem horizontal; fluxo completo de pedido de exclusão pelo link até o cartão do proprietário.
- **Backup e restauração:** backup da base local, alteração de um dado, restauração com o backend parado; contagens iguais, dado alterado revertido, RLS e privilégios do usuário de runtime corretos e aplicação funcionando.

Notificações por e-mail (dezembro de 2026, 19 verificações, backend apontando para o Mailpit só durante o teste): reserva pública sem e-mail e com e-mail inválido recusadas (400), reserva com e-mail em maiúsculas, confirmação recebida no Mailpit pelo processo agendado (assunto com acentos, primeiro nome, serviço, data, horário, profissional e telefone da barbearia), histórico com `SENT`, cancelamento pela equipe com e-mail e link para marcar de novo, isolamento do histórico entre barbearias, 401 sem sessão e páginas. Nos testes automatizados, o `RecordingEmailSender` substitui o SMTP e simula falhas temporárias e definitivas por destinatário.
