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

## Implementado (Fase 7)

| Área | Medida |
|---|---|
| Direitos do titular | O cliente pede a exclusão pelo link do agendamento, sem login (10 pedidos/h por IP; repetir não duplica). O proprietário (`CUSTOMER_DATA_ERASE`) atende ou recusa com motivo. A tela informa o prazo de 15 dias. Pedidos, conclusão e recusa ficam na auditoria, sem o dado removido |
| Anonimização | Remove nome, telefone, e-mail, nascimento, observações, autorização de WhatsApp, observações e motivos do cliente nos agendamentos, token do link de gestão e a conversa do WhatsApp. Uma *check constraint* impede dado pessoal em cliente anonimizado. Só é permitida sem agendamento em aberto no futuro |
| Descadastro | Responder "SAIR" (ou PARAR, STOP, DESCADASTRAR...) no WhatsApp retira a autorização e cancela os envios pendentes. O texto recebido é lido só em memória. A página de agendamento informa essa opção |
| Retenção | Limpeza diária automática (ver tabela abaixo). Pode ser desligada com `APP_RETENTION_ENABLED=false` (ex.: durante uma investigação) |
| Limite geral da API | 600 requisições/min por usuário autenticado; acima disso 429 com `Retry-After`. Comprovado na cadeia real de filtros |
| Chave de credenciais | Rotação sem reconfigurar integrações: a chave antiga em `APP_CREDENTIALS_KEY_PREVIOUS`, a nova em `APP_CREDENTIALS_KEY`; na inicialização os tokens são recifrados. Token que não abre com nenhuma das duas gera alerta (sem o token) |
| CSP | `Content-Security-Policy` em todas as páginas (ver decisão em [architecture.md](architecture.md)), além de `X-Frame-Options`, `nosniff`, `Referrer-Policy` e `Permissions-Policy` |
| Produção | No perfil `prod`, o backend **não sobe** com cookie sem `Secure` ou com `APP_FRONTEND_URL` sem HTTPS, e avisa no log se faltar SMTP real, chave de credenciais ou segredos da Meta. Cookie `XSRF-TOKEN` também `Secure`. Desligamento gracioso (termina as requisições em andamento) |
| Borda | Caddy com HTTPS automático, HSTS, `/actuator` bloqueado, header `Server` removido e `X-Forwarded-For` sobrescrito com o IP real (resolve a pendência das fases anteriores). Só o Caddy publica portas |
| Backups | `pg_dump` diário validado, arquivo com permissão 600, retenção de 14 dias. Restauração exige `--confirmar` e reaplica os privilégios do usuário de runtime |
| Revisão multi-tenant | Teste que lista **todas** as 99 rotas e exige que cada uma seja pública, só da plataforma, só da própria sessão ou coberta por um teste cross-tenant nomeado. Rota nova sem classificação quebra o build. Todas as rotas não públicas respondem 401 sem sessão, e as de plataforma 403 para o proprietário |
| Dependências | `npm audit`: 0 vulnerabilidades |

### Prazos de retenção

| Dado | Prazo | Depois disso |
|---|---|---|
| Registro de mensagens do WhatsApp (tipo, status, sem texto) | 365 dias | Apagado |
| Conversa (telefone e horário da última mensagem recebida) | 30 dias sem mensagem nova | Apagada |
| Fila de envios já concluída, descartada ou com falha | 90 dias | Apagada |
| Links de redefinição de senha e convites vencidos ou usados | 30 dias após vencerem | Apagados |
| Auditoria e pedidos de exclusão já resolvidos | 5 anos | Apagados |
| Clientes, agendamentos e dados da barbearia | Enquanto a barbearia usar o serviço | A barbearia exclui um cliente quando pedido; encerramento da conta segue o contrato |
| Backups | 14 dias (padrão do script) | Removidos pelo próprio script |

Os prazos ficam em `application.yml` (`app.privacy`) e precisam ser confirmados pela assessoria jurídica.

## Notificações por e-mail (dezembro de 2026)

Os avisos aos clientes (confirmação, remarcação, cancelamento e lembretes) passaram do WhatsApp para o e-mail. As regras de consentimento e de descadastro do WhatsApp (Fases 4 e 7) continuam no código, mas não se aplicam aos e-mails.

| Área | Medida |
|---|---|
| Para onde vai | O e-mail informado na página pública fica no agendamento (`contact_email`). Quem agenda com o telefone de um cliente existente **não** troca o e-mail do cadastro, para não desviar os avisos dos outros agendamentos. O cadastro só recebe o e-mail se ainda não tinha um |
| Conteúdo | Primeiro nome, barbearia, serviço, data, horário, profissional, endereço e telefone da barbearia. Sem token de gestão nem dados de outros clientes. O texto não é guardado. Assunto e campos sem quebras de linha (sem injeção de cabeçalho) |
| Logs | Falhas de envio registram só a barbearia, o ID da notificação e se a falha é definitiva; nunca o destinatário nem o corpo |
| Validação | E-mail obrigatório e validado (`@Email`, até 254) na reserva online; gravado em minúsculas |
| Base legal | Avisos sobre o próprio agendamento: execução de contrato / procedimentos preliminares. Não exige caixa de consentimento. Os e-mails não podem ser usados para publicidade (termos de uso) |
| Anonimização | Apaga também o `contact_email` dos agendamentos do cliente |
| Permissão | `NOTIFICATIONS_MANAGE`, só o proprietário |

## Pendências conhecidas

| Item | Observação |
|---|---|
| Limites em memória | O rate limiting vale por instância. Antes de rodar mais de uma instância do backend, usar o backend distribuído do Bucket4j (PostgreSQL ou Redis) |
| Textos jurídicos | /privacidade e /termos são **modelos**: preencher razão social, CNPJ, endereço e contato do encarregado, e revisar com assessoria jurídica antes do uso comercial |
| Link de gestão nos e-mails | O link de gestão é exibido ao cliente só na hora da reserva; o token fica só em hash. Para incluí-lo nos e-mails seria preciso guardá-lo cifrado ou gerar um novo no envio |
| Descadastro dos e-mails | Não há link de descadastro: o cliente pede à barbearia, que apaga o e-mail do cadastro (o `contact_email` de um agendamento online continua valendo para aquele agendamento) |
| Pedido de exclusão sem agendamento online | Clientes cadastrados só pela equipe pedem a exclusão à barbearia, que a executa pela ficha do cliente |
| Base legal e prazos | Confirmar com assessoria jurídica (ver tabela abaixo) |

## Dados pessoais tratados

| Dado | Finalidade | Base legal sugerida |
|---|---|---|
| Nome, e-mail e senha (hash) de usuários das barbearias | Acesso ao sistema | Execução de contrato |
| Nome, telefone e foto de barbeiros | Gestão da equipe e futura agenda | Execução de contrato / legítimo interesse |
| E-mail de pessoas convidadas | Envio do convite | Procedimentos preliminares a contrato |
| Dados cadastrais da barbearia (podem incluir dados do titular, se MEI) | Prestação do serviço | Execução de contrato |
| Nome, telefone, e-mail, nascimento e observações de clientes | Agendamento e atendimento | Execução de contrato / procedimentos preliminares |
| E-mail informado na reserva online e e-mails de aviso (enviados ao provedor de SMTP; texto não guardado) | Avisos sobre o próprio agendamento | Execução de contrato / procedimentos preliminares |
| Consentimento de WhatsApp (data e origem) | Comprovar o consentimento para mensagens | Consentimento |
| Histórico de agendamentos | Agenda e histórico do cliente | Execução de contrato / legítimo interesse |
| Mensagens enviadas pelo WhatsApp (tipo, modelo, status de entrega; sem texto nem telefone) | Comprovar e acompanhar os avisos | Consentimento |
| Nome do cliente no relatório CSV exportado pela equipe | Gestão da barbearia (arquivo fica sob responsabilidade de quem exporta) | Legítimo interesse |
| Telefone e horário da última mensagem recebida do cliente (sem conteúdo) | Regra da janela de atendimento da Meta | Legítimo interesse |
| Nome, telefone e dados do agendamento enviados à Meta no momento do envio | Entrega da mensagem (Meta como operadora) | Consentimento |
| IP e telefone (somente em memória, para limites) | Proteção contra abuso | Legítimo interesse |
| ID do usuário em logs de auditoria | Segurança e responsabilização | Legítimo interesse / obrigação legal |
| Pedidos de exclusão (cliente, origem, datas, situação e motivo da recusa) | Comprovar o atendimento dos direitos do titular | Obrigação legal |

> A definição final das bases legais e da política de retenção deve ser validada por um profissional jurídico antes do lançamento.
