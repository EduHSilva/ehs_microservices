-- V4: compras de crédito avulso de estudo (R$ 5,00 via Stripe Payment Link).

CREATE TABLE study_credit_purchases (
    id                      uuid NOT NULL,
    user_id                 uuid NOT NULL,
    stripe_payment_link_id  varchar(255) NOT NULL,
    url                     text NOT NULL,
    amount_cents            bigint NOT NULL,
    currency                varchar(3) NOT NULL DEFAULT 'BRL',
    status                  varchar(20) NOT NULL DEFAULT 'PENDING',
    paid_at                 timestamp with time zone,
    created_date            timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date            timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_study_credit_purchases PRIMARY KEY (id),
    CONSTRAINT uk_study_credit_purchases_stripe_id UNIQUE (stripe_payment_link_id),
    CONSTRAINT study_credit_purchases_amount_check CHECK (amount_cents > 0),
    CONSTRAINT study_credit_purchases_currency_check CHECK (currency = 'BRL'),
    CONSTRAINT study_credit_purchases_status_check CHECK (status IN ('PENDING', 'PAID', 'EXPIRED', 'CANCELED'))
);

CREATE INDEX idx_study_credit_purchases_user ON study_credit_purchases (user_id);
CREATE INDEX idx_study_credit_purchases_status_created ON study_credit_purchases (status, created_date);
