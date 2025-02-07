-- Refresh token rotation. Only the SHA-256 hash is stored, tokens are grouped in
-- families and a consumed token is marked with used_at for reuse detection.
ALTER TABLE refresh_tokens
    CHANGE COLUMN token token_hash VARCHAR(64) NOT NULL,
    ADD COLUMN family_id VARCHAR(36) NULL,
    ADD COLUMN used_at DATETIME(6) NULL,
    ADD COLUMN replaced_by_hash VARCHAR(64) NULL;

UPDATE refresh_tokens SET family_id = UUID() WHERE family_id IS NULL;

ALTER TABLE refresh_tokens
    MODIFY COLUMN family_id VARCHAR(36) NOT NULL;

CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens(family_id);
