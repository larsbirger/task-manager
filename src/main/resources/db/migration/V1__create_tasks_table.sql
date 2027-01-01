CREATE TABLE tasks (
                       id BIGSERIAL PRIMARY KEY,
                       title VARCHAR(255) NOT NULL,
                       description TEXT,
                       status VARCHAR(32) NOT NULL DEFAULT 'TODO',
                       CONSTRAINT chk_tasks_status CHECK (status IN ('TODO', 'DOING', 'DONE'))
);