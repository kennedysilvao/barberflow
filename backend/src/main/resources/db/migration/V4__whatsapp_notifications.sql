-- =============================================================================
-- Fase 4: integração oficial com o WhatsApp (Cloud API da Meta) e fila de
-- notificações (outbox).
-- =============================================================================

-- Momento em que o horário do agendamento foi definido pela última vez (criação
-- ou remarcação). Evita lembretes cujo momento de envio já tinha passado quando o
-- horário foi marcado (ex.: lembrete de 24 h para um horário marcado com 3 h).
ALTER TABLE appointments ADD COLUMN schedule_changed_at timestamptz;
UPDATE appointments SET schedule_changed_at = created_at;
ALTER TABLE appointments ALTER COLUMN schedule_changed_at SET NOT NULL;
ALTER TABLE appointments ALTER COLUMN schedule_changed_at SET DEFAULT now();

-- -----------------------------------------------------------------------------
-- Integração por barbearia. O access token fica CRIPTOGRAFADO (AES-256-GCM) e
-- nunca sai do backend.
-- -----------------------------------------------------------------------------
CREATE TABLE whatsapp_integrations (
    id                        uuid          PRIMARY KEY,
    tenant_id                 uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    status                    varchar(20)   NOT NULL,
    onboarding_method         varchar(20)   NOT NULL DEFAULT 'MANUAL',
    phone_number_id           varchar(32),
    business_account_id       varchar(32),
    access_token_encrypted    bytea,
    token_updated_at          timestamptz,
    display_phone_number      varchar(40),
    verified_name             varchar(200),
    connected_at              timestamptz,
    last_validated_at         timestamptz,
    last_error                varchar(300),
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now(),
    version                   bigint        NOT NULL DEFAULT 0,
    CONSTRAINT whatsapp_integrations_tenant_uk UNIQUE (tenant_id),
    CONSTRAINT whatsapp_integrations_phone_uk UNIQUE (phone_number_id),
    CONSTRAINT whatsapp_integrations_status_ck
        CHECK (status IN ('PENDING', 'CONNECTED', 'ERROR', 'DISCONNECTED')),
    CONSTRAINT whatsapp_integrations_method_ck CHECK (onboarding_method IN ('MANUAL', 'EMBEDDED_SIGNUP')),
    CONSTRAINT whatsapp_integrations_ids_ck CHECK (
        (phone_number_id IS NULL OR phone_number_id ~ '^[0-9]{5,32}$')
        AND (business_account_id IS NULL OR business_account_id ~ '^[0-9]{5,32}$')),
    CONSTRAINT whatsapp_integrations_credentials_ck CHECK (
        (status = 'DISCONNECTED' AND access_token_encrypted IS NULL AND phone_number_id IS NULL)
        OR (status <> 'DISCONNECTED' AND access_token_encrypted IS NOT NULL
            AND phone_number_id IS NOT NULL AND business_account_id IS NOT NULL))
);

-- Modelos de mensagem aprovados na Meta, por finalidade.
CREATE TABLE whatsapp_templates (
    id               uuid          PRIMARY KEY,
    tenant_id        uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    purpose          varchar(20)   NOT NULL,
    name             varchar(512)  NOT NULL,
    language         varchar(15)   NOT NULL,
    meta_status      varchar(30),
    checked_at       timestamptz,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    version          bigint        NOT NULL DEFAULT 0,
    CONSTRAINT whatsapp_templates_purpose_uk UNIQUE (tenant_id, purpose),
    CONSTRAINT whatsapp_templates_purpose_ck
        CHECK (purpose IN ('CONFIRMATION', 'REMINDER', 'CANCELLATION', 'RESCHEDULE')),
    CONSTRAINT whatsapp_templates_name_ck CHECK (name ~ '^[a-z0-9_]+$'),
    CONSTRAINT whatsapp_templates_language_ck CHECK (language ~ '^[a-z]{2,3}(_[A-Z]{2})?$'),
    CONSTRAINT whatsapp_templates_status_ck CHECK (meta_status IS NULL OR meta_status ~ '^[A-Z_]{1,30}$')
);

-- Registro de cada mensagem enviada (uma linha por notificação; tentativas somadas).
-- Não guarda o texto nem o telefone: o conteúdo é definido pelo modelo na Meta.
CREATE TABLE whatsapp_messages (
    id                 uuid          PRIMARY KEY,
    tenant_id          uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    reference_id       uuid          NOT NULL,
    purpose            varchar(20)   NOT NULL,
    template_name      varchar(512)  NOT NULL,
    language           varchar(15)   NOT NULL,
    customer_id        uuid,
    appointment_id     uuid,
    wamid              varchar(128),
    status             varchar(20)   NOT NULL,
    attempts           integer       NOT NULL DEFAULT 0,
    error_code         integer,
    error_title        varchar(300),
    accepted_at        timestamptz,
    status_updated_at  timestamptz,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    version            bigint        NOT NULL DEFAULT 0,
    CONSTRAINT whatsapp_messages_reference_uk UNIQUE (tenant_id, reference_id),
    CONSTRAINT whatsapp_messages_wamid_uk UNIQUE (wamid),
    CONSTRAINT whatsapp_messages_status_ck
        CHECK (status IN ('ERROR', 'ACCEPTED', 'SENT', 'DELIVERED', 'READ', 'FAILED')),
    CONSTRAINT whatsapp_messages_purpose_ck
        CHECK (purpose IN ('CONFIRMATION', 'REMINDER', 'CANCELLATION', 'RESCHEDULE')),
    CONSTRAINT whatsapp_messages_customer_fk FOREIGN KEY (tenant_id, customer_id)
        REFERENCES customers (tenant_id, id) ON DELETE SET NULL (customer_id),
    CONSTRAINT whatsapp_messages_appointment_fk FOREIGN KEY (tenant_id, appointment_id)
        REFERENCES appointments (tenant_id, id) ON DELETE SET NULL (appointment_id)
);
CREATE INDEX whatsapp_messages_recent_ix ON whatsapp_messages (tenant_id, created_at DESC);
CREATE INDEX whatsapp_messages_failed_ix ON whatsapp_messages (created_at) WHERE status IN ('ERROR', 'FAILED');

-- Última mensagem recebida de cada contato: define a janela de atendimento de
-- 24 h da Meta (fora dela, só modelos aprovados). O conteúdo não é guardado.
CREATE TABLE whatsapp_conversations (
    id                uuid          PRIMARY KEY,
    tenant_id         uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    phone             varchar(15)   NOT NULL,
    last_inbound_at   timestamptz   NOT NULL,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    version           bigint        NOT NULL DEFAULT 0,
    CONSTRAINT whatsapp_conversations_phone_uk UNIQUE (tenant_id, phone),
    CONSTRAINT whatsapp_conversations_phone_ck CHECK (phone ~ '^[0-9]{8,15}$')
);

-- -----------------------------------------------------------------------------
-- Notificações
-- -----------------------------------------------------------------------------
CREATE TABLE notification_preferences (
    id                         uuid          PRIMARY KEY,
    tenant_id                  uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    confirmation_enabled       boolean       NOT NULL,
    reschedule_enabled         boolean       NOT NULL,
    cancellation_enabled       boolean       NOT NULL,
    first_reminder_enabled     boolean       NOT NULL,
    first_reminder_minutes     integer       NOT NULL,
    second_reminder_enabled    boolean       NOT NULL,
    second_reminder_minutes    integer       NOT NULL,
    created_at                 timestamptz   NOT NULL DEFAULT now(),
    updated_at                 timestamptz   NOT NULL DEFAULT now(),
    version                    bigint        NOT NULL DEFAULT 0,
    CONSTRAINT notification_preferences_tenant_uk UNIQUE (tenant_id),
    CONSTRAINT notification_preferences_minutes_ck CHECK (
        first_reminder_minutes BETWEEN 60 AND 10080 AND second_reminder_minutes BETWEEN 60 AND 10080
        AND first_reminder_minutes % 60 = 0 AND second_reminder_minutes % 60 = 0)
);

-- Outbox: gravada na MESMA transação do agendamento; o envio acontece depois,
-- fora da transação, por um processo em segundo plano.
CREATE TABLE notification_outbox (
    id                   uuid          PRIMARY KEY,
    tenant_id            uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    appointment_id       uuid          NOT NULL,
    kind                 varchar(20)   NOT NULL,
    dedup_key            varchar(200)  NOT NULL,
    expected_starts_at   timestamptz   NOT NULL,
    status               varchar(20)   NOT NULL,
    attempts             integer       NOT NULL DEFAULT 0,
    next_attempt_at      timestamptz   NOT NULL,
    lease_until          timestamptz,
    last_error           varchar(300),
    processed_at         timestamptz,
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    version              bigint        NOT NULL DEFAULT 0,
    CONSTRAINT notification_outbox_dedup_uk UNIQUE (tenant_id, dedup_key),
    CONSTRAINT notification_outbox_kind_ck
        CHECK (kind IN ('CONFIRMATION', 'REMINDER', 'CANCELLATION', 'RESCHEDULE')),
    CONSTRAINT notification_outbox_status_ck
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT notification_outbox_attempts_ck CHECK (attempts >= 0),
    CONSTRAINT notification_outbox_appointment_fk FOREIGN KEY (tenant_id, appointment_id)
        REFERENCES appointments (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX notification_outbox_due_ix ON notification_outbox (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX notification_outbox_lease_ix ON notification_outbox (lease_until) WHERE status = 'PROCESSING';
CREATE INDEX notification_outbox_recent_ix ON notification_outbox (tenant_id, created_at DESC);
CREATE INDEX notification_outbox_appointment_ix ON notification_outbox (tenant_id, appointment_id);

-- -----------------------------------------------------------------------------
-- Row Level Security
-- -----------------------------------------------------------------------------
ALTER TABLE whatsapp_integrations ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON whatsapp_integrations
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE whatsapp_templates ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON whatsapp_templates
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE whatsapp_messages ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON whatsapp_messages
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE whatsapp_conversations ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON whatsapp_conversations
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE notification_preferences ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON notification_preferences
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE notification_outbox ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON notification_outbox
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${app_role};
REVOKE ALL ON flyway_schema_history FROM ${app_role};
