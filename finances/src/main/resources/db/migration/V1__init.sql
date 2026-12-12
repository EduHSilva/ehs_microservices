-- V1: schema inicial do serviço finances.
-- A partir daqui o schema é versionado pelo Flyway; novas mudanças entram em V2, V3...

CREATE TABLE category (
    id              uuid NOT NULL,
    created_date    timestamp(6),
    updated_date    timestamp(6),
    title           varchar(255),
    status          varchar(255),
    color           varchar(255),
    goal            integer NOT NULL,
    income          boolean NOT NULL DEFAULT false,
    classification  varchar(255),
    default_key     varchar(255),
    customized      boolean NOT NULL DEFAULT false,
    user_id         uuid,
    CONSTRAINT pk_category PRIMARY KEY (id),
    CONSTRAINT category_status_check CHECK (status IS NULL OR status IN ('ACTIVE', 'DELETED')),
    CONSTRAINT category_classification_check CHECK (classification IS NULL OR classification IN (
        'ESSENTIAL', 'RECREATION', 'INVESTMENT'
    ))
);

CREATE TABLE credit_card (
    id            uuid NOT NULL,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    user_id       uuid,
    account_id    varchar(80),
    name          varchar(120),
    card_limit    numeric(19, 4),
    closing_day   integer NOT NULL,
    due_day       integer NOT NULL,
    status        varchar(20) NOT NULL,
    CONSTRAINT pk_credit_card PRIMARY KEY (id),
    CONSTRAINT credit_card_status_check CHECK (status IN ('ACTIVE', 'DELETED'))
);

CREATE INDEX idx_credit_card_account ON credit_card (account_id);

CREATE TABLE finance_account (
    id                    varchar(80) NOT NULL,
    owner_id              uuid NOT NULL,
    name                  varchar(120) NOT NULL,
    type                  varchar(2) NOT NULL,
    opening_balance       numeric(19, 4) NOT NULL DEFAULT 0,
    currency              varchar(3) NOT NULL DEFAULT 'BRL',
    legacy_data_migrated  boolean NOT NULL,
    CONSTRAINT pk_finance_account PRIMARY KEY (id),
    CONSTRAINT finance_account_type_check CHECK (type IN ('PF', 'PJ'))
);

CREATE INDEX idx_finance_account_owner ON finance_account (owner_id);

CREATE TABLE finance_account_member (
    id           uuid NOT NULL,
    account_id   varchar(80) NOT NULL,
    email        varchar(255) NOT NULL,
    user_id      uuid,
    name         varchar(255),
    status       varchar(20) NOT NULL,
    token        varchar(64),
    expires_at   timestamp(6),
    created_at   timestamp(6) NOT NULL,
    accepted_at  timestamp(6),
    CONSTRAINT pk_finance_account_member PRIMARY KEY (id),
    CONSTRAINT uk_account_member_account_email UNIQUE (account_id, email),
    CONSTRAINT uk_account_member_account_user UNIQUE (account_id, user_id),
    CONSTRAINT uk_account_member_token UNIQUE (token),
    CONSTRAINT finance_account_member_status_check CHECK (status IN (
        'PENDING', 'ACTIVE', 'DECLINED', 'REVOKED', 'EXPIRED'
    ))
);

CREATE INDEX idx_account_member_user ON finance_account_member (user_id, status);

CREATE TABLE monthly_goal (
    id               uuid NOT NULL,
    user_id          uuid NOT NULL,
    account_id       varchar(80) NOT NULL,
    title            varchar(120) NOT NULL,
    mode             varchar(24) NOT NULL,
    amount           numeric(19, 4) NOT NULL,
    initial_balance  numeric(19, 4) DEFAULT 0,
    objective        numeric(19, 4),
    period_month     varchar(7) NOT NULL,
    active           boolean NOT NULL DEFAULT true,
    paused           boolean DEFAULT false,
    reserve          boolean DEFAULT false,
    created_at       timestamp(6) NOT NULL,
    CONSTRAINT pk_monthly_goal PRIMARY KEY (id),
    CONSTRAINT monthly_goal_mode_check CHECK (mode IN ('FIXED', 'PERCENT_INCOME'))
);

CREATE INDEX idx_goal_user_account_period ON monthly_goal (user_id, account_id, period_month);

CREATE TABLE goal_contribution (
    id                 uuid NOT NULL,
    user_id            uuid NOT NULL,
    goal_id            uuid NOT NULL,
    amount             numeric(19, 4) NOT NULL,
    contribution_date  date NOT NULL,
    transaction_id     uuid,
    auto_created       boolean NOT NULL DEFAULT false,
    adjustment         boolean NOT NULL DEFAULT false,
    CONSTRAINT pk_goal_contribution PRIMARY KEY (id),
    CONSTRAINT uk_goal_contribution_transaction UNIQUE (transaction_id)
);

CREATE INDEX idx_contribution_goal_date ON goal_contribution (goal_id, contribution_date);

CREATE TABLE recurrences (
    id              uuid NOT NULL,
    created_date    timestamp(6),
    updated_date    timestamp(6),
    title           varchar(255),
    day             integer NOT NULL,
    "value"         numeric(19, 4),
    income          boolean NOT NULL,
    category_id     uuid,
    type            varchar(255),
    installments    integer,
    payed           integer,
    status          varchar(255),
    user_id         uuid,
    account_id      varchar(80),
    credit_card_id  uuid,
    CONSTRAINT pk_recurrences PRIMARY KEY (id),
    CONSTRAINT recurrences_status_check CHECK (status IS NULL OR status IN (
        'ACTIVE', 'PENDING', 'INACTIVE', 'PAYED', 'DELETED'
    )),
    CONSTRAINT recurrences_type_check CHECK (type IS NULL OR type IN ('INSTALLMENT', 'MONTH'))
);

CREATE INDEX idx_recurrence_user_account ON recurrences (user_id, account_id);

CREATE TABLE "transaction" (
    id                uuid NOT NULL,
    created_date      timestamp(6),
    updated_date      timestamp(6),
    execution_date    timestamp(6),
    title             varchar(255),
    income            boolean NOT NULL DEFAULT false,
    "value"           numeric(19, 4),
    status            varchar(255),
    category_id       uuid,
    recurrence_id     uuid,
    user_id           uuid,
    account_id        varchar(80),
    import_key        varchar(64),
    import_source     varchar(40),
    entry_type        varchar(20) NOT NULL,
    credit_card_id    uuid,
    transfer_id       uuid,
    invoice_due_date  timestamp(6),
    CONSTRAINT pk_transaction PRIMARY KEY (id),
    CONSTRAINT uk_transaction_import UNIQUE (user_id, account_id, import_key),
    CONSTRAINT transaction_status_check CHECK (status IS NULL OR status IN (
        'OK', 'PENDING', 'REVIEW', 'DELAY', 'DELETED'
    )),
    CONSTRAINT transaction_entry_type_check CHECK (entry_type IN (
        'NORMAL', 'CARD', 'TRANSFER', 'INVOICE_PAYMENT'
    ))
);

CREATE INDEX idx_transaction_user_account_date ON "transaction" (user_id, account_id, execution_date);
CREATE INDEX idx_transaction_account_card_date ON "transaction" (account_id, credit_card_id, execution_date);
CREATE INDEX idx_transaction_account_transfer ON "transaction" (account_id, transfer_id);

CREATE TABLE transaction_import_audit (
    id              uuid NOT NULL,
    transaction_id  uuid NOT NULL,
    user_id         uuid NOT NULL,
    event           varchar(16) NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT pk_transaction_import_audit PRIMARY KEY (id)
);

CREATE INDEX idx_import_audit_transaction ON transaction_import_audit (transaction_id, user_id);

CREATE TABLE user_preference (
    user_id                uuid NOT NULL,
    show_business_account  boolean NOT NULL DEFAULT true,
    currency               varchar(3) NOT NULL DEFAULT 'BRL',
    CONSTRAINT pk_user_preference PRIMARY KEY (user_id)
);

ALTER TABLE goal_contribution
    ADD CONSTRAINT fk_goal_contribution_goal FOREIGN KEY (goal_id) REFERENCES monthly_goal (id);

ALTER TABLE recurrences
    ADD CONSTRAINT fk_recurrences_category FOREIGN KEY (category_id) REFERENCES category (id);

ALTER TABLE recurrences
    ADD CONSTRAINT fk_recurrences_credit_card FOREIGN KEY (credit_card_id) REFERENCES credit_card (id);

ALTER TABLE "transaction"
    ADD CONSTRAINT fk_transaction_category FOREIGN KEY (category_id) REFERENCES category (id);

ALTER TABLE "transaction"
    ADD CONSTRAINT fk_transaction_recurrence FOREIGN KEY (recurrence_id) REFERENCES recurrences (id);

ALTER TABLE "transaction"
    ADD CONSTRAINT fk_transaction_credit_card FOREIGN KEY (credit_card_id) REFERENCES credit_card (id);
