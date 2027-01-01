ALTER TABLE tasks
    ADD COLUMN parent_id BIGINT REFERENCES tasks (id) ON DELETE CASCADE;

ALTER TABLE tasks
    ADD CONSTRAINT chk_tasks_not_self_parent CHECK (parent_id IS NULL OR parent_id <> id);

CREATE INDEX idx_tasks_parent_id ON tasks (parent_id);
