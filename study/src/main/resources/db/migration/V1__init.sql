-- V1: schema inicial do serviço study.
-- A partir daqui o schema é versionado pelo Flyway; novas mudanças entram em V2, V3...

CREATE TABLE focus_sessions (
    id            uuid NOT NULL,
    minutes       integer NOT NULL,
    title         varchar(255) NOT NULL,
    user_id       uuid,
    completed_at  timestamp(6),
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_focus_sessions PRIMARY KEY (id)
);

CREATE TABLE folders (
    id            uuid NOT NULL,
    name          varchar(255) NOT NULL,
    user_id       uuid,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_folders PRIMARY KEY (id)
);

CREATE TABLE notes (
    id            uuid NOT NULL,
    title         varchar(255) NOT NULL,
    content       text NOT NULL,
    user_id       uuid,
    folder_id     uuid,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_notes PRIMARY KEY (id)
);

CREATE TABLE projects (
    id            uuid NOT NULL,
    title         varchar(255) NOT NULL,
    status        varchar(255) NOT NULL,
    advisor       varchar(255),
    link          varchar(255),
    user_id       uuid,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT projects_status_check CHECK (status IN ('WAITING', 'WORKING', 'DONE'))
);

CREATE TABLE project_stages (
    id            uuid NOT NULL,
    project_id    uuid NOT NULL,
    name          varchar(255) NOT NULL,
    done          boolean NOT NULL,
    user_id       uuid,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_project_stages PRIMARY KEY (id)
);

CREATE TABLE project_versions (
    id            uuid NOT NULL,
    project_id    uuid NOT NULL,
    title         varchar(255) NOT NULL,
    user_id       uuid,
    due_date      timestamp(6),
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_project_versions PRIMARY KEY (id)
);

ALTER TABLE notes
    ADD CONSTRAINT fk_notes_folder FOREIGN KEY (folder_id) REFERENCES folders (id);

ALTER TABLE project_stages
    ADD CONSTRAINT fk_project_stages_project FOREIGN KEY (project_id) REFERENCES projects (id);

ALTER TABLE project_versions
    ADD CONSTRAINT fk_project_versions_project FOREIGN KEY (project_id) REFERENCES projects (id);
