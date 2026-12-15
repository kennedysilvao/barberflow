-- Remoção da integração com o WhatsApp. O telefone do cliente passa a servir
-- apenas para contato; quem identifica o cliente no agendamento online é o
-- e-mail (único por barbearia).

-- Tabelas da integração (credenciais, modelos, registros de envio e conversas).
DROP TABLE whatsapp_messages;
DROP TABLE whatsapp_conversations;
DROP TABLE whatsapp_templates;
DROP TABLE whatsapp_integrations;

-- Histórico de descartes que só existiam no envio pelo WhatsApp.
DELETE FROM notification_outbox WHERE last_error IN ('NO_CONSENT', 'PLAN_RESTRICTED');

-- Consentimento para mensagens de WhatsApp.
ALTER TABLE customers DROP CONSTRAINT customers_anonymized_ck;
ALTER TABLE customers DROP CONSTRAINT customers_opt_in_ck;
ALTER TABLE customers DROP COLUMN whatsapp_opt_in;
ALTER TABLE customers DROP COLUMN whatsapp_opt_in_at;
ALTER TABLE customers DROP COLUMN whatsapp_opt_in_source;
ALTER TABLE customers ADD CONSTRAINT customers_anonymized_ck
    CHECK (anonymized_at IS NULL OR (phone IS NULL AND email IS NULL AND birth_date IS NULL AND notes IS NULL));

-- Telefone só para contato: pode se repetir. O e-mail passa a ser único na
-- barbearia; se já houver repetidos, fica com o cadastro mais antigo.
ALTER TABLE customers DROP CONSTRAINT customers_phone_uk;
UPDATE customers c SET email = NULL
WHERE c.email IS NOT NULL
  AND EXISTS (SELECT 1 FROM customers o
              WHERE o.tenant_id = c.tenant_id AND o.email = c.email
                AND (o.created_at, o.id) < (c.created_at, c.id));
ALTER TABLE customers ADD CONSTRAINT customers_email_uk UNIQUE (tenant_id, email);

-- As notificações vão para o e-mail do cadastro do cliente. Preserva o e-mail
-- informado na reserva online se o cadastro não tem e-mail e o endereço não
-- pertence a outro cliente.
UPDATE customers c SET email = a.contact_email
FROM (SELECT DISTINCT ON (tenant_id, contact_email) tenant_id, customer_id, contact_email
      FROM appointments WHERE contact_email IS NOT NULL
      ORDER BY tenant_id, contact_email, created_at) a
WHERE c.tenant_id = a.tenant_id AND c.id = a.customer_id AND c.email IS NULL AND c.anonymized_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM customers o WHERE o.tenant_id = c.tenant_id AND o.email = a.contact_email);
ALTER TABLE appointments DROP CONSTRAINT appointments_contact_email_ck;
ALTER TABLE appointments DROP COLUMN contact_email;

-- Contato exclusivo de WhatsApp da barbearia e recurso de WhatsApp dos planos.
ALTER TABLE tenants DROP COLUMN whatsapp;
ALTER TABLE subscription_plans DROP COLUMN whatsapp_enabled;
