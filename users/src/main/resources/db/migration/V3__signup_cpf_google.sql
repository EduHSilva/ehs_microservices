-- V3: CPF obrigatório no cadastro (nullable no banco para contas legadas/admin)
-- e vínculo com conta Google (identidade pelo claim sub do ID token).
-- CPF é armazenado somente com 11 dígitos; único entre usuários não excluídos.
-- Um usuário tem no máximo um Google vinculado e um sub só pode estar em um usuário.

ALTER TABLE users ADD COLUMN cpf varchar(11);
ALTER TABLE users ADD COLUMN google_sub varchar(255);
ALTER TABLE users ADD COLUMN google_email varchar(255);
ALTER TABLE users ADD COLUMN google_linked_at timestamp(6);

CREATE UNIQUE INDEX uk_users_cpf_active ON users (cpf) WHERE cpf IS NOT NULL AND status <> 'DELETED';
CREATE UNIQUE INDEX uk_users_google_sub ON users (google_sub) WHERE google_sub IS NOT NULL;
