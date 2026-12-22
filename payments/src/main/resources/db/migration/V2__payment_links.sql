-- V2: links de pagamento Stripe e idempotência de webhooks.
-- Nenhum dado de cartão é armazenado: apenas metadados do link, status e valores.

CREATE TABLE payment_links (
    id                     uuid NOT NULL,
    budget_id              uuid NOT NULL,
    user_id                uuid NOT NULL,
    approval_token         uuid,
    client_name            varchar(255),
    client_email           varchar(255),
    stripe_payment_link_id varchar(255) NOT NULL,
    url                    text NOT NULL,
    amount_cents           bigint NOT NULL,
    currency               varchar(3) NOT NULL DEFAULT 'BRL',
    status                 varchar(20) NOT NULL,
    paid_at                timestamp with time zone,
    created_date           timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date           timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_payment_links PRIMARY KEY (id),
    CONSTRAINT uk_payment_links_stripe_id UNIQUE (stripe_payment_link_id),
    CONSTRAINT payment_links_amount_check CHECK (amount_cents > 0),
    CONSTRAINT payment_links_currency_check CHECK (currency = 'BRL'),
    CONSTRAINT payment_links_status_check CHECK (status IN ('ACTIVE', 'PAID', 'CANCELED', 'EXPIRED'))
);

CREATE INDEX idx_payment_links_budget ON payment_links (budget_id);
CREATE INDEX idx_payment_links_user ON payment_links (user_id);

CREATE TABLE payment_webhook_events (
    event_id     varchar(255) NOT NULL,
    event_type   varchar(100) NOT NULL,
    processed_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_payment_webhook_events PRIMARY KEY (event_id)
);
