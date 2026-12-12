-- =============================================================================
-- BarberFlow — V2: gestão da barbearia
--   imagens (logo e fotos), barbeiros, serviços, horários de funcionamento,
--   jornadas, intervalos, folgas e convites da equipe.
--
-- Regras (ver docs/database.md):
--   * toda tabela com tenant_id tem RLS com a política tenant_isolation;
--   * relações entre entidades do tenant usam FK composta (tenant_id, x_id),
--     impedindo, no próprio banco, referência a linha de outra barbearia;
--   * horários de funcionamento e jornadas são "hora local" da barbearia (time);
--     folgas são instantes (timestamptz) convertidos pelo fuso da barbearia.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Imagens (logo da barbearia, fotos de barbeiros)
-- Guardadas já re-codificadas pela aplicação (sem metadados EXIF, tamanho limitado).
-- -----------------------------------------------------------------------------
CREATE TABLE media_files (
    id            uuid         PRIMARY KEY,
    tenant_id     uuid         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    content_type  varchar(30)  NOT NULL,
    size_bytes    integer      NOT NULL,
    width         integer      NOT NULL,
    height        integer      NOT NULL,
    data          bytea        NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    version       bigint       NOT NULL DEFAULT 0,
    CONSTRAINT media_files_tenant_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT media_files_type_ck CHECK (content_type IN ('image/jpeg', 'image/png')),
    CONSTRAINT media_files_size_ck CHECK (size_bytes BETWEEN 1 AND 2097152),
    CONSTRAINT media_files_dimensions_ck CHECK (width BETWEEN 1 AND 2048 AND height BETWEEN 1 AND 2048)
);

-- O logo passa de URL livre para uma imagem armazenada e validada.
ALTER TABLE tenants DROP COLUMN logo_url;
ALTER TABLE tenants ADD COLUMN logo_media_id uuid;
ALTER TABLE tenants ADD CONSTRAINT tenants_logo_fk
    FOREIGN KEY (id, logo_media_id) REFERENCES media_files (tenant_id, id);

-- -----------------------------------------------------------------------------
-- Barbeiros. O vínculo com um usuário (tenant_user_id) é opcional: um barbeiro
-- pode existir só na agenda, sem acesso ao painel.
-- Telefone no formato E.164 sem "+": 55 + DDD + número.
-- -----------------------------------------------------------------------------
CREATE TABLE barbers (
    id              uuid         PRIMARY KEY,
    tenant_id       uuid         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    tenant_user_id  uuid,
    name            varchar(120) NOT NULL,
    phone           varchar(13)  NOT NULL,
    email           varchar(254),
    bio             varchar(500),
    photo_media_id  uuid,
    status          varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT barbers_tenant_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT barbers_member_uk UNIQUE (tenant_user_id),
    CONSTRAINT barbers_member_fk FOREIGN KEY (tenant_id, tenant_user_id)
        REFERENCES tenant_users (tenant_id, id),
    CONSTRAINT barbers_photo_fk FOREIGN KEY (tenant_id, photo_media_id)
        REFERENCES media_files (tenant_id, id),
    CONSTRAINT barbers_phone_ck CHECK (phone ~ '^55[0-9]{10,11}$'),
    CONSTRAINT barbers_email_ck CHECK (email IS NULL OR email = lower(email)),
    CONSTRAINT barbers_status_ck CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX barbers_tenant_name_idx ON barbers (tenant_id, name);

-- -----------------------------------------------------------------------------
-- Serviços (catálogo). Preço em centavos; duração em múltiplos de 5 minutos.
-- -----------------------------------------------------------------------------
CREATE TABLE services (
    id                uuid         PRIMARY KEY,
    tenant_id         uuid         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    name              varchar(80)  NOT NULL,
    description       varchar(500),
    price_cents       integer      NOT NULL,
    duration_minutes  integer      NOT NULL,
    status            varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    version           bigint       NOT NULL DEFAULT 0,
    CONSTRAINT services_tenant_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT services_price_ck CHECK (price_cents BETWEEN 0 AND 10000000),
    CONSTRAINT services_duration_ck CHECK (duration_minutes BETWEEN 5 AND 480 AND duration_minutes % 5 = 0),
    CONSTRAINT services_status_ck CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE UNIQUE INDEX services_tenant_name_uk ON services (tenant_id, lower(name));

-- Barbeiros habilitados para cada serviço.
CREATE TABLE barber_services (
    id          uuid        PRIMARY KEY,
    tenant_id   uuid        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    barber_id   uuid        NOT NULL,
    service_id  uuid        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT barber_services_uk UNIQUE (barber_id, service_id),
    CONSTRAINT barber_services_barber_fk FOREIGN KEY (tenant_id, barber_id)
        REFERENCES barbers (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT barber_services_service_fk FOREIGN KEY (tenant_id, service_id)
        REFERENCES services (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX barber_services_service_idx ON barber_services (service_id);

-- -----------------------------------------------------------------------------
-- Horários. weekday segue a ISO-8601: 1 = segunda ... 7 = domingo.
-- Dia sem linha = fechado / barbeiro não atende.
-- -----------------------------------------------------------------------------
CREATE TABLE business_hours (
    id          uuid        PRIMARY KEY,
    tenant_id   uuid        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    weekday     integer     NOT NULL,
    opens_at    time        NOT NULL,
    closes_at   time        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT business_hours_weekday_uk UNIQUE (tenant_id, weekday),
    CONSTRAINT business_hours_weekday_ck CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT business_hours_range_ck CHECK (opens_at < closes_at)
);

CREATE TABLE barber_working_hours (
    id          uuid        PRIMARY KEY,
    tenant_id   uuid        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    barber_id   uuid        NOT NULL,
    weekday     integer     NOT NULL,
    starts_at   time        NOT NULL,
    ends_at     time        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT barber_working_hours_uk UNIQUE (barber_id, weekday),
    CONSTRAINT barber_working_hours_barber_fk FOREIGN KEY (tenant_id, barber_id)
        REFERENCES barbers (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT barber_working_hours_weekday_ck CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT barber_working_hours_range_ck CHECK (starts_at < ends_at)
);

-- Intervalos recorrentes (ex.: almoço), dentro da jornada do mesmo dia.
CREATE TABLE barber_breaks (
    id          uuid        PRIMARY KEY,
    tenant_id   uuid        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    barber_id   uuid        NOT NULL,
    weekday     integer     NOT NULL,
    starts_at   time        NOT NULL,
    ends_at     time        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT barber_breaks_barber_fk FOREIGN KEY (tenant_id, barber_id)
        REFERENCES barbers (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT barber_breaks_weekday_ck CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT barber_breaks_range_ck CHECK (starts_at < ends_at)
);
CREATE INDEX barber_breaks_barber_idx ON barber_breaks (barber_id, weekday);

-- Folgas, férias e ausências pontuais.
CREATE TABLE barber_time_off (
    id          uuid         PRIMARY KEY,
    tenant_id   uuid         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    barber_id   uuid         NOT NULL,
    starts_at   timestamptz  NOT NULL,
    ends_at     timestamptz  NOT NULL,
    reason      varchar(120),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    version     bigint       NOT NULL DEFAULT 0,
    CONSTRAINT barber_time_off_barber_fk FOREIGN KEY (tenant_id, barber_id)
        REFERENCES barbers (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT barber_time_off_range_ck CHECK (starts_at < ends_at)
);
CREATE INDEX barber_time_off_barber_idx ON barber_time_off (barber_id, ends_at);

-- -----------------------------------------------------------------------------
-- Convites da equipe. A conta só é criada quando a pessoa aceita e define a
-- própria senha. Apenas o hash SHA-256 do token é armazenado.
-- -----------------------------------------------------------------------------
CREATE TABLE team_invitations (
    id           uuid         PRIMARY KEY,
    tenant_id    uuid         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    email        varchar(254) NOT NULL,
    full_name    varchar(120) NOT NULL,
    role         varchar(20)  NOT NULL,
    barber_id    uuid,
    token_hash   bytea        NOT NULL,
    expires_at   timestamptz  NOT NULL,
    accepted_at  timestamptz,
    invited_by   uuid         REFERENCES users (id) ON DELETE SET NULL,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    version      bigint       NOT NULL DEFAULT 0,
    CONSTRAINT team_invitations_token_uk UNIQUE (token_hash),
    CONSTRAINT team_invitations_barber_fk FOREIGN KEY (tenant_id, barber_id)
        REFERENCES barbers (tenant_id, id),
    CONSTRAINT team_invitations_email_ck CHECK (email = lower(email)),
    CONSTRAINT team_invitations_role_ck CHECK (role IN ('MANAGER', 'BARBER'))
);
-- Um convite pendente por e-mail em cada barbearia.
CREATE UNIQUE INDEX team_invitations_pending_uk ON team_invitations (tenant_id, email) WHERE accepted_at IS NULL;

-- -----------------------------------------------------------------------------
-- Row Level Security
-- -----------------------------------------------------------------------------
ALTER TABLE media_files ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON media_files
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE barbers ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON barbers
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE services ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON services
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE barber_services ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON barber_services
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE business_hours ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON business_hours
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE barber_working_hours ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON barber_working_hours
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE barber_breaks ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON barber_breaks
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE barber_time_off ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON barber_time_off
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE team_invitations ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON team_invitations
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${app_role};
REVOKE ALL ON flyway_schema_history FROM ${app_role};
