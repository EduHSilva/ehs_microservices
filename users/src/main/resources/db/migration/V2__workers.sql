-- V2: cadastro de funcionários/ajudantes/terceiros (workers) do usuário.
-- CPF é armazenado somente com 11 dígitos; exclusão é lógica (status = 'DELETED').
-- Sem FK para users (mesmo padrão das outras tabelas de produto; evita problemas
-- com soft delete/purga).

CREATE TABLE workers (
    id            uuid NOT NULL,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    name          varchar(255) NOT NULL,
    email         varchar(255) NOT NULL,
    phone         varchar(255) NOT NULL,
    cpf           varchar(11) NOT NULL,
    type          varchar(20) NOT NULL,
    status        varchar(20) NOT NULL,
    user_id       uuid NOT NULL,
    CONSTRAINT pk_workers PRIMARY KEY (id),
    CONSTRAINT workers_type_check CHECK (type IN ('FUNCIONARIO', 'AJUDANTE', 'TERCEIRO')),
    CONSTRAINT workers_status_check CHECK (status IN ('ACTIVE', 'DELETED'))
);

CREATE INDEX idx_workers_user ON workers (user_id);
CREATE UNIQUE INDEX uk_workers_user_cpf_active ON workers (user_id, cpf) WHERE status <> 'DELETED';
