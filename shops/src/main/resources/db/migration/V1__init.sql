-- V1: schema do serviço shops (produtos, pendências, listas de compras e integração com Finanças).

CREATE TABLE products (
    id          uuid NOT NULL,
    user_id     uuid NOT NULL,
    name        varchar(255) NOT NULL,
    unit        varchar(20) NOT NULL DEFAULT 'un',
    category    varchar(60) NOT NULL DEFAULT 'Outros',
    created_at  timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_products PRIMARY KEY (id),
    CONSTRAINT uk_products_user_name UNIQUE (user_id, name)
);

CREATE INDEX idx_products_user ON products (user_id);

CREATE TABLE pending_items (
    id          uuid NOT NULL,
    user_id     uuid NOT NULL,
    product_id  uuid NOT NULL,
    quantity    numeric(12, 3) NOT NULL,
    created_at  timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_pending_items PRIMARY KEY (id),
    CONSTRAINT pending_items_quantity_check CHECK (quantity > 0),
    CONSTRAINT fk_pending_items_product FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE INDEX idx_pending_items_user ON pending_items (user_id);

CREATE TABLE purchase_lists (
    id                       uuid NOT NULL,
    user_id                  uuid NOT NULL,
    title                    varchar(255) NOT NULL,
    list_date                date NOT NULL,
    store                    varchar(255),
    notes                    varchar(1000),
    created_at               timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at               timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finance_sync_status      varchar(20) NOT NULL DEFAULT 'NONE',
    finance_transaction_id   uuid,
    finance_sync_error       varchar(500),
    finance_synced_at        timestamp with time zone,
    finance_account_id       varchar(80),
    CONSTRAINT pk_purchase_lists PRIMARY KEY (id),
    CONSTRAINT purchase_lists_finance_sync_status_check CHECK (finance_sync_status IN ('NONE', 'SYNCED', 'FAILED', 'SKIPPED'))
);

CREATE INDEX idx_purchase_lists_user_date ON purchase_lists (user_id, list_date);

CREATE TABLE purchase_items (
    id            uuid NOT NULL,
    user_id       uuid NOT NULL,
    list_id       uuid NOT NULL,
    product_id    uuid NOT NULL,
    quantity      numeric(12, 3) NOT NULL,
    unit_price    numeric(14, 2) NOT NULL,
    purchased_at  date NOT NULL,
    created_at    timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_purchase_items PRIMARY KEY (id),
    CONSTRAINT purchase_items_quantity_check CHECK (quantity > 0),
    CONSTRAINT purchase_items_unit_price_check CHECK (unit_price >= 0),
    CONSTRAINT fk_purchase_items_list FOREIGN KEY (list_id) REFERENCES purchase_lists (id),
    CONSTRAINT fk_purchase_items_product FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE INDEX idx_purchase_items_user_product ON purchase_items (user_id, product_id);
CREATE INDEX idx_purchase_items_list ON purchase_items (list_id);

CREATE TABLE finance_settings (
    user_id       uuid NOT NULL,
    sync_enabled  boolean NOT NULL DEFAULT false,
    account_id    varchar(80),
    category_id   uuid,
    created_at    timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_finance_settings PRIMARY KEY (user_id)
);
