-- Access-token revocation and account status.
--
-- Access tokens stay stateless, but every token carries the token_version that
-- was current when it was issued. Logout, password changes and administrative
-- role/status changes increment the column, so the JWT filter rejects every
-- token issued before the change. Existing rows start at version 0.
ALTER TABLE users
    ADD COLUMN token_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE';
