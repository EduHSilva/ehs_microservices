-- V1: schema inicial do serviço tasks.
-- A partir daqui o schema é versionado pelo Flyway; novas mudanças entram em V2, V3...

CREATE TABLE tasks (
    id                       uuid NOT NULL,
    created_date             timestamp(6),
    updated_date             timestamp(6),
    title                    varchar(255),
    details                  text,
    start_date               timestamp(6),
    due_date                 timestamp(6),
    type                     varchar(255),
    status                   varchar(255),
    source                   varchar(255) NOT NULL DEFAULT 'STUDY',
    priority                 varchar(255) NOT NULL DEFAULT 'MEDIUM',
    client_id                uuid,
    completed_date           date,
    recurrence_days          varchar(32),
    recurrence_day_of_month  integer,
    weekly_goal              integer,
    project_id               uuid,
    stage_id                 uuid,
    user_id                  uuid,
    CONSTRAINT pk_tasks PRIMARY KEY (id),
    CONSTRAINT tasks_type_check CHECK (type IS NULL OR type IN (
        'UNIQUE', 'DAILY', 'WEEKLY', 'MONTHLY', 'WEEKLY_GOAL'
    )),
    CONSTRAINT tasks_status_check CHECK (status IS NULL OR status IN (
        'PENDING', 'WORKING', 'DONE', 'DELAYED', 'DELETED'
    )),
    CONSTRAINT tasks_source_check CHECK (source IN ('STUDY', 'BUDGETS')),
    CONSTRAINT tasks_priority_check CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH'))
);

CREATE TABLE task_completions (
    id               uuid NOT NULL,
    task_id          uuid NOT NULL,
    completion_date  date NOT NULL,
    completed_at     timestamp(6),
    CONSTRAINT pk_task_completions PRIMARY KEY (id),
    CONSTRAINT uk_task_completion_day UNIQUE (task_id, completion_date)
);

ALTER TABLE task_completions
    ADD CONSTRAINT fk_task_completions_task FOREIGN KEY (task_id) REFERENCES tasks (id);

CREATE INDEX idx_task_completions_task ON task_completions (task_id);
