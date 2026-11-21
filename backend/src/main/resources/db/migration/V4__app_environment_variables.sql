CREATE TABLE app_environment_variables (
    id BIGSERIAL PRIMARY KEY,
    app_id BIGINT NOT NULL,
    key VARCHAR(255) NOT NULL,
    value TEXT NOT NULL,
    is_secret BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_app_env_app
        FOREIGN KEY (app_id) REFERENCES apps(id) ON DELETE CASCADE,
    CONSTRAINT uk_app_env_key
        UNIQUE (app_id, key)
);

CREATE INDEX idx_app_env_app_id ON app_environment_variables(app_id);
