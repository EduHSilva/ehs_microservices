-- V4: biblioteca de modelos do profissional (snapshot ao aplicar).
-- Modelos são sempre do profissional (author_id) e usam exclusão lógica.

CREATE TABLE workout_templates (
    id           bigserial PRIMARY KEY,
    created_at   timestamptz,
    updated_at   timestamptz,
    deleted_at   timestamptz,
    name         varchar(120) NOT NULL,
    author_id    uuid NOT NULL,
    day_of_week  bigint NOT NULL DEFAULT 0 CHECK (day_of_week BETWEEN 0 AND 7)
);

CREATE INDEX idx_workout_templates_deleted_at ON workout_templates (deleted_at);
CREATE INDEX idx_workout_templates_author_id ON workout_templates (author_id);

CREATE TABLE workout_template_exercises (
    id                  bigserial PRIMARY KEY,
    created_at          timestamptz,
    updated_at          timestamptz,
    deleted_at          timestamptz,
    template_id         bigint NOT NULL,
    exercise_id         bigint NOT NULL,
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

CREATE INDEX idx_workout_template_exercises_deleted_at ON workout_template_exercises (deleted_at);
CREATE INDEX idx_workout_template_exercises_template_id ON workout_template_exercises (template_id);
CREATE INDEX idx_workout_template_exercises_exercise_id ON workout_template_exercises (exercise_id);
CREATE INDEX idx_workout_template_exercises_position ON workout_template_exercises (position);
CREATE INDEX idx_workout_template_exercises_technique_group ON workout_template_exercises (technique_group);

ALTER TABLE workout_template_exercises
    ADD CONSTRAINT fk_workout_template_exercises_template
        FOREIGN KEY (template_id) REFERENCES workout_templates (id),
    ADD CONSTRAINT fk_workout_template_exercises_exercise
        FOREIGN KEY (exercise_id) REFERENCES exercises (id);

CREATE TABLE meal_templates (
    id          bigserial PRIMARY KEY,
    created_at  timestamptz,
    updated_at  timestamptz,
    deleted_at  timestamptz,
    name        varchar(120) NOT NULL,
    hour        text,
    author_id   uuid NOT NULL
);

CREATE INDEX idx_meal_templates_deleted_at ON meal_templates (deleted_at);
CREATE INDEX idx_meal_templates_author_id ON meal_templates (author_id);

CREATE TABLE meal_template_foods (
    id           bigserial PRIMARY KEY,
    created_at   timestamptz,
    updated_at   timestamptz,
    deleted_at   timestamptz,
    template_id  bigint NOT NULL,
    food_id      bigint NOT NULL,
    quantity     bigint,
    observation  text,
    position     bigint NOT NULL DEFAULT 0
);

CREATE INDEX idx_meal_template_foods_deleted_at ON meal_template_foods (deleted_at);
CREATE INDEX idx_meal_template_foods_template_id ON meal_template_foods (template_id);
CREATE INDEX idx_meal_template_foods_food_id ON meal_template_foods (food_id);

ALTER TABLE meal_template_foods
    ADD CONSTRAINT fk_meal_template_foods_template
        FOREIGN KEY (template_id) REFERENCES meal_templates (id),
    ADD CONSTRAINT fk_meal_template_foods_food
        FOREIGN KEY (food_id) REFERENCES foods (id);
