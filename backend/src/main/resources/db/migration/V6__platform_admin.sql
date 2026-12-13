-- Fase 6: administração da plataforma (SUPER_ADMIN), planos, limites e assinaturas.
-- Sem gateway de pagamento: a assinatura é um registro administrativo, mantido manualmente.

-- -----------------------------------------------------------------------------
-- Bloqueio de contas: motivo e data da última mudança de situação.
-- -----------------------------------------------------------------------------
ALTER TABLE tenants
    ADD COLUMN status_reason     varchar(300),
    ADD COLUMN status_changed_at timestamptz;

-- -----------------------------------------------------------------------------
-- Planos (catálogo global da plataforma; não pertence a nenhuma barbearia).
-- Limites nulos = sem limite. O preço é apenas informativo (cobrança fora do sistema).
-- -----------------------------------------------------------------------------
CREATE TABLE subscription_plans (
    id                 uuid         PRIMARY KEY,
    code               varchar(40)  NOT NULL,
    name               varchar(80)  NOT NULL,
    description        varchar(500),
    price_cents        integer,
    max_barbers        integer,
    max_staff_users    integer,
    whatsapp_enabled   boolean      NOT NULL DEFAULT true,
    is_default         boolean      NOT NULL DEFAULT false,
    active             boolean      NOT NULL DEFAULT true,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now(),
    version            bigint       NOT NULL DEFAULT 0,
    CONSTRAINT subscription_plans_code_uk UNIQUE (code),
    CONSTRAINT subscription_plans_code_ck CHECK (code ~ '^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$'),
    CONSTRAINT subscription_plans_price_ck CHECK (price_cents IS NULL OR price_cents BETWEEN 0 AND 100000000),
    CONSTRAINT subscription_plans_barbers_ck CHECK (max_barbers IS NULL OR max_barbers BETWEEN 1 AND 1000),
    CONSTRAINT subscription_plans_users_ck CHECK (max_staff_users IS NULL OR max_staff_users BETWEEN 1 AND 1000),
    CONSTRAINT subscription_plans_default_active_ck CHECK (NOT is_default OR active)
);
-- No máximo um plano padrão (o atribuído a novas barbearias).
CREATE UNIQUE INDEX subscription_plans_single_default_ux ON subscription_plans (is_default) WHERE is_default;

-- Plano inicial sem limites, para que as barbearias existentes tenham assinatura.
-- Nome, preço e limites comerciais são definidos pela plataforma no painel.
INSERT INTO subscription_plans (id, code, name, description, is_default)
VALUES (gen_random_uuid(), 'padrao', 'Padrão', 'Plano inicial, sem limites. Ajuste no painel da plataforma.', true);

-- -----------------------------------------------------------------------------
-- Assinatura atual de cada barbearia (uma por tenant; o histórico fica na auditoria).
-- -----------------------------------------------------------------------------
CREATE TABLE tenant_subscriptions (
    id                  uuid         PRIMARY KEY,
    tenant_id           uuid         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    plan_id             uuid         NOT NULL REFERENCES subscription_plans (id),
    status              varchar(20)  NOT NULL,
    started_at          timestamptz  NOT NULL DEFAULT now(),
    trial_ends_at       date,
    current_period_end  date,
    notes               varchar(500),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    version             bigint       NOT NULL DEFAULT 0,
    CONSTRAINT tenant_subscriptions_tenant_uk UNIQUE (tenant_id),
    CONSTRAINT tenant_subscriptions_status_ck
        CHECK (status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'SUSPENDED', 'CANCELLED'))
);
CREATE INDEX tenant_subscriptions_plan_ix ON tenant_subscriptions (plan_id);

INSERT INTO tenant_subscriptions (id, tenant_id, plan_id, status, started_at)
SELECT gen_random_uuid(), t.id, p.id, 'ACTIVE', t.created_at
FROM tenants t CROSS JOIN subscription_plans p
WHERE p.is_default;

ALTER TABLE tenant_subscriptions ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON tenant_subscriptions
    USING (app_is_system() OR tenant_id = app_current_tenant())
    WITH CHECK (app_is_system() OR tenant_id = app_current_tenant());

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${app_role};
REVOKE ALL ON flyway_schema_history FROM ${app_role};
