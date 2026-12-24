-- V4: histórico de simulados e tentativas do usuário.

CREATE TABLE simulations (
    id              uuid NOT NULL,
    user_id         uuid NOT NULL,
    title           varchar(255) NOT NULL,
    difficulty      varchar(16) NOT NULL,
    question_count  integer NOT NULL,
    questions       text NOT NULL,
    created_date    timestamp(6),
    updated_date    timestamp(6),
    CONSTRAINT pk_simulations PRIMARY KEY (id),
    CONSTRAINT simulations_difficulty_check CHECK (difficulty IN ('easy', 'medium', 'hard')),
    CONSTRAINT simulations_question_count_check CHECK (question_count > 0)
);

CREATE INDEX idx_simulations_user_created ON simulations (user_id, created_date DESC);

CREATE TABLE simulation_attempts (
    id             uuid NOT NULL,
    simulation_id  uuid NOT NULL,
    user_id        uuid NOT NULL,
    correct        integer NOT NULL,
    total          integer NOT NULL,
    answers        text NOT NULL,
    submitted_at   timestamp(6) NOT NULL,
    created_date   timestamp(6),
    updated_date   timestamp(6),
    CONSTRAINT pk_simulation_attempts PRIMARY KEY (id),
    CONSTRAINT fk_simulation_attempts_simulation FOREIGN KEY (simulation_id) REFERENCES simulations (id) ON DELETE CASCADE,
    CONSTRAINT simulation_attempts_score_check CHECK (correct >= 0 AND total > 0 AND correct <= total)
);

CREATE INDEX idx_simulation_attempts_simulation ON simulation_attempts (simulation_id, submitted_at DESC);
CREATE INDEX idx_simulation_attempts_user ON simulation_attempts (user_id);
