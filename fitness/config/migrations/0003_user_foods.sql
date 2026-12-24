-- V3: biblioteca pessoal de alimentos.
-- author_id NULL identifica o catálogo global (TACO + complemento); alimentos
-- criados pelo usuário ficam vinculados ao autor e visíveis só para ele.
-- O código do alimento do usuário é gerado no backend no formato "user-<uuid>",
-- por isso a coluna cresce (o catálogo global continua com os codes originais).

ALTER TABLE foods ALTER COLUMN code TYPE varchar(50);

ALTER TABLE foods ADD COLUMN author_id uuid;

CREATE INDEX idx_foods_author_id ON foods (author_id);
