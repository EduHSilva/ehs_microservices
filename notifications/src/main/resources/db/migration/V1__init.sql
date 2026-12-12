-- V1: schema inicial do serviço notifications.
-- A partir daqui o schema é versionado pelo Flyway; novas mudanças entram em V2, V3...

CREATE TABLE email (
    id          uuid NOT NULL,
    userid      uuid,
    email_from  varchar(255),
    email_to    varchar(255),
    subject     varchar(255),
    content     text,
    sent_date   timestamp(6),
    status      varchar(255),
    CONSTRAINT pk_email PRIMARY KEY (id),
    CONSTRAINT email_status_check CHECK (status IS NULL OR status IN ('SENT', 'ERROR'))
);
