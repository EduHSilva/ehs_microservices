-- V1: schema inicial do serviço users.
-- A partir daqui o schema é versionado pelo Flyway; novas mudanças entram em V2, V3...

CREATE TABLE companies (
    id            uuid NOT NULL,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    name          varchar(255),
    status        varchar(255),
    owner_id      uuid,
    CONSTRAINT pk_companies PRIMARY KEY (id),
    CONSTRAINT uk_companies_owner UNIQUE (owner_id),
    CONSTRAINT companies_status_check CHECK (status IS NULL OR status IN ('ACTIVE', 'INACTIVE', 'DELETED'))
);

CREATE TABLE users (
    id             uuid NOT NULL,
    created_date   timestamp(6),
    updated_date   timestamp(6),
    last_login     timestamp(6),
    username       varchar(255),
    email          varchar(255),
    password       varchar(255),
    status         varchar(255),
    token_version  integer NOT NULL DEFAULT 0,
    company_id     uuid,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT users_status_check CHECK (status IS NULL OR status IN ('OK', 'WAITING_CONFIRMATION', 'DELETED', 'BLOCKED'))
);

CREATE TABLE user_roles (
    user_id uuid NOT NULL,
    roles   varchar(255),
    CONSTRAINT user_roles_role_check CHECK (roles IS NULL OR roles IN (
        'ADMIN', 'BUDGETS', 'FINANCES', 'HEALTH_USER',
        'HEALTH_PERSONAL', 'HEALTH_NUTRITIONIST', 'STUDY'
    ))
);

ALTER TABLE users
    ADD CONSTRAINT fk_users_company FOREIGN KEY (company_id) REFERENCES companies (id);

ALTER TABLE companies
    ADD CONSTRAINT fk_companies_owner FOREIGN KEY (owner_id) REFERENCES users (id);

ALTER TABLE user_roles
    ADD CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id);

CREATE INDEX idx_users_company ON users (company_id);
CREATE INDEX idx_user_roles_user ON user_roles (user_id);
