-- V3: gera approval_token para orçamentos criados antes do link público.
-- A coluna é unique; a geração preguiçosa no update continua como fallback.
UPDATE budgets
SET approval_token = gen_random_uuid()
WHERE approval_token IS NULL;
