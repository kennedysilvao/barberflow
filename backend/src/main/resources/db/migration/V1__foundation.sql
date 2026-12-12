-- =============================================================================
-- BarberFlow — V1: fundação (tenancy, usuários, autenticação, auditoria, sessão)
--
-- Isolamento multi-tenant em três camadas (ver docs/architecture.md):
--   1. Aplicação: filtro automático do Hibernate (@TenantId).
--   2. Banco: Row Level Security nas tabelas com tenant_id. O usuário de
--      runtime (${app_role}) não é dono das tabelas, logo as políticas valem.
--   3. Integridade: FKs compostas (tenant_id, id) entre entidades do tenant.
--
-- O contexto é definido pela aplicação no início de cada transação:
--   set_config('app.tenant_id', '<uuid>', true)  -> tenant atual
--   set_config('app.system', 'on', true)         -> operação de sistema
-- O terceiro argumento (true) limita o valor à transação, evitando vazamento
-- entre requisições que reutilizam a mesma conexão do pool.
-- =============================================================================


-- Privilégios padrão para o usuário de runtime em todos os objetos futuros.
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${app_role};
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO ${app_role};

-- -----------------------------------------------------------------------------
-- Funções de contexto usadas pelas políticas de RLS
-- -----------------------------------------------------------------------------
CREATE FUNCTION app_current_tenant() RETURNS uuid
    LANGUAGE sql STABLE
AS $$ SELECT nullif(current_setting('app.tenant_id', true), '')::uuid $$;

CREATE FUNCTION app_is_system() RETURNS boolean
    LANGUAGE sql STABLE
AS $$ SELECT coalesce(current_setting('app.system', true), '') = 'on' $$;

-- -----------------------------------------------------------------------------
-- Barbearias (tenants)
-- -----------------------------------------------------------------------------
CREATE TABLE tenants (
    id                  uuid         PRIMARY KEY,
    slug                varchar(50)  NOT NULL,
    trade_name          varchar(120) NOT NULL,
    legal_name          varchar(160),
    cnpj                varchar(14),
    phone               varchar(20),
    whatsapp            varchar(20),
    email               varchar(254),
    address_street      varchar(160),
    address_number      varchar(20),
    address_complement  varchar(80),
    address_district    varchar(80),
    city                varchar(80),
    state               varchar(2),
    postal_code         varchar(8),
    logo_url            varchar(500),
    description         varchar(1000),
    timezone            varchar(64)  NOT NULL DEFAULT 'America/Sao_Paulo',
    status              varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    version             bigint       NOT NULL DEFAULT 0,
    CONSTRAINT tenants_slug_uk UNIQUE (slug),
    CONSTRAINT tenants_slug_format_ck CHECK (slug ~ '^[a-z0-9]([a-z0-9-]{1,48}[a-z0-9])$'),
    CONSTRAINT tenants_cnpj_ck CHECK (cnpj IS NULL OR cnpj ~ '^[0-9]{14}$'),
    CONSTRAINT tenants_state_ck CHECK (state IS NULL OR state ~ '^[A-Z]{2}$'),
    CONSTRAINT tenants_cep_ck CHECK (postal_code IS NULL OR postal_code ~ '^[0-9]{8}$'),
    CONSTRAINT tenants_status_ck CHECK (status IN ('ACTIVE', 'BLOCKED', 'CANCELLED'))
);

CREATE TABLE tenant_settings (
    tenant_id                   uuid        PRIMARY KEY REFERENCES tenants (id) ON DELETE CASCADE,
    auto_confirm_appointments   boolean     NOT NULL DEFAULT true,
    min_advance_minutes         integer     NOT NULL DEFAULT 60,
    max_days_ahead              integer     NOT NULL DEFAULT 30,
    cancellation_min_hours      integer     NOT NULL DEFAULT 2,
    slot_interval_minutes       integer     NOT NULL DEFAULT 15,
    manager_can_manage_barbers  boolean     NOT NULL DEFAULT true,
    created_at                  timestamptz NOT NULL DEFAULT now(),
    updated_at                  timestamptz NOT NULL DEFAULT now(),
    version                     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT tenant_settings_min_advance_ck CHECK (min_advance_minutes BETWEEN 0 AND 10080),
    CONSTRAINT tenant_settings_max_days_ck CHECK (max_days_ahead BETWEEN 1 AND 365),
    CONSTRAINT tenant_settings_cancel_ck CHECK (cancellation_min_hours BETWEEN 0 AND 168),
    CONSTRAINT tenant_settings_slot_ck CHECK (slot_interval_minutes IN (5, 10, 15, 20, 30, 60))
);

-- -----------------------------------------------------------------------------
-- Usuários (globais) e vínculos com barbearias
-- Um usuário pode, no futuro, pertencer a várias barbearias (tenant_users N:N).
-- -----------------------------------------------------------------------------
CREATE TABLE users (
    id                   uuid         PRIMARY KEY,
    email                varchar(254) NOT NULL,
    password_hash        varchar(255) NOT NULL,
    full_name            varchar(120) NOT NULL,
    platform_role        varchar(20),
    status               varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    failed_login_count   integer      NOT NULL DEFAULT 0,
    locked_until         timestamptz,
    last_login_at        timestamptz,
    password_changed_at  timestamptz  NOT NULL DEFAULT now(),
    created_at           timestamptz  NOT NULL DEFAULT now(),
    updated_at           timestamptz  NOT NULL DEFAULT now(),
    version              bigint       NOT NULL DEFAULT 0,
    CONSTRAINT users_email_uk UNIQUE (email),
    CONSTRAINT users_email_lower_ck CHECK (email = lower(email)),
    CONSTRAINT users_platform_role_ck CHECK (platform_role IS NULL OR platform_role = 'SUPER_ADMIN'),
    CONSTRAINT users_status_ck CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE tenant_users (
    id          uuid        PRIMARY KEY,
    tenant_id   uuid        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role        varchar(20) NOT NULL,
    status      varchar(20) NOT NULL DEFAULT 'ACTIVE',
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT tenant_users_tenant_user_uk UNIQUE (tenant_id, user_id),
    CONSTRAINT tenant_users_tenant_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT tenant_users_role_ck CHECK (role IN ('OWNER', 'MANAGER', 'BARBER')),
    CONSTRAINT tenant_users_status_ck CHECK (status IN ('ACTIVE', 'DISABLED'))
);
CREATE INDEX tenant_users_user_idx ON tenant_users (user_id);

CREATE TABLE password_reset_tokens (
    id          uuid        PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  bytea       NOT NULL,
    expires_at  timestamptz NOT NULL,
    used_at     timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT password_reset_tokens_hash_uk UNIQUE (token_hash)
);
CREATE INDEX password_reset_tokens_user_idx ON password_reset_tokens (user_id);

-- -----------------------------------------------------------------------------
-- Auditoria (eventos administrativos). tenant_id nulo = evento da plataforma.
-- Nunca registrar senhas, tokens ou dados pessoais desnecessários em details.
-- -----------------------------------------------------------------------------
CREATE TABLE audit_logs (
    id             uuid         PRIMARY KEY,
    tenant_id      uuid         REFERENCES tenants (id) ON DELETE CASCADE,
    actor_user_id  uuid         REFERENCES users (id) ON DELETE SET NULL,
    action         varchar(80)  NOT NULL,
    entity_type    varchar(60),
    entity_id      uuid,
    details        jsonb,
    created_at     timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX audit_logs_tenant_created_idx ON audit_logs (tenant_id, created_at DESC);

-- -----------------------------------------------------------------------------
-- Spring Session JDBC (sessões HTTP no servidor; cookie só carrega o ID)
-- -----------------------------------------------------------------------------
CREATE TABLE spring_session (
    primary_id             char(36)     NOT NULL,
    session_id             char(36)     NOT NULL,
    creation_time          bigint       NOT NULL,
    last_access_time       bigint       NOT NULL,
    max_inactive_interval  integer      NOT NULL,
    expiry_time            bigint       NOT NULL,
    principal_name         varchar(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);
CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id  char(36)     NOT NULL,
    attribute_name      varchar(200) NOT NULL,
    attribute_bytes     bytea        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES spring_session (primary_id) ON DELETE CASCADE
);

-- -----------------------------------------------------------------------------
-- Row Level Security
-- -----------------------------------------------------------------------------
ALTER TABLE tenants ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON tenants
    USING (app_is_system() OR id = app_current_tenant())
    WITH CHECK (app_is_system() OR id = app_current_tenant());

ALTER TABLE tenant_settings ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON tenant_settings
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE tenant_users ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON tenant_users
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

ALTER TABLE audit_logs ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON audit_logs
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

-- Garante privilégios também nas tabelas criadas nesta migration.
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${app_role};
REVOKE ALL ON flyway_schema_history FROM ${app_role};
