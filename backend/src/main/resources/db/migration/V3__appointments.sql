-- =============================================================================
-- BarberFlow — V3: clientes e agendamentos
--
-- Regras (ver docs/database.md):
--   * cliente único por telefone normalizado dentro de cada barbearia;
--   * o banco impede dois agendamentos ativos sobrepostos para o mesmo barbeiro
--     (exclusion constraint com btree_gist), mesmo com requisições simultâneas;
--   * nome, preço e duração do serviço são copiados para o agendamento,
--     preservando o histórico se o serviço mudar depois;
--   * o link de gestão enviado ao cliente guarda somente o hash do token.
-- =============================================================================

-- Necessária para combinar "=" (barber_id) e "&&" (intervalo) no mesmo índice GiST.
-- btree_gist é uma extensão "trusted": o dono do banco pode criá-la sem superusuário.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- -----------------------------------------------------------------------------
-- Clientes da barbearia (sem conta de acesso). Somente dados necessários ao
-- atendimento. O consentimento para mensagens de WhatsApp é registrado com
-- data e origem (LGPD) e pode ser revogado.
-- -----------------------------------------------------------------------------
CREATE TABLE customers (
    id                        uuid          PRIMARY KEY,
    tenant_id                 uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    name                      varchar(120)  NOT NULL,
    phone                     varchar(13)   NOT NULL,
    email                     varchar(254),
    birth_date                date,
    notes                     varchar(1000),
    whatsapp_opt_in           boolean       NOT NULL DEFAULT false,
    whatsapp_opt_in_at        timestamptz,
    whatsapp_opt_in_source    varchar(20),
    created_at                timestamptz   NOT NULL DEFAULT now(),
    updated_at                timestamptz   NOT NULL DEFAULT now(),
    version                   bigint        NOT NULL DEFAULT 0,
    CONSTRAINT customers_tenant_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT customers_phone_uk UNIQUE (tenant_id, phone),
    CONSTRAINT customers_phone_ck CHECK (phone ~ '^55[0-9]{10,11}$'),
    CONSTRAINT customers_email_ck CHECK (email IS NULL OR email = lower(email)),
    CONSTRAINT customers_birth_ck CHECK (birth_date IS NULL OR birth_date >= DATE '1900-01-01'),
    CONSTRAINT customers_opt_in_ck CHECK (
        (whatsapp_opt_in AND whatsapp_opt_in_at IS NOT NULL
             AND whatsapp_opt_in_source IN ('ONLINE_BOOKING', 'STAFF'))
        OR NOT whatsapp_opt_in)
);
CREATE INDEX customers_name_ix ON customers (tenant_id, lower(name));

-- -----------------------------------------------------------------------------
-- Agendamentos
-- -----------------------------------------------------------------------------
CREATE TABLE appointments (
    id                    uuid          PRIMARY KEY,
    tenant_id             uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    customer_id           uuid          NOT NULL,
    barber_id             uuid          NOT NULL,
    service_id            uuid          NOT NULL,
    starts_at             timestamptz   NOT NULL,
    ends_at               timestamptz   NOT NULL,
    service_name          varchar(120)  NOT NULL,
    price_cents           integer       NOT NULL,
    duration_minutes      integer       NOT NULL,
    status                varchar(20)   NOT NULL,
    source                varchar(20)   NOT NULL,
    notes                 varchar(1000),
    cancellation_reason   varchar(300),
    cancelled_by          varchar(20),
    cancelled_at          timestamptz,
    created_by            uuid          REFERENCES users (id),
    idempotency_key       uuid,
    manage_token_hash     bytea,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    version               bigint        NOT NULL DEFAULT 0,
    CONSTRAINT appointments_tenant_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT appointments_customer_fk FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    CONSTRAINT appointments_barber_fk FOREIGN KEY (tenant_id, barber_id) REFERENCES barbers (tenant_id, id),
    CONSTRAINT appointments_service_fk FOREIGN KEY (tenant_id, service_id) REFERENCES services (tenant_id, id),
    CONSTRAINT appointments_period_ck CHECK (starts_at < ends_at),
    CONSTRAINT appointments_price_ck CHECK (price_cents BETWEEN 0 AND 10000000),
    CONSTRAINT appointments_duration_ck CHECK (duration_minutes BETWEEN 5 AND 480),
    CONSTRAINT appointments_status_ck CHECK (status IN ('PENDING', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'NO_SHOW')),
    CONSTRAINT appointments_source_ck CHECK (source IN ('STAFF', 'ONLINE')),
    CONSTRAINT appointments_cancel_ck CHECK (
        (status = 'CANCELLED' AND cancelled_at IS NOT NULL AND cancelled_by IN ('STAFF', 'CUSTOMER'))
        OR (status <> 'CANCELLED' AND cancelled_at IS NULL)),
    CONSTRAINT appointments_idempotency_uk UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT appointments_manage_token_uk UNIQUE (manage_token_hash),
    -- Garantia final contra conflito de horário: dois agendamentos que ocupam a
    -- agenda (pendente, confirmado ou concluído) não podem se sobrepor para o
    -- mesmo barbeiro. Cancelados e "não compareceu" liberam o horário.
    CONSTRAINT appointments_no_overlap EXCLUDE USING gist (
        tenant_id WITH =,
        barber_id WITH =,
        tstzrange(starts_at, ends_at, '[)') WITH &&
    ) WHERE (status IN ('PENDING', 'CONFIRMED', 'COMPLETED'))
);
CREATE INDEX appointments_barber_time_ix ON appointments (tenant_id, barber_id, starts_at);
CREATE INDEX appointments_time_ix ON appointments (tenant_id, starts_at);
CREATE INDEX appointments_customer_ix ON appointments (tenant_id, customer_id, starts_at DESC);

-- -----------------------------------------------------------------------------
-- Histórico de mudanças do agendamento (status e remarcações)
-- -----------------------------------------------------------------------------
CREATE TABLE appointment_status_history (
    id                  uuid          PRIMARY KEY,
    tenant_id           uuid          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    appointment_id      uuid          NOT NULL,
    event               varchar(20)   NOT NULL,
    from_status         varchar(20),
    to_status           varchar(20)   NOT NULL,
    previous_starts_at  timestamptz,
    previous_barber_id  uuid,
    actor_type          varchar(20)   NOT NULL,
    actor_user_id       uuid          REFERENCES users (id),
    reason              varchar(300),
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    version             bigint        NOT NULL DEFAULT 0,
    CONSTRAINT appointment_history_appointment_fk FOREIGN KEY (tenant_id, appointment_id)
        REFERENCES appointments (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT appointment_history_event_ck CHECK (event IN ('CREATED', 'STATUS_CHANGED', 'RESCHEDULED', 'UPDATED')),
    CONSTRAINT appointment_history_actor_ck CHECK (actor_type IN ('STAFF', 'CUSTOMER'))
);
CREATE INDEX appointment_history_ix ON appointment_status_history (tenant_id, appointment_id, created_at);

-- -----------------------------------------------------------------------------
-- Row Level Security
-- -----------------------------------------------------------------------------
ALTER TABLE customers ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON customers
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE appointments ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON appointments
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE appointment_status_history ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON appointment_status_history
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${app_role};
REVOKE ALL ON flyway_schema_history FROM ${app_role};
