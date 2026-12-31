ALTER TABLE folders ADD COLUMN parent_id uuid;

ALTER TABLE folders
    ADD CONSTRAINT fk_folders_parent FOREIGN KEY (parent_id) REFERENCES folders (id);

CREATE INDEX idx_folders_parent_id ON folders (parent_id);
