-- Faz 2: yapay zeka asistanı sohbetleri

-- Kullanıcının asistanla sohbetleri. Başlık ilk mesajdan oluşturulur.
CREATE TABLE conversations (
    id         SERIAL PRIMARY KEY,
    user_id    INTEGER      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title      VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_conversations_user_id ON conversations (user_id, updated_at DESC);

-- Sohbetteki mesajlar. Asistan bir silme önerdiyse öneri, cevabın kendisinde tutulur:
--   action_type   : şimdilik sadece DELETE_TASKS
--   action_status : PENDING (onay bekliyor) -> CONFIRMED (silindi) veya CANCELLED (vazgeçildi)
--   action_tasks  : önerilen görevler, JSON [{"id":1,"title":"..."}]
--                   (görev silindikten sonra da kartta başlığı gösterebilmek için başlıklar da saklanır)
CREATE TABLE messages (
    id              SERIAL PRIMARY KEY,
    conversation_id INTEGER     NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    role            VARCHAR(10) NOT NULL CONSTRAINT messages_role_check CHECK (role IN ('USER', 'ASSISTANT')),
    content         TEXT        NOT NULL,
    action_type     VARCHAR(20) CONSTRAINT messages_action_type_check CHECK (action_type IN ('DELETE_TASKS')),
    action_status   VARCHAR(10) CONSTRAINT messages_action_status_check
        CHECK (action_status IN ('PENDING', 'CONFIRMED', 'CANCELLED')),
    action_tasks    TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_messages_conversation_id ON messages (conversation_id, id);
