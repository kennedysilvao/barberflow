# Guia de configuração do WhatsApp

> **Fora de uso para avisos desde dezembro de 2026.** Confirmação, remarcação, cancelamento e lembretes vão aos clientes **por e-mail** (ver [architecture.md](architecture.md#notificações-por-e-mail-outbox)). As preferências e o histórico de envios ficam em **Notificações**. A integração com a Meta (conexão, modelos, webhooks e descadastro por "SAIR") continua no código para uma eventual volta do canal, mas a fila não envia mais por ela. Este guia descreve como a integração funcionava.

O BarberFlow envia mensagens automáticas pela **WhatsApp Business Platform (Cloud API) da Meta**, a API oficial. Ele não usa WhatsApp Web, QR Code nem bibliotecas não oficiais.

> Os nomes de menus da Meta mudam com frequência. Na dúvida, siga a documentação oficial da Cloud API (developers.facebook.com/docs/whatsapp/cloud-api).

## Visão geral

| Quem | O quê | Onde |
|---|---|---|
| Plataforma (uma vez) | App da Meta, App Secret, token de verificação e URL do webhook | Variáveis de ambiente do servidor |
| Plataforma, com a barbearia | Phone Number ID, WABA ID e access token da barbearia | BarberFlow: **WhatsApp (plataforma)**, perfil SUPER_ADMIN |
| Proprietário da barbearia | Modelos aprovados, mensagens ativas e antecedência dos lembretes | BarberFlow: **WhatsApp** |

Cada barbearia tem o próprio número e as próprias credenciais. O access token é guardado **criptografado** (AES-256-GCM) e nunca volta para a tela, para os logs ou para as respostas da API.

## 1. Configuração da plataforma (servidor)

1. Em developers.facebook.com, crie um app do tipo **Business** e adicione o produto **WhatsApp**.
2. Em **Configurações do app > Básico**, copie o **App Secret** para a variável `META_APP_SECRET`.
3. Invente um texto longo e aleatório para `META_WEBHOOK_VERIFY_TOKEN` (ex.: `openssl rand -hex 24`).
4. Gere a chave de criptografia das credenciais com `openssl rand -base64 32` e guarde-a em `APP_CREDENTIALS_KEY`.
   - **Guarde a chave em um cofre de segredos.**
   - Se ela se perder ou for trocada, os tokens gravados deixam de abrir. A integração de cada barbearia precisa então ser salva de novo.
5. Em **WhatsApp > Configuração**, cadastre o webhook:
   - **URL de callback:** `https://SEU-DOMINIO/api/webhooks/whatsapp`. Precisa ser HTTPS público; o proxy do Next.js repassa ao backend.
   - **Token de verificação:** o mesmo valor de `META_WEBHOOK_VERIFY_TOKEN`.
   - Assine o campo **messages**.
6. Opcional: `META_GRAPH_API_VERSION` (padrão `v23.0`). Mantenha uma versão vigente da Graph API.

Sem `META_APP_SECRET`, o envio funciona, mas o webhook responde 503: os status "entregue" e "lida" não chegam ao BarberFlow.

## 2. Conectar uma barbearia (configuração assistida)

Pré-requisitos da barbearia na Meta:
- uma conta do WhatsApp Business (WABA) no Gerenciador de Negócios;
- um número exclusivo, que não esteja em uso no aplicativo WhatsApp;
- forma de pagamento cadastrada. A Meta cobra pelas mensagens de modelo conforme a tabela de preços dela.

Passos:

1. No **WhatsApp > Configuração da API** do app, anote o **Phone Number ID** e o **WhatsApp Business Account ID**.
2. Em **Configurações do negócio > Usuários do sistema**, crie um usuário do sistema.
   - Atribua a ele o app e a conta do WhatsApp.
   - Gere um token com as permissões `whatsapp_business_messaging` e `whatsapp_business_management`.
   - Tokens de usuário do sistema podem ser gerados sem expiração. O token temporário da tela de testes expira em horas e não serve para produção.
3. No BarberFlow, entre como SUPER_ADMIN e abra **WhatsApp (plataforma)**.
4. Escolha a barbearia, informe os três dados e clique em **Salvar e validar na Meta**. O BarberFlow confere:
   - se o token acessa o número;
   - se o número pertence à conta (WABA) informada;
   - quais modelos configurados existem e se estão aprovados.
5. Com o status **Conectado**, as mensagens começam a sair.
   - Para trocar o token depois, preencha apenas o campo do token.
   - Para corrigir só os IDs, deixe o token em branco.

**Desconectar** apaga o token e os IDs. O histórico de mensagens é mantido.

## 3. Modelos de mensagem (proprietário)

O WhatsApp só permite **iniciar** uma conversa com um **modelo aprovado** pela Meta. Texto livre só é permitido até 24 h depois da última mensagem do cliente (janela de atendimento). O BarberFlow envia **somente modelos**, que valem a qualquer momento.

Crie quatro modelos no **WhatsApp Manager**, categoria **Utilidade**, idioma **Português (BR)**, com **exatamente estas 6 variáveis no corpo, nesta ordem**:

| Variável | Conteúdo |
|---|---|
| `{{1}}` | Primeiro nome do cliente |
| `{{2}}` | Nome da barbearia |
| `{{3}}` | Serviço |
| `{{4}}` | Data (dd/mm/aaaa) |
| `{{5}}` | Horário (hh:mm) |
| `{{6}}` | Profissional |

Nomes sugeridos (padrão no BarberFlow) e exemplos de texto:

| Finalidade | Nome padrão | Exemplo de corpo |
|---|---|---|
| Confirmação | `appointment_confirmation` | Olá, {{1}}! Seu horário na {{2}} está confirmado: {{3}} em {{4}} às {{5}} com {{6}}. |
| Lembrete | `appointment_reminder` | Olá, {{1}}! Lembrete do seu horário na {{2}}: {{3}} em {{4}} às {{5}} com {{6}}. |
| Cancelamento | `appointment_cancelled` | Olá, {{1}}. Seu horário na {{2}} ({{3}} em {{4}} às {{5}} com {{6}}) foi cancelado. |
| Remarcação | `appointment_rescheduled` | Olá, {{1}}! Seu horário na {{2}} mudou: {{3}} em {{4}} às {{5}} com {{6}}. |

Se usar outros nomes, informe-os em **WhatsApp > Modelos de mensagem** e clique em **Verificar na Meta**. Um modelo "Não encontrado" ou "Rejeitado" faz os envios daquele tipo falharem; a falha aparece no histórico.

## 4. Quando cada mensagem é enviada

| Mensagem | Quando | Observações |
|---|---|---|
| Confirmação | Agendamento confirmado: na hora, ou quando a barbearia aprova um pendente | Pendentes não recebem mensagem até a aprovação |
| Remarcação | Data, horário ou profissional alterados | Uma confirmação ainda não enviada para o horário antigo é descartada |
| Cancelamento | Cancelado pela barbearia ou pelo cliente | |
| Lembretes | 1º e 2º lembretes, cada um ativável, de 1 a 168 h antes (padrão 24 h e 2 h) | Só para confirmados. Não sai se o horário foi marcado depois do momento do lembrete |

Regras comuns:
- só para clientes que **autorizaram** receber mensagens pelo WhatsApp;
- só se a mensagem estiver ativa e o WhatsApp da barbearia estiver validado.

Tudo é conferido de novo no momento do envio. Se o agendamento foi cancelado ou remarcado, ou se o cliente retirou a autorização, a mensagem antiga é descartada e aparece no histórico como "Não enviada".

## 5. Falhas e limites

- **Falha temporária** (Meta indisponível, limite de envio, rede): até 5 tentativas, com espera de 1 min, 5 min, 15 min e 1 h.
- **Erro definitivo** (modelo inexistente, parâmetro inválido, número inválido): não há nova tentativa.
- **Token recusado:**
  - a integração fica "Com problema" e os envios ficam em espera, sem gastar tentativas;
  - depois que a plataforma valida de novo, a fila continua;
  - o que perdeu o sentido (horário já passado) é descartado.
- **Ritmo:** até 20 mensagens a cada 5 s por instância (`app.notifications.batch-size`), bem abaixo do limite da Cloud API.
- **Consulta:** o proprietário acompanha os envios em **WhatsApp > Histórico de envios**. A plataforma vê as falhas dos últimos 7 dias por barbearia.

## 6. Testes sem conta real

A suíte de testes usa uma Graph API simulada (`MetaStub`) e nunca fala com a Meta. Para validar ponta a ponta localmente sem credenciais reais, aponte `META_GRAPH_BASE_URL` para um simulador. Nunca faça isso em produção.

## 7. Embedded Signup (futuro)

O fluxo de cadastro autônomo da Meta (Embedded Signup) entrega os mesmos três dados: Phone Number ID, WABA ID e token. A integração já prevê:
- a coluna `onboarding_method` (`MANUAL`, `EMBEDDED_SIGNUP`);
- as operações `configure` → `validate` do `WhatsAppConnector`, que o novo fluxo poderá reutilizar.

Falta a tela com o SDK da Meta e a troca do código pelo token, que exigem um app aprovado na Meta.
