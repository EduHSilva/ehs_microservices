-- V2: integração Strava (OAuth, atividades sincronizadas e cardio automático).
-- `histories.cardio` continua sendo o cardio MANUAL; `strava_cardio` guarda a soma
-- dos minutos de cardio importados do Strava por dia. O total exibido é a soma.

CREATE TABLE strava_connections (
    id                 bigserial PRIMARY KEY,
    created_at         timestamptz,
    updated_at         timestamptz,
    deleted_at         timestamptz,
    user_id            uuid NOT NULL,
    athlete_id         bigint NOT NULL,
    athlete_first_name varchar(255),
    athlete_last_name  varchar(255),
    access_token       text NOT NULL,
    refresh_token      text NOT NULL,
    token_expires_at   timestamptz NOT NULL,
    scope              varchar(255),
    connected_at       timestamptz NOT NULL,
    last_synced_at     timestamptz
);

CREATE INDEX idx_strava_connections_deleted_at ON strava_connections (deleted_at);
CREATE UNIQUE INDEX idx_strava_connections_user_id ON strava_connections (user_id);

CREATE TABLE strava_oauth_states (
    state      varchar(64) PRIMARY KEY,
    user_id    uuid NOT NULL,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_strava_oauth_states_user_id ON strava_oauth_states (user_id);
CREATE INDEX idx_strava_oauth_states_expires_at ON strava_oauth_states (expires_at);

CREATE TABLE strava_activities (
    id                 bigserial PRIMARY KEY,
    created_at         timestamptz,
    updated_at         timestamptz,
    deleted_at         timestamptz,
    user_id            uuid NOT NULL,
    strava_activity_id bigint NOT NULL,
    activity_type      varchar(60) NOT NULL,
    name               varchar(255),
    activity_date      date NOT NULL,
    minutes            numeric(8, 2) NOT NULL DEFAULT 0
);

CREATE INDEX idx_strava_activities_deleted_at ON strava_activities (deleted_at);
CREATE UNIQUE INDEX idx_strava_activities_user_activity
    ON strava_activities (user_id, strava_activity_id);
CREATE INDEX idx_strava_activities_user_date
    ON strava_activities (user_id, activity_date);

ALTER TABLE histories ADD COLUMN strava_cardio decimal NOT NULL DEFAULT 0;
