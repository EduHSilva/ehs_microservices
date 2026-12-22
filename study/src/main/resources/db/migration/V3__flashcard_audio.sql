-- V3: áudio dos flashcards (apenas metadados; o arquivo fica no Drive do usuário).

CREATE TABLE flashcard_audios (
    id            uuid NOT NULL,
    flashcard_id  uuid NOT NULL,
    user_id       uuid NOT NULL,
    provider      varchar(32) NOT NULL,
    file_id       varchar(255) NOT NULL,
    name          varchar(255) NOT NULL,
    mime_type     varchar(100) NOT NULL,
    size_bytes    bigint NOT NULL,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_flashcard_audios PRIMARY KEY (id),
    CONSTRAINT uq_flashcard_audios_flashcard UNIQUE (flashcard_id),
    CONSTRAINT fk_flashcard_audios_flashcard FOREIGN KEY (flashcard_id) REFERENCES flashcards (id) ON DELETE CASCADE,
    CONSTRAINT flashcard_audios_provider_check CHECK (provider IN ('GOOGLE_DRIVE')),
    CONSTRAINT flashcard_audios_size_check CHECK (size_bytes > 0)
);

CREATE INDEX idx_flashcard_audios_user_id ON flashcard_audios (user_id);
