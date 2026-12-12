-- V2: flashcards (repetição espaçada / Anki).

CREATE TABLE flashcard_decks (
    id            uuid NOT NULL,
    name          varchar(255) NOT NULL,
    description   text,
    user_id       uuid,
    created_date  timestamp(6),
    updated_date  timestamp(6),
    CONSTRAINT pk_flashcard_decks PRIMARY KEY (id)
);

CREATE TABLE flashcards (
    id               uuid NOT NULL,
    deck_id          uuid NOT NULL,
    front            text NOT NULL,
    back             text NOT NULL,
    user_id          uuid,
    due_date         timestamp(6) NOT NULL,
    interval_days    integer NOT NULL DEFAULT 0,
    ease_factor      double precision NOT NULL DEFAULT 2.5,
    repetitions      integer NOT NULL DEFAULT 0,
    last_reviewed_at timestamp(6),
    created_date     timestamp(6),
    updated_date     timestamp(6),
    CONSTRAINT pk_flashcards PRIMARY KEY (id),
    CONSTRAINT fk_flashcards_deck FOREIGN KEY (deck_id) REFERENCES flashcard_decks (id)
);

CREATE INDEX idx_flashcards_deck_id ON flashcards (deck_id);
CREATE INDEX idx_flashcards_user_due ON flashcards (user_id, due_date);
