-- V1: schema inicial do serviço fitness (banco "health").
-- Antes era criado pelo GORM AutoMigrate; agora é versionado por este runner.
-- Equivalente ao schema que o AutoMigrate gerava + as migrações de ownership/técnicas.

-- ---------------------------------------------------------------------------
-- Catálogo de exercícios
-- ---------------------------------------------------------------------------
CREATE TABLE exercises (
    id               bigserial PRIMARY KEY,
    created_at       timestamptz,
    updated_at       timestamptz,
    deleted_at       timestamptz,
    name             text,
    name_pt          text,
    body_part        text,
    instructions     varchar(1000),
    instructions_pt  varchar(1000),
    external_id      text UNIQUE,
    target           text,
    image_url        varchar(1000),
    author_id        text
);

CREATE INDEX idx_exercises_deleted_at ON exercises (deleted_at);
CREATE INDEX idx_exercises_author_id ON exercises (author_id);

-- ---------------------------------------------------------------------------
-- Treinos
-- ---------------------------------------------------------------------------
CREATE TABLE workouts (
    id           bigserial PRIMARY KEY,
    created_at   timestamptz,
    updated_at   timestamptz,
    deleted_at   timestamptz,
    name         text,
    student_id   uuid NOT NULL,
    author_id    uuid NOT NULL,
    day_of_week  bigint CHECK (day_of_week BETWEEN 0 AND 7)
);

CREATE INDEX idx_workouts_deleted_at ON workouts (deleted_at);
CREATE UNIQUE INDEX idx_workouts_student_day
    ON workouts (student_id, day_of_week)
    WHERE day_of_week > 0 AND deleted_at IS NULL;

CREATE TABLE exercise_workouts (
    id                  bigserial PRIMARY KEY,
    created_at          timestamptz,
    updated_at          timestamptz,
    deleted_at          timestamptz,
    workout_id          bigint,
    exercise_id         bigint,
    series              bigint,
    "load"              decimal,
    rest_seconds        bigint,
    repetitions         bigint,
    duration_seconds    bigint,
    notes               text,
    position            bigint,
    technique           varchar(20) NOT NULL DEFAULT '',
    technique_sets      bigint NOT NULL DEFAULT 0,
    drop_percent        bigint NOT NULL DEFAULT 0,
    rest_pause_seconds  bigint NOT NULL DEFAULT 0,
    rest_pause_reps     bigint NOT NULL DEFAULT 0,
    technique_group     bigint NOT NULL DEFAULT 0
);

CREATE INDEX idx_exercise_workouts_deleted_at ON exercise_workouts (deleted_at);
CREATE INDEX idx_exercise_workouts_position ON exercise_workouts (position);
CREATE INDEX idx_exercise_workouts_technique_group ON exercise_workouts (technique_group);
CREATE INDEX idx_exercise_workouts_workout_id ON exercise_workouts (workout_id);
CREATE INDEX idx_exercise_workouts_exercise_id ON exercise_workouts (exercise_id);

-- ---------------------------------------------------------------------------
-- Dieta
-- ---------------------------------------------------------------------------
CREATE TABLE foods (
    id               bigserial PRIMARY KEY,
    created_at       timestamptz,
    updated_at       timestamptz,
    deleted_at       timestamptz,
    code             varchar(20) UNIQUE,
    name             varchar(255) NOT NULL,
    portion_label    varchar(40),
    portion_grams    numeric(8, 2),
    calories         numeric(8, 2),
    protein          numeric(8, 2),
    carbs            numeric(8, 2),
    fat              numeric(8, 2),
    fiber            numeric(8, 2),
    water            numeric(8, 2),
    sodium           numeric(8, 2),
    cholesterol      numeric(8, 2),
    saturated_fat    numeric(8, 2),
    monounsat_fat    numeric(8, 2),
    polyunsat_fat    numeric(8, 2),
    trans_fat        numeric(8, 2),
    calcium          numeric(8, 2),
    iron             numeric(8, 2),
    magnesium        numeric(8, 2),
    phosphor         numeric(8, 2),
    potassium        numeric(8, 2),
    zinc             numeric(8, 2),
    vitamin_a        numeric(8, 2),
    vitamin_c        numeric(8, 2),
    vitamin_d        numeric(8, 2),
    vitamin_e        numeric(8, 2),
    b1               numeric(8, 2),
    b2               numeric(8, 2),
    b6               numeric(8, 2),
    b12              numeric(8, 2),
    available_carbs  decimal,
    ash              decimal,
    alcohol          decimal,
    added_sugar      decimal,
    added_salt       decimal,
    selenium         decimal,
    copper           decimal,
    niacin           decimal,
    folate           decimal,
    energy_kj        decimal
);

CREATE INDEX idx_foods_deleted_at ON foods (deleted_at);
CREATE INDEX idx_foods_name ON foods (name);

CREATE TABLE meals (
    id          bigserial PRIMARY KEY,
    created_at  timestamptz,
    updated_at  timestamptz,
    deleted_at  timestamptz,
    name        text,
    hour        text,
    student_id  uuid NOT NULL,
    author_id   uuid NOT NULL
);

CREATE INDEX idx_meals_deleted_at ON meals (deleted_at);
CREATE INDEX idx_meals_student_id ON meals (student_id);

CREATE TABLE meal_foods (
    id           bigserial PRIMARY KEY,
    created_at   timestamptz,
    updated_at   timestamptz,
    deleted_at   timestamptz,
    meal_food    bigint,
    quantity     bigint,
    observation  text,
    meal_id      bigint
);

CREATE INDEX idx_meal_foods_deleted_at ON meal_foods (deleted_at);
CREATE INDEX idx_meal_foods_meal_id ON meal_foods (meal_id);
CREATE INDEX idx_meal_foods_meal_food ON meal_foods (meal_food);

-- ---------------------------------------------------------------------------
-- Configuração e histórico diário
-- ---------------------------------------------------------------------------
CREATE TABLE user_configs (
    id            bigserial PRIMARY KEY,
    created_at    timestamptz,
    updated_at    timestamptz,
    deleted_at    timestamptz,
    user_id       uuid NOT NULL,
    show_creatine boolean,
    daily_cardio  decimal,
    show_workout  boolean
);

CREATE INDEX idx_user_configs_deleted_at ON user_configs (deleted_at);

CREATE TABLE histories (
    id          bigserial PRIMARY KEY,
    created_at  timestamptz,
    updated_at  timestamptz,
    deleted_at  timestamptz,
    user_id     uuid NOT NULL,
    event_date  date NOT NULL,
    creatine    boolean,
    cardio      decimal,
    trained     boolean
);

CREATE INDEX idx_histories_deleted_at ON histories (deleted_at);
CREATE INDEX idx_histories_user_id ON histories (user_id);
CREATE INDEX idx_histories_event_date ON histories (event_date);

-- ---------------------------------------------------------------------------
-- Vínculo aluno <-> profissional
-- ---------------------------------------------------------------------------
CREATE TABLE student_professionals (
    id               bigserial PRIMARY KEY,
    created_at       timestamptz,
    updated_at       timestamptz,
    deleted_at       timestamptz,
    student_id       uuid,
    professional_id  uuid NOT NULL,
    domain           varchar(20) NOT NULL,
    goal             varchar(255),
    status           varchar(20) NOT NULL,
    invited_email    varchar(255) NOT NULL,
    student_name     varchar(255),
    token            varchar(64) NOT NULL UNIQUE,
    expires_at       timestamptz NOT NULL,
    accepted_at      timestamptz,
    ended_at         timestamptz,
    ended_by         varchar(20)
);

CREATE INDEX idx_student_professionals_deleted_at ON student_professionals (deleted_at);
CREATE INDEX idx_student_professionals_student_id ON student_professionals (student_id);
CREATE INDEX idx_student_professionals_professional_id ON student_professionals (professional_id);
CREATE INDEX idx_student_professionals_domain ON student_professionals (domain);
CREATE INDEX idx_student_professionals_status ON student_professionals (status);
CREATE INDEX idx_student_professionals_invited_email ON student_professionals (invited_email);
CREATE UNIQUE INDEX idx_links_student_domain_active
    ON student_professionals (student_id, domain)
    WHERE status = 'ACTIVE';

-- ---------------------------------------------------------------------------
-- Registro de treinos concluídos e mudanças de carga
-- ---------------------------------------------------------------------------
CREATE TABLE workout_logs (
    id             bigserial PRIMARY KEY,
    created_at     timestamptz,
    updated_at     timestamptz,
    deleted_at     timestamptz,
    student_id     uuid NOT NULL,
    event_date     date NOT NULL,
    workout_id     bigint,
    workout_name   text,
    completed_at   timestamptz,
    cardio_minutes decimal,
    notes          varchar(500),
    author_id      uuid NOT NULL
);

CREATE INDEX idx_workout_logs_deleted_at ON workout_logs (deleted_at);
CREATE INDEX idx_workout_logs_workout_id ON workout_logs (workout_id);
CREATE UNIQUE INDEX idx_workout_logs_student_date
    ON workout_logs (student_id, event_date)
    WHERE deleted_at IS NULL;

CREATE TABLE load_changes (
    id          bigserial PRIMARY KEY,
    created_at  timestamptz,
    student_id  uuid NOT NULL,
    workout_id  bigint NOT NULL,
    exercise_id bigint NOT NULL,
    "load"      decimal,
    event_date  date NOT NULL,
    author_id   uuid NOT NULL
);

CREATE INDEX idx_load_changes_lookup ON load_changes (student_id, workout_id, exercise_id);
CREATE INDEX idx_load_changes_event_date ON load_changes (event_date);

-- ---------------------------------------------------------------------------
-- Planos de treino (periodização)
-- ---------------------------------------------------------------------------
CREATE TABLE training_plans (
    id              bigserial PRIMARY KEY,
    created_at      timestamptz,
    updated_at      timestamptz,
    deleted_at      timestamptz,
    name            varchar(120) NOT NULL,
    student_id      uuid NOT NULL,
    author_id       uuid NOT NULL,
    start_date      date NOT NULL,
    duration_weeks  bigint NOT NULL,
    status          varchar(12) NOT NULL,
    ended_at        timestamptz
);

CREATE INDEX idx_training_plans_deleted_at ON training_plans (deleted_at);
CREATE INDEX idx_training_plans_student_id ON training_plans (student_id);
CREATE INDEX idx_training_plans_status ON training_plans (status);
CREATE UNIQUE INDEX idx_training_plans_student_active
    ON training_plans (student_id, status)
    WHERE status = 'ACTIVE' AND deleted_at IS NULL;

CREATE TABLE training_plan_phases (
    id                       bigserial PRIMARY KEY,
    created_at               timestamptz,
    updated_at               timestamptz,
    deleted_at               timestamptz,
    plan_id                  bigint NOT NULL,
    type                     varchar(20) NOT NULL,
    position                 bigint NOT NULL,
    duration_weeks           bigint NOT NULL,
    load_adjustment_percent  bigint NOT NULL DEFAULT 0,
    notes                    varchar(255)
);

CREATE INDEX idx_training_plan_phases_deleted_at ON training_plan_phases (deleted_at);
CREATE INDEX idx_training_plan_phases_plan_id ON training_plan_phases (plan_id);

CREATE TABLE training_plan_phase_workouts (
    id          bigserial PRIMARY KEY,
    created_at  timestamptz,
    updated_at  timestamptz,
    deleted_at  timestamptz,
    phase_id    bigint NOT NULL,
    workout_id  bigint NOT NULL
);

CREATE INDEX idx_training_plan_phase_workouts_deleted_at ON training_plan_phase_workouts (deleted_at);
CREATE INDEX idx_training_plan_phase_workouts_phase_id ON training_plan_phase_workouts (phase_id);
CREATE INDEX idx_training_plan_phase_workouts_workout_id ON training_plan_phase_workouts (workout_id);

-- ---------------------------------------------------------------------------
-- Chaves estrangeiras
-- ---------------------------------------------------------------------------
ALTER TABLE exercise_workouts
    ADD CONSTRAINT fk_exercise_workouts_workout FOREIGN KEY (workout_id) REFERENCES workouts (id);
ALTER TABLE exercise_workouts
    ADD CONSTRAINT fk_exercise_workouts_exercise FOREIGN KEY (exercise_id) REFERENCES exercises (id);

ALTER TABLE meal_foods
    ADD CONSTRAINT fk_meal_foods_meal FOREIGN KEY (meal_id) REFERENCES meals (id);
ALTER TABLE meal_foods
    ADD CONSTRAINT fk_meal_foods_food FOREIGN KEY (meal_food) REFERENCES foods (id);

ALTER TABLE training_plan_phases
    ADD CONSTRAINT fk_training_plan_phases_plan FOREIGN KEY (plan_id) REFERENCES training_plans (id);
ALTER TABLE training_plan_phase_workouts
    ADD CONSTRAINT fk_training_plan_phase_workouts_phase FOREIGN KEY (phase_id) REFERENCES training_plan_phases (id);
