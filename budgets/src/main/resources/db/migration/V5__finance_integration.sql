-- V5: integração de orçamentos pagos com o Finanças e detalhamento de taxa do link.
ALTER TABLE budgets ADD COLUMN payment_base_amount_cents bigint;
ALTER TABLE budgets ADD COLUMN payment_fee_amount_cents bigint NOT NULL DEFAULT 0;

UPDATE budgets
SET payment_base_amount_cents = payment_amount_cents
WHERE payment_amount_cents IS NOT NULL;

ALTER TABLE budgets ADD CONSTRAINT budgets_payment_base_amount_check
    CHECK (payment_base_amount_cents IS NULL OR payment_base_amount_cents > 0);
ALTER TABLE budgets ADD CONSTRAINT budgets_payment_fee_amount_check
    CHECK (payment_fee_amount_cents >= 0);
ALTER TABLE budgets ADD CONSTRAINT budgets_payment_split_check
    CHECK (payment_amount_cents IS NULL
        OR payment_base_amount_cents IS NULL
        OR payment_amount_cents = payment_base_amount_cents + payment_fee_amount_cents);

ALTER TABLE budgets ADD COLUMN finance_sync_status varchar(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE budgets ADD COLUMN finance_transaction_id uuid;
ALTER TABLE budgets ADD COLUMN finance_sync_error varchar(500);
ALTER TABLE budgets ADD COLUMN finance_synced_at timestamp with time zone;

ALTER TABLE budgets ADD CONSTRAINT budgets_finance_sync_status_check
    CHECK (finance_sync_status IN ('NONE', 'SYNCED', 'FAILED', 'SKIPPED'));

CREATE TABLE finance_settings (
    user_id       uuid NOT NULL,
    sync_enabled  boolean NOT NULL DEFAULT false,
    account_id    varchar(80),
    category_id   uuid,
    created_at    timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_finance_settings PRIMARY KEY (user_id)
);
