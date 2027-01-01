CREATE TABLE responsible (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    CONSTRAINT uq_responsible_name UNIQUE (name)
);

ALTER TABLE tasks
    ADD COLUMN responsible_id BIGINT REFERENCES responsible (id) ON DELETE SET NULL;

CREATE INDEX idx_tasks_responsible_id ON tasks (responsible_id);
