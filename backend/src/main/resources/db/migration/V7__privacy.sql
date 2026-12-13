-- Fase 7: LGPD — exclusão (anonimização) de dados de clientes e solicitações.

-- Cliente anonimizado: perde nome, telefone, e-mail, nascimento, observações e
-- consentimento. A linha fica para preservar o histórico de agendamentos (agenda,
-- indicadores, faturamento estimado), sem identificar a pessoa.
ALTER TABLE customers ALTER COLUMN phone DROP NOT NULL;
ALTER TABLE customers ADD COLUMN anonymized_at timestamptz;
ALTER TABLE customers ADD CONSTRAINT customers_phone_required_ck
    CHECK (phone IS NOT NULL OR anonymized_at IS NOT NULL);
ALTER TABLE customers ADD CONSTRAINT customers_anonymized_ck
    CHECK (anonymized_at IS NULL OR (phone IS NULL AND email IS NULL AND birth_date IS NULL
                                     AND notes IS NULL AND NOT whatsapp_opt_in));

CREATE TABLE data_deletion_requests (
    id                uuid          PRIMARY KEY,
    tenant_id         uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    customer_id       uuid          NOT NULL,
    source            varchar(20)   NOT NULL,
    status            varchar(20)   NOT NULL,
    requested_at      timestamptz   NOT NULL,
    resolved_at       timestamptz,
    resolved_by       uuid          REFERENCES users (id) ON DELETE SET NULL,
    resolution_note   varchar(300),
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    version           bigint        NOT NULL DEFAULT 0,
    CONSTRAINT data_deletion_requests_customer_fk FOREIGN KEY (tenant_id, customer_id)
        REFERENCES customers (tenant_id, id),
    CONSTRAINT data_deletion_requests_source_ck CHECK (source IN ('CUSTOMER_LINK', 'STAFF')),
    CONSTRAINT data_deletion_requests_status_ck CHECK (status IN ('PENDING', 'COMPLETED', 'REJECTED')),
    CONSTRAINT data_deletion_requests_resolution_ck CHECK (
        (status = 'PENDING' AND resolved_at IS NULL)
        OR (status = 'COMPLETED' AND resolved_at IS NOT NULL)
        OR (status = 'REJECTED' AND resolved_at IS NOT NULL AND resolution_note IS NOT NULL))
);

-- No máximo uma solicitação em aberto por cliente (pedidos repetidos pelo link não duplicam).
CREATE UNIQUE INDEX data_deletion_requests_pending_uk
    ON data_deletion_requests (tenant_id, customer_id) WHERE status = 'PENDING';
CREATE INDEX data_deletion_requests_status_ix ON data_deletion_requests (tenant_id, status, requested_at);

ALTER TABLE data_deletion_requests ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON data_deletion_requests
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

-- Índices para a limpeza periódica (política de retenção).
CREATE INDEX whatsapp_messages_created_ix ON whatsapp_messages (created_at);
CREATE INDEX audit_logs_created_ix ON audit_logs (created_at);
CREATE INDEX whatsapp_conversations_inbound_ix ON whatsapp_conversations (last_inbound_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${app_role};
REVOKE ALL ON flyway_schema_history FROM ${app_role};
