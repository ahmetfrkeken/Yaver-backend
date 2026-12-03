-- Faz 1: görevlere son tarih, öncelik, not, kategori ve etiketler

-- Kullanıcının kendi kategorileri (İş, Ev, Okul...). Kullanıcı silinirse kategorileri de silinir.
CREATE TABLE categories (
    id      SERIAL PRIMARY KEY,
    user_id INTEGER     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name    VARCHAR(50) NOT NULL,
    color   VARCHAR(7)  NOT NULL,
    CONSTRAINT categories_user_name_unique UNIQUE (user_id, name)
);

-- Etiketler görev kaydedilirken isimden oluşturulur, hiçbir görevde kullanılmayan etiket silinir.
CREATE TABLE tags (
    id      SERIAL PRIMARY KEY,
    user_id INTEGER     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name    VARCHAR(30) NOT NULL,
    CONSTRAINT tags_user_name_unique UNIQUE (user_id, name)
);

-- Mevcut görevler NORMAL öncelik alır; created_at/updated_at migration anının zamanı olur.
ALTER TABLE tasks
    ADD COLUMN note        VARCHAR(1000),
    ADD COLUMN due_date    DATE,
    ADD COLUMN priority    VARCHAR(10) NOT NULL DEFAULT 'NORMAL'
        CONSTRAINT tasks_priority_check CHECK (priority IN ('LOW', 'NORMAL', 'HIGH')),
    -- Kategori silinirse görev kategorisiz kalır, silinmez
    ADD COLUMN category_id INTEGER REFERENCES categories (id) ON DELETE SET NULL,
    ADD COLUMN created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN updated_at  TIMESTAMPTZ NOT NULL DEFAULT now();

-- Görev-etiket ilişkisi (çoka çok). Görev veya etiket silinince bağlantı da silinir.
CREATE TABLE task_tags (
    task_id INTEGER NOT NULL REFERENCES tasks (id) ON DELETE CASCADE,
    tag_id  INTEGER NOT NULL REFERENCES tags (id) ON DELETE CASCADE,
    PRIMARY KEY (task_id, tag_id)
);

CREATE INDEX idx_task_tags_tag_id ON task_tags (tag_id);
CREATE INDEX idx_categories_user_id ON categories (user_id);
