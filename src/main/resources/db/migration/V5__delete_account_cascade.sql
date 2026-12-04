-- Hesap silme: kullanıcı silinince görevleri de silinsin.
-- (Kategoriler, etiketler ve sohbetler zaten ON DELETE CASCADE; görev-etiket bağları görevle birlikte gider.)
ALTER TABLE tasks DROP CONSTRAINT fk_tasks_user_id__id;

ALTER TABLE tasks
    ADD CONSTRAINT fk_tasks_user_id__id FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE RESTRICT ON DELETE CASCADE;
