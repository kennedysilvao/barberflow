-- Notificações por e-mail: confirmação, remarcação, cancelamento e lembretes
-- passam a sair por e-mail (antes, WhatsApp).

-- E-mail informado pelo cliente na página pública. As notificações deste
-- agendamento vão para ele. Fica no agendamento, e não no cadastro, para que quem
-- agenda com o telefone de um cliente existente não troque o e-mail dele (e não
-- passe a receber os avisos dos outros agendamentos). Agendamentos feitos pela
-- equipe usam o e-mail do cadastro do cliente.
ALTER TABLE appointments ADD COLUMN contact_email varchar(254);
ALTER TABLE appointments ADD CONSTRAINT appointments_contact_email_ck
    CHECK (contact_email IS NULL OR contact_email = lower(contact_email));
