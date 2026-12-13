# Segurança e proteção de dados (LGPD)

Este documento registra as medidas **implementadas** e as **pendentes**, por fase.

## Implementado (Fase 1)

| Área | Medida |
|---|---|
| Senhas | Argon2id (Spring Security `defaultsForSpringSecurity_v5_8`). Política: 8–128 caracteres, com letras e números, diferente do e-mail |
| Sessão | Server-side (Spring Session JDBC). Cookie `HttpOnly`, `SameSite=Lax`, `Secure` em produção. Expira após 8 h de inatividade. ID trocado no login |
| CSRF | Double-submit cookie (`XSRF-TOKEN` + `X-XSRF-TOKEN`) em todas as requisições que alteram estado, inclusive login |
| Força bruta | Limite de falhas por e-mail (5/15 min, idêntico para e-mails existentes ou não) e por IP (30/15 min). Bloqueio da conta no banco após 10 falhas consecutivas. Verificação de hash "falso" para e-mails inexistentes (tempo de resposta uniforme) |
| Enumeração | Login e recuperação de senha respondem igual exista ou não a conta |
| Recuperação de senha | Token de 256 bits, uso único, 30 min. Apenas o hash SHA-256 é guardado. Limite de 3 pedidos/h por e-mail. Encerra todas as sessões após a redefinição |
| Autorização | RBAC por permissão (`@PreAuthorize`). Perfil relido a cada requisição. Barbearia ou vínculo bloqueado encerra a sessão |
| Isolamento | Hibernate `@TenantId` + PostgreSQL RLS + regras ArchUnit (ver [architecture.md](architecture.md)) |
| SQL Injection | JPA/JPQL parametrizado. SQL nativo proibido nos repositórios (teste de arquitetura) |
| XSS | React escapa a saída por padrão. API só responde JSON. Headers `X-Content-Type-Options`, `X-Frame-Options: DENY`, `frame-ancestors 'none'` |
| Erros | Mensagens genéricas ao cliente. Sem stack trace nas respostas |
| Logs | `requestId`, `userId` e `tenantId` no MDC. Sem e-mail, senha ou token nos logs (`AuthenticatedUser.toString` mascarado). JSON estruturado (ECS) no perfil `prod` |
| Auditoria | `audit_logs`: cadastro de barbearia, login, troca/redefinição de senha, alteração de dados da barbearia |
| Banco | Usuário de runtime sem privilégios de dono nem `BYPASSRLS` |

## Implementado (Fase 2)

| Área | Medida |
|---|---|
| Upload de imagens | Limite de 5 MB por arquivo (413 acima disso). Tipo identificado pela **assinatura do arquivo**, não pela extensão ou pelo `Content-Type` enviado: só PNG e JPEG. Dimensões lidas antes de decodificar (até 8000 px e 40 megapixels, contra "bombas" de descompressão). A imagem é redimensionada e **re-codificada**: metadados EXIF (inclusive GPS) e conteúdo anexado ao arquivo são descartados |
| Entrega de imagens | Só para membros da barbearia dona (404 para as demais). `Content-Security-Policy: default-src 'none'; sandbox` e `nosniff` |
| Convites | Token de 256 bits, uso único, 7 dias, só o hash SHA-256 no banco. O convidado define a própria senha (mesma política) e aceita os termos. Reenvio invalida o link anterior |
| Permissões | O proprietário não pode ser alterado nem desativado pela equipe. Desativar um membro encerra a sessão dele na próxima requisição |
| Integridade entre barbearias | FKs compostas impedem, no banco, ligar barbeiro, serviço, foto ou convite de outra barbearia. Cada endpoint novo tem teste cross-tenant (404/422) |
| Auditoria | Cadastro e alteração de barbeiros, serviços, jornadas, folgas, convites, perfis da equipe, logo e configurações |

## Implementado (Fase 3)

| Área | Medida |
|---|---|
| Rotas públicas | Barbearia identificada pelo slug **no servidor**. Limites por IP (navegação 300/5 min, consultas por token 30/10 min, reservas 10/h) e por telefone (5 reservas/h). Até 3 agendamentos online em aberto por cliente |
| Link de gestão do cliente | Token de 256 bits; só o hash SHA-256 no banco; exibido uma única vez; trafega no fragmento da URL e no corpo de POST, nunca na query string |
| Minimização | A página pública não expõe telefone de barbeiros nem imagens fora do logo e fotos de barbeiros ativos. Agendar online não sobrescreve o nome de um cliente já cadastrado (evita alterar dados de terceiros sabendo só o telefone) |
| Consentimento de WhatsApp | Caixa opcional e desmarcada. Registra data e origem. Uma reserva sem a caixa marcada **não** revoga um consentimento anterior |
| Permissões | `CUSTOMERS_VIEW` removida. O barbeiro vê só os próprios agendamentos, com nome, telefone e observações do cliente necessários ao atendimento; não acessa a lista de clientes nem cria agendamentos |
| Integridade | Conflito de horário impedido no banco (*exclusion constraint*); FKs compostas para cliente, barbeiro e serviço; testes cross-tenant para todos os endpoints novos |
| Auditoria | Cadastro e alteração de clientes; histórico próprio de cada agendamento (quem criou, remarcou, mudou status ou cancelou, e motivo) |

## Implementado (Fase 4)

| Área | Medida |
|---|---|
| Credenciais da Meta | Access token criptografado com AES-256-GCM (chave `APP_CREDENTIALS_KEY` fora do banco; ID da barbearia como dado autenticado). Somente escrita: nenhuma resposta, log ou auditoria contém o token. Enviado à Meta só no header `Authorization`, nunca na URL. Desconectar apaga token e IDs |
| Quem configura | Somente SUPER_ADMIN grava credenciais. O proprietário (`WHATSAPP_MANAGE`) configura modelos e mensagens. Gerente e barbeiro não acessam |
| Webhooks | Assinatura `X-Hub-Signature-256` (HMAC-SHA256 do corpo bruto com o App Secret), comparação em tempo constante; 401 sem assinatura válida; limite de 512 KB; desafio de verificação aceito só com o token configurado e devolvido só se for alfanumérico. A barbearia vem do `phone_number_id` cadastrado. Sem CSRF (não há cookie), protegido pela assinatura |
| Consentimento | Mensagens só para clientes com autorização registrada, conferida ao entrar na fila e de novo no envio. Retirar a autorização no cadastro do cliente bloqueia os envios pendentes |
| Minimização | Não são guardados o texto das mensagens nem o conteúdo recebido. `whatsapp_messages` não guarda telefone. Parâmetros usam só o primeiro nome do cliente |
| Regras da Meta | Somente modelos aprovados (permitidos fora da janela de 24 h). Erros de limite são tratados com nova tentativa e espera crescente; tentativas limitadas |
| Auditoria | Configuração, validação e desconexão do WhatsApp; alteração de modelos e de preferências |

## Implementado (Fase 5)

| Área | Medida |
|---|---|
| Faturamento | Nova permissão `REVENUE_VIEW`. O gerente só a recebe com `manager_can_view_revenue`. Sem ela, a API devolve os valores como `null` e o CSV omite a coluna; não é apenas a tela que os esconde |
| Relatórios | Somente `DASHBOARD_VIEW` (proprietário e gerente). Sem cache (`Cache-Control: no-store`). Exportação auditada com tipo, período e quantidade de linhas. Proteção contra CSV injection (célula que começa com `= + - @` ganha apóstrofo) |
| Dados pessoais | O CSV de agendamentos traz apenas o nome do cliente, sem telefone, e-mail ou observações |
| Isolamento | Agregação sobre consulta filtrada por tenant e RLS. Teste comprova que outra barbearia no mesmo período não entra nos números |

## Implementado (Fase 6)

| Área | Medida |
|---|---|
| Acesso | `/api/admin/**` só para SUPER_ADMIN, verificado no backend (`@PreAuthorize`). O SUPER_ADMIN continua sem acesso às rotas de dados de uma barbearia |
| Bloqueio | Efeito imediato: a sessão é revalidada a cada requisição, então quem está logado cai na hora. Login responde 403, página pública e link de gestão do cliente respondem 404 e mensagens pendentes são descartadas. Corrigida uma falha anterior: o link de gestão do cliente continuava funcionando com a barbearia bloqueada |
| Senhas | A plataforma nunca define nem vê senhas. Proprietário criado pelo painel e o primeiro SUPER_ADMIN recebem link de uso único (72 h) para definir a própria senha. O bootstrap não aceita senha em variável de ambiente e nunca promove conta existente |
| Dados internos | Motivo do bloqueio e observações da assinatura aparecem só para o SUPER_ADMIN; `/api/plan` do proprietário não os inclui |
| Auditoria | Criação, edição, bloqueio, reativação, troca de assinatura, reenvio de acesso e bootstrap ficam em `audit_logs`, com o administrador como autor |
| Busca | Curingas do `LIKE` removidos do termo; JPQL parametrizado |

## Pendências conhecidas

| Item | Fase | Observação |
|---|---|---|
| **X-Forwarded-For confiável** | 7 (deploy) | O proxy do Next.js repassa o IP do cliente ao backend, mas mantém um `X-Forwarded-For` enviado pelo próprio cliente. Em produção, o proxy reverso/load balancer **deve sobrescrever** esse header com o IP real (ver [deployment.md](deployment.md)). Sem isso, o limite por IP pode ser contornado. Os limites por e-mail e o bloqueio da conta não são afetados |
| Limites em memória | 7 | O rate limiting vale por instância. Com várias instâncias, usar o backend distribuído do Bucket4j |
| Rate limiting geral da API autenticada | 7 | Rotas públicas já limitadas (Fase 3) |
| Rotação da chave de credenciais | 7 | Hoje trocar `APP_CREDENTIALS_KEY` exige reconfigurar as integrações. Prever versão de chave e recriptografia |
| Retenção do histórico de mensagens e das conversas | 7 | Definir prazo e limpeza automática |
| Retenção de dados, solicitação de exclusão (`data_deletion_requests`), revogação de consentimento pelo próprio cliente (ex.: responder "SAIR") | 7 | A equipe já pode retirar o consentimento no cadastro, o que bloqueia envios pendentes |
| Content-Security-Policy completa no frontend | 7 | |
| Termos de uso e política de privacidade (textos jurídicos) | 7 | Hoje o aceite é registrado no cadastro, mas os textos ainda não existem |

## Dados pessoais tratados (até agora)

| Dado | Finalidade | Base legal sugerida |
|---|---|---|
| Nome, e-mail e senha (hash) de usuários das barbearias | Acesso ao sistema | Execução de contrato |
| Nome, telefone e foto de barbeiros | Gestão da equipe e futura agenda | Execução de contrato / legítimo interesse |
| E-mail de pessoas convidadas | Envio do convite | Procedimentos preliminares a contrato |
| Dados cadastrais da barbearia (podem incluir dados do titular, se MEI) | Prestação do serviço | Execução de contrato |
| Nome, telefone, e-mail, nascimento e observações de clientes | Agendamento e atendimento | Execução de contrato / procedimentos preliminares |
| Consentimento de WhatsApp (data e origem) | Comprovar o consentimento para mensagens | Consentimento |
| Histórico de agendamentos | Agenda e histórico do cliente | Execução de contrato / legítimo interesse |
| Mensagens enviadas pelo WhatsApp (tipo, modelo, status de entrega; sem texto nem telefone) | Comprovar e acompanhar os avisos | Consentimento |
| Nome do cliente no relatório CSV exportado pela equipe | Gestão da barbearia (arquivo fica sob responsabilidade de quem exporta) | Legítimo interesse |
| Telefone e horário da última mensagem recebida do cliente (sem conteúdo) | Regra da janela de atendimento da Meta | Legítimo interesse |
| Nome, telefone e dados do agendamento enviados à Meta no momento do envio | Entrega da mensagem (Meta como operadora) | Consentimento |
| IP e telefone (somente em memória, para limites) | Proteção contra abuso | Legítimo interesse |
| ID do usuário em logs de auditoria | Segurança e responsabilização | Legítimo interesse / obrigação legal |

> A definição final das bases legais e da política de retenção deve ser validada por um profissional jurídico antes do lançamento.
