-- V1: schema inicial do serviço budgets.
-- A partir daqui o schema é versionado pelo Flyway; novas mudanças entram em V2, V3...

CREATE TABLE clients (
    id            uuid NOT NULL,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    name          varchar(255),
    email         varchar(255),
    phone         varchar(255),
    status        varchar(255),
    observations  varchar(1000),
    user_id       uuid,
    CONSTRAINT pk_clients PRIMARY KEY (id),
    CONSTRAINT clients_status_check CHECK (status IS NULL OR status IN ('NEW', 'WORKING', 'DONE', 'DELETED'))
);

CREATE TABLE budgets (
    id              uuid NOT NULL,
    created_date    timestamp(6),
    updated_date    timestamp(6),
    title           varchar(255),
    description     varchar(1000),
    terms           varchar(1000),
    observations    varchar(1000),
    "validate"      integer NOT NULL,
    status          varchar(255),
    client_id       uuid,
    user_id         uuid,
    kanban_order    integer,
    approval_token  uuid,
    CONSTRAINT pk_budgets PRIMARY KEY (id),
    CONSTRAINT uk_budgets_approval_token UNIQUE (approval_token),
    CONSTRAINT budgets_status_check CHECK (status IS NULL OR status IN (
        'DRAFT', 'SEND', 'WAITING', 'APPROVED', 'WORKING', 'DONE', 'CANCEL', 'DENY', 'DELETED'
    ))
);

CREATE TABLE item (
    id            uuid NOT NULL,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    name          varchar(255),
    description   varchar(1000),
    quantity      integer,
    price_un      double precision,
    status        varchar(255),
    user_id       uuid,
    budget_id     uuid,
    CONSTRAINT pk_item PRIMARY KEY (id),
    CONSTRAINT item_status_check CHECK (status IS NULL OR status IN ('ACTIVE', 'INACTIVE', 'DELETED'))
);

ALTER TABLE budgets
    ADD CONSTRAINT fk_budgets_client FOREIGN KEY (client_id) REFERENCES clients (id);

ALTER TABLE item
    ADD CONSTRAINT fk_item_budget FOREIGN KEY (budget_id) REFERENCES budgets (id);

CREATE INDEX idx_budgets_client ON budgets (client_id);
CREATE INDEX idx_budgets_user ON budgets (user_id);
CREATE INDEX idx_item_budget ON item (budget_id);
