import type { Metadata } from "next";
import Link from "next/link";
import { LegalPage } from "@/components/legal/legal-page";

export const metadata: Metadata = { title: "Termos de uso" };

export default function TermsPage() {
  return (
    <LegalPage title="Termos de uso" updated="12/12/2026">
      <section>
        <h2>1. O serviço</h2>
        <p>
          O BarberFlow, operado por [razão social], CNPJ [número], oferece às barbearias um sistema online de agenda,
          cadastro de clientes, equipe, serviços, indicadores e envio de avisos pelo WhatsApp (integração oficial da Meta).
        </p>
      </section>
      <section>
        <h2>2. Conta e acesso</h2>
        <ul>
          <li>A barbearia é responsável pelas pessoas que convida e pelos perfis de acesso que atribui.</li>
          <li>Cada pessoa usa o próprio login. Senhas não devem ser compartilhadas.</li>
          <li>O BarberFlow pode bloquear contas em caso de uso indevido, risco à segurança ou falta de pagamento, conforme o plano contratado.</li>
        </ul>
      </section>
      <section>
        <h2>3. Responsabilidades da barbearia</h2>
        <ul>
          <li>Cadastrar somente dados necessários ao atendimento e mantê-los corretos.</li>
          <li>Enviar mensagens pelo WhatsApp apenas a quem autorizou e respeitar as políticas da Meta.</li>
          <li>Responder aos pedidos dos clientes sobre seus dados, inclusive os de exclusão, nos prazos da LGPD.</li>
        </ul>
      </section>
      <section>
        <h2>4. Planos e pagamento</h2>
        <p>
          Os planos, limites e valores são informados na contratação. [Descrever forma de pagamento, reajuste, cancelamento
          e reembolso.]
        </p>
      </section>
      <section>
        <h2>5. Disponibilidade</h2>
        <p>
          O serviço é oferecido continuamente, com manutenções programadas avisadas com antecedência quando possível. O envio
          de mensagens depende da disponibilidade da Meta.
        </p>
      </section>
      <section>
        <h2>6. Dados pessoais</h2>
        <p>
          O tratamento de dados segue a <Link href="/privacidade" className="underline underline-offset-4">política de privacidade</Link>.
        </p>
      </section>
      <section>
        <h2>7. Encerramento</h2>
        <p>
          A barbearia pode encerrar o uso a qualquer momento. [Definir prazo para exportação dos dados e para a exclusão
          definitiva após o encerramento.]
        </p>
      </section>
      <section>
        <h2>8. Foro</h2>
        <p>[Definir legislação aplicável e foro.]</p>
      </section>
    </LegalPage>
  );
}
