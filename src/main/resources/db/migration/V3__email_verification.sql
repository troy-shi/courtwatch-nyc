-- One pending verification code per email address. Only a keyed hash of the code is stored.
-- Rate limits live in the same row so a single conditional upsert enforces them atomically.
CREATE TABLE email_verifications (
    email             VARCHAR(254) PRIMARY KEY,
    code_hash         CHAR(64)     NOT NULL,
    expires_at        TIMESTAMPTZ  NOT NULL,
    attempts          INTEGER      NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_sent_at      TIMESTAMPTZ  NOT NULL,
    window_started_at TIMESTAMPTZ  NOT NULL,
    sends_in_window   INTEGER      NOT NULL DEFAULT 1 CHECK (sends_in_window >= 1),
    CHECK (email = lower(email))
);
