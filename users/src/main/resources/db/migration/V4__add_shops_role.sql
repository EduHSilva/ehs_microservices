-- V4: role da aplicação Compras (shops) no controle de acesso por aplicação.

ALTER TABLE user_roles DROP CONSTRAINT user_roles_role_check;
ALTER TABLE user_roles ADD CONSTRAINT user_roles_role_check CHECK (roles IS NULL OR roles IN (
    'ADMIN', 'BUDGETS', 'FINANCES', 'HEALTH_USER',
    'HEALTH_PERSONAL', 'HEALTH_NUTRITIONIST', 'SHOPS', 'STUDY'
));
