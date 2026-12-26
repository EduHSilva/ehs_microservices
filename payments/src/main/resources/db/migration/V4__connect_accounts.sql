-- V4: contas Stripe Connect Express (recebimento direto pelo prestador) e taxa embutida nos links.
-- Nenhum dado bancário/cartão é armazenado: apenas status de onboarding e ids opacos do Stripe.

CREATE TABLE connected_accounts (
    id                 uuid NOT NULL,
    user_id            uuid NOT NULL,
    stripe_account_id  varchar(255) NOT NULL,
    charges_enabled    boolean NOT NULL DEFAULT false,
    payouts_enabled    boolean NOT NULL DEFAULT false,
    details_submitted  boolean NOT NULL DEFAULT false,
    requirements_due   text,
    disabled_reason    varchar(255),
    country            varchar(2),
    email              varchar(255),
    created_date       timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date       timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_connected_accounts PRIMARY KEY (id),
    CONSTRAINT uk_connected_accounts_user_id UNIQUE (user_id),
    CONSTRAINT uk_connected_accounts_stripe_id UNIQUE (stripe_account_id)
);

ALTER TABLE payment_links ADD COLUMN base_amount_cents bigint;
ALTER TABLE payment_links ADD COLUMN fee_amount_cents bigint NOT NULL DEFAULT 0;
ALTER TABLE payment_links ADD COLUMN stripe_account_id varchar(255);

UPDATE payment_links SET base_amount_cents = amount_cents WHERE base_amount_cents IS NULL;
ALTER TABLE payment_links ALTER COLUMN base_amount_cents SET NOT NULL;

ALTER TABLE payment_links
    ADD CONSTRAINT payment_links_base_amount_check CHECK (base_amount_cents > 0),
    ADD CONSTRAINT payment_links_fee_amount_check CHECK (fee_amount_cents >= 0),
    ADD CONSTRAINT payment_links_total_amount_check CHECK (amount_cents = base_amount_cents + fee_amount_cents);

CREATE INDEX idx_payment_links_stripe_account ON payment_links (stripe_account_id);
