-- V2: cobrança por link de pagamento (orquestrada pelo budgets).
-- Nenhum dado de cartão é armazenado; apenas URL, status e valor do link.

ALTER TABLE budgets ADD COLUMN payment_url text;
ALTER TABLE budgets ADD COLUMN payment_status varchar(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE budgets ADD COLUMN payment_link_id varchar(255);
ALTER TABLE budgets ADD COLUMN payment_amount_cents bigint;
ALTER TABLE budgets ADD COLUMN paid_at timestamp with time zone;

ALTER TABLE budgets ADD CONSTRAINT budgets_payment_status_check
    CHECK (payment_status IN ('NONE', 'PENDING', 'PAID', 'CANCELED', 'EXPIRED'));
ALTER TABLE budgets ADD CONSTRAINT budgets_payment_amount_check
    CHECK (payment_amount_cents IS NULL OR payment_amount_cents > 0);
