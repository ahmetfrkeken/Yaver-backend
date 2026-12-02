-- Görev listesi her zaman user_id ile sorgulanıyor
CREATE INDEX idx_tasks_user_id ON tasks (user_id);
