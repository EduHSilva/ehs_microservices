-- V5: cotas mensais de estudo e créditos avulsos (ledger + saldo).

CREATE TABLE study_monthly_usage (
    id            uuid NOT NULL,
    user_id       uuid NOT NULL,
    feature       varchar(40) NOT NULL,
    usage_month   varchar(7) NOT NULL,
    used_count    integer NOT NULL DEFAULT 0,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_study_monthly_usage PRIMARY KEY (id),
    CONSTRAINT uk_study_monthly_usage_user_feature_month UNIQUE (user_id, feature, usage_month),
    CONSTRAINT study_monthly_usage_used_check CHECK (used_count >= 0),
    CONSTRAINT study_monthly_usage_month_check CHECK (usage_month ~ '^[0-9]{4}-[0-9]{2}$')
);

CREATE INDEX idx_study_monthly_usage_user_month ON study_monthly_usage (user_id, usage_month);

CREATE TABLE study_credit_accounts (
    user_id       uuid NOT NULL,
    balance       integer NOT NULL DEFAULT 0,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_study_credit_accounts PRIMARY KEY (user_id),
    CONSTRAINT study_credit_accounts_balance_check CHECK (balance >= 0)
);

CREATE TABLE study_credit_ledger (
    id            uuid NOT NULL,
    user_id       uuid NOT NULL,
    delta         integer NOT NULL,
    type          varchar(20) NOT NULL,
    feature       varchar(40),
    purchase_id   uuid,
    created_date  timestamp(6),
    CONSTRAINT pk_study_credit_ledger PRIMARY KEY (id),
    CONSTRAINT uk_study_credit_ledger_purchase UNIQUE (purchase_id),
    CONSTRAINT study_credit_ledger_type_check CHECK (type IN ('PURCHASE', 'CONSUME')),
    CONSTRAINT study_credit_ledger_delta_check CHECK (delta <> 0)
);

CREATE INDEX idx_study_credit_ledger_user ON study_credit_ledger (user_id, created_date DESC);
