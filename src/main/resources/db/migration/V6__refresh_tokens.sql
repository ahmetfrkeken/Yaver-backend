-- Faz 3: refresh token ile kalıcı oturum
-- Token'ın kendisi değil SHA-256 hash'i (hex, 64 karakter) saklanır; veritabanı sızsa da token'lar kullanılamaz.
-- Her yenilemede eski token iptal edilir (revoked_at) ve yerine yenisi yazılır (rotation).
-- İptal edilmiş bir token tekrar gelirse çalınmış sayılır ve kullanıcının tüm oturumları kapatılır.
-- Çıkışta (logout) satır silinir. Kullanıcı silinince satırları da gider.
CREATE TABLE refresh_tokens (
    id         SERIAL PRIMARY KEY,
    user_id    INTEGER     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id);
