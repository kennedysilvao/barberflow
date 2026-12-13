import type { Metadata } from "next";
import { LegalPage } from "@/components/legal/legal-page";

export const metadata: Metadata = { title: "Política de privacidade" };

export default function PrivacyPage() {
  return (
    <LegalPage title="Política de privacidade" updated="12/12/2026">
      <section>
        <h2>1. Quem somos e papéis no tratamento</h2>
        <p>
          O BarberFlow é um sistema de gestão e agendamento para barbearias, operado por [razão social], CNPJ [número],
          com sede em [endereço] (&quot;BarberFlow&quot;).
        </p>
        <ul>
          <li>Para os dados de <strong>clientes de uma barbearia</strong>, a barbearia é a controladora e o BarberFlow atua como operador, tratando os dados conforme as instruções dela.</li>
          <li>Para os dados de <strong>usuários das barbearias</strong> (proprietários, gerentes e barbeiros), o BarberFlow é o controlador.</li>
        </ul>
      </section>
      <section>
        <h2>2. Dados tratados e finalidades</h2>
        <ul>
          <li><strong>Clientes:</strong> nome, telefone e, quando informados pela barbearia, e-mail, data de nascimento e observações; histórico de agendamentos. Finalidade: agendar, atender e manter o histórico do cliente na barbearia.</li>
          <li><strong>Autorização de WhatsApp:</strong> se o cliente autorizou mensagens, a data e a origem da autorização. Finalidade: enviar confirmações, lembretes, cancelamentos e remarcações.</li>
          <li><strong>Mensagens de WhatsApp:</strong> tipo, modelo e situação de entrega. O texto das mensagens não é guardado. O horário da última mensagem recebida do cliente é guardado para cumprir as regras da Meta.</li>
          <li><strong>Usuários das barbearias:</strong> nome, e-mail, senha (somente em formato cifrado e irreversível) e registros de acesso. Finalidade: acesso seguro ao sistema.</li>
          <li><strong>Segurança:</strong> endereço IP e telefone, usados por pouco tempo e somente em memória para limitar tentativas abusivas; registro de ações administrativas.</li>
        </ul>
      </section>
      <section>
        <h2>3. Bases legais</h2>
        <p>
          Execução de contrato ou procedimentos preliminares (agendamento e atendimento), consentimento (mensagens pelo
          WhatsApp), legítimo interesse (segurança e prevenção de fraudes) e cumprimento de obrigação legal, conforme o caso.
          [Validar com assessoria jurídica.]
        </p>
      </section>
      <section>
        <h2>4. Compartilhamento</h2>
        <ul>
          <li><strong>Meta (WhatsApp):</strong> nome, telefone e dados do agendamento, no momento do envio, somente para quem autorizou mensagens.</li>
          <li><strong>Provedor de e-mail:</strong> e-mail e nome de usuários das barbearias, para convites e redefinição de senha.</li>
          <li><strong>Hospedagem:</strong> [provedor e país], onde os dados ficam armazenados.</li>
        </ul>
        <p>Os dados não são vendidos nem usados para publicidade.</p>
      </section>
      <section>
        <h2>5. Por quanto tempo guardamos</h2>
        <ul>
          <li>Cadastro e histórico de clientes: enquanto a barbearia usar o BarberFlow ou até a exclusão a pedido do titular.</li>
          <li>Registros de mensagens do WhatsApp: 12 meses. Horário da última mensagem recebida: 30 dias.</li>
          <li>Fila de envios já processados: 90 dias. Links de senha e convites vencidos: 30 dias.</li>
          <li>Registros de auditoria e de pedidos de exclusão: 5 anos.</li>
        </ul>
      </section>
      <section>
        <h2>6. Seus direitos</h2>
        <p>
          Você pode pedir confirmação, acesso, correção, exclusão e informações sobre o compartilhamento dos seus dados, e
          retirar a autorização de mensagens a qualquer momento.
        </p>
        <ul>
          <li><strong>Clientes:</strong> responda <strong>SAIR</strong> a qualquer mensagem da barbearia no WhatsApp para parar de recebê-las; use o link do seu agendamento para pedir a exclusão dos dados; ou fale com a barbearia.</li>
          <li><strong>Usuários e demais pedidos:</strong> escreva para o encarregado de dados, [nome], pelo e-mail [e-mail do encarregado].</li>
        </ul>
        <p>Os pedidos são respondidos em até 15 dias. Alguns dados podem ser mantidos quando a lei exigir.</p>
      </section>
      <section>
        <h2>7. Segurança</h2>
        <p>
          Isolamento dos dados de cada barbearia no banco de dados, senhas cifradas com Argon2id, credenciais de integração
          criptografadas, conexões HTTPS, limites contra tentativas abusivas e registro das ações administrativas.
        </p>
      </section>
      <section>
        <h2>8. Cookies</h2>
        <p>
          Usamos apenas cookies necessários ao funcionamento: o de sessão (mantém você conectado) e o de proteção contra
          falsificação de requisições. Não usamos cookies de publicidade nem de análise.
        </p>
      </section>
      <section>
        <h2>9. Alterações</h2>
        <p>Esta política pode mudar. A data da última atualização fica no topo da página.</p>
      </section>
    </LegalPage>
  );
}
