-- V3: fundação de assinaturas (catálogo de planos, Customer Stripe por usuário e assinaturas).
-- Nenhum dado de cartão é armazenado: apenas ids opacos do Stripe, plano, ciclo, status e datas.

CREATE TABLE plans (
    code                  varchar(40) NOT NULL,
    name                  varchar(120) NOT NULL,
    description           varchar(255),
    price_monthly_cents   bigint NOT NULL,
    price_quarterly_cents bigint NOT NULL,
    price_yearly_cents    bigint NOT NULL,
    trial_days            integer NOT NULL DEFAULT 3,
    entitled_apps         varchar(255) NOT NULL,
    active                boolean NOT NULL DEFAULT true,
    sort_order            integer NOT NULL DEFAULT 0,
    created_date          timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date          timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_plans PRIMARY KEY (code),
    CONSTRAINT plans_price_monthly_check CHECK (price_monthly_cents > 0),
    CONSTRAINT plans_price_quarterly_check CHECK (price_quarterly_cents > 0),
    CONSTRAINT plans_price_yearly_check CHECK (price_yearly_cents > 0),
    CONSTRAINT plans_trial_days_check CHECK (trial_days >= 0)
);

INSERT INTO plans (code, name, description, price_monthly_cents, price_quarterly_cents,
                   price_yearly_cents, trial_days, entitled_apps, active, sort_order)
VALUES
    ('FINANCES', 'Finanças',
     'Finanças pago: contas e cartões ilimitados, convites, transferências e importação de extrato.',
     2000, 5700, 21600, 3, 'FINANCES', true, 1),
    ('BUDGETS', 'Orçamentos',
     'Orçamentos pago com Finanças pago incluído (combo).',
     3000, 8550, 32400, 3, 'FINANCES,BUDGETS', true, 2),
    ('ALL', 'Tudo',
     'Finanças pago, Orçamentos pago e Fitness completo (Estudos fora).',
     6000, 17100, 64800, 3, 'FINANCES,BUDGETS,FITNESS', true, 3);

CREATE TABLE stripe_customers (
    id                 uuid NOT NULL,
    user_id            uuid NOT NULL,
    stripe_customer_id varchar(255) NOT NULL,
    created_date       timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date       timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_stripe_customers PRIMARY KEY (id),
    CONSTRAINT uk_stripe_customers_user_id UNIQUE (user_id),
    CONSTRAINT uk_stripe_customers_stripe_id UNIQUE (stripe_customer_id)
);

CREATE TABLE subscriptions (
    id                         uuid NOT NULL,
    user_id                    uuid NOT NULL,
    plan_code                  varchar(40) NOT NULL,
    cycle                      varchar(20) NOT NULL,
    status                     varchar(20) NOT NULL,
    stripe_customer_id         varchar(255),
    stripe_subscription_id     varchar(255),
    stripe_checkout_session_id varchar(255),
    stripe_status              varchar(40),
    current_period_start       timestamp with time zone,
    current_period_end         timestamp with time zone,
    grace_until                timestamp with time zone,
    cancel_at_period_end       boolean NOT NULL DEFAULT false,
    trial_end                  timestamp with time zone,
    checkout_expires_at        timestamp with time zone,
    created_date               timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date               timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_subscriptions PRIMARY KEY (id),
    CONSTRAINT uk_subscriptions_stripe_subscription_id UNIQUE (stripe_subscription_id),
    CONSTRAINT uk_subscriptions_stripe_checkout_session_id UNIQUE (stripe_checkout_session_id),
    CONSTRAINT fk_subscriptions_plan FOREIGN KEY (plan_code) REFERENCES plans (code),
    CONSTRAINT subscriptions_status_check CHECK (status IN ('PENDING', 'TRIALING', 'ACTIVE', 'GRACE', 'CANCELED')),
    CONSTRAINT subscriptions_cycle_check CHECK (cycle IN ('MONTHLY', 'QUARTERLY', 'YEARLY'))
);

CREATE INDEX idx_subscriptions_user ON subscriptions (user_id);
CREATE INDEX idx_subscriptions_customer ON subscriptions (stripe_customer_id);
CREATE INDEX idx_subscriptions_status ON subscriptions (status);
CREATE INDEX idx_subscriptions_created ON subscriptions (created_date);
