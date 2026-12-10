-- Administrators add, edit, disable, and delete accounts; players no longer activate a permit themselves.
-- DELETED: an account that was used, so its reports, sessions, and warnings stay, but its personal details were erased.
ALTER TABLE accounts DROP CONSTRAINT accounts_status_check;
ALTER TABLE accounts ADD CONSTRAINT accounts_status_check CHECK (status IN ('ACTIVE', 'DISABLED', 'DELETED'));

-- At most one set-password link per account. Only a hash of the link's secret is stored.
CREATE TABLE password_links (
    account_id BIGINT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
