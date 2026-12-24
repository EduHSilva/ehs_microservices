-- V4: expiração do link público de aprovação.
-- Orçamentos existentes recebem expiração baseada na validade (validate dias)
-- contada da criação; sem validade definida, usa 30 dias a partir da criação.
ALTER TABLE budgets ADD COLUMN approval_token_expires_at timestamp with time zone;

UPDATE budgets
SET approval_token_expires_at = COALESCE(created_date, CURRENT_TIMESTAMP)
    + make_interval(days => CASE WHEN "validate" > 0 THEN "validate" ELSE 30 END)
WHERE approval_token IS NOT NULL;
