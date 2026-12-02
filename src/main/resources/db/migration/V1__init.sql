-- Başlangıç şeması: Flyway'den önce Exposed SchemaUtils'in oluşturduğu yapının aynısı.
-- Var olan veritabanlarında bu dosya çalışmaz (baseline), sadece yeni kurulumlarda çalışır.

CREATE TABLE users (
    id             SERIAL PRIMARY KEY,
    email          VARCHAR(255) NOT NULL,
    "passwordHash" VARCHAR(100) NOT NULL,
    CONSTRAINT users_email_unique UNIQUE (email)
);

CREATE TABLE tasks (
    id      SERIAL PRIMARY KEY,
    user_id INTEGER      NOT NULL,
    title   VARCHAR(255) NOT NULL,
    done    BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_tasks_user_id__id FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE RESTRICT ON DELETE RESTRICT
);
