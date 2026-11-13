CREATE TABLE accounts (
    id BIGSERIAL PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    permit_number VARCHAR(40) NOT NULL UNIQUE,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('PLAYER', 'ADMIN')),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE published_schedules (
    id BIGSERIAL PRIMARY KEY,
    venue_name VARCHAR(120) NOT NULL,
    schedule_date DATE NOT NULL,
    published_by BIGINT NOT NULL REFERENCES accounts(id),
    published_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (venue_name, schedule_date)
);

CREATE TABLE reports (
    id BIGSERIAL PRIMARY KEY,
    schedule_id BIGINT NOT NULL REFERENCES published_schedules(id),
    reporter_id BIGINT NOT NULL REFERENCES accounts(id),
    court_number SMALLINT NOT NULL CHECK (court_number BETWEEN 1 AND 6),
    start_time TIME NOT NULL,
    duration_hours SMALLINT NOT NULL CHECK (duration_hours IN (1, 2)),
    play_type VARCHAR(20) NOT NULL CHECK (play_type IN ('SINGLES', 'DOUBLES')),
    latitude DECIMAL(9, 6),
    longitude DECIMAL(9, 6),
    location_valid BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING_PROCESSING'
        CHECK (status IN ('PENDING_PROCESSING', 'PENDING_REVIEW', 'CONFIRMED', 'CONFLICT', 'REJECTED')),
    rejection_reason VARCHAR(300),
    received_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX reports_schedule_slot_idx
    ON reports(schedule_id, court_number, start_time);

CREATE TABLE evidence_files (
    id BIGSERIAL PRIMARY KEY,
    report_id BIGINT NOT NULL REFERENCES reports(id) ON DELETE CASCADE,
    storage_name VARCHAR(200) NOT NULL UNIQUE,
    original_media_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    sha256 CHAR(64) NOT NULL,
    processing_status VARCHAR(30) NOT NULL DEFAULT 'PENDING'
        CHECK (processing_status IN ('PENDING', 'PROCESSING', 'READY', 'FAILED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE ocr_results (
    id BIGSERIAL PRIMARY KEY,
    report_id BIGINT NOT NULL UNIQUE REFERENCES reports(id) ON DELETE CASCADE,
    extracted_name VARCHAR(100),
    extracted_permit VARCHAR(40),
    extracted_court SMALLINT,
    extracted_time TIME,
    confidence DECIMAL(5, 4) CHECK (confidence BETWEEN 0 AND 1),
    raw_diagnostic TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE confirmed_sessions (
    id BIGSERIAL PRIMARY KEY,
    schedule_id BIGINT NOT NULL REFERENCES published_schedules(id),
    source_report_id BIGINT NOT NULL UNIQUE REFERENCES reports(id),
    court_number SMALLINT NOT NULL CHECK (court_number BETWEEN 1 AND 6),
    start_time TIME NOT NULL,
    duration_hours SMALLINT NOT NULL CHECK (duration_hours IN (1, 2)),
    play_type VARCHAR(20) NOT NULL CHECK (play_type IN ('SINGLES', 'DOUBLES')),
    confirmed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE confirmed_slots (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES confirmed_sessions(id) ON DELETE CASCADE,
    schedule_id BIGINT NOT NULL REFERENCES published_schedules(id),
    court_number SMALLINT NOT NULL CHECK (court_number BETWEEN 1 AND 6),
    slot_time TIME NOT NULL,
    UNIQUE (schedule_id, court_number, slot_time)
);

CREATE TABLE session_participants (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES confirmed_sessions(id) ON DELETE CASCADE,
    account_id BIGINT REFERENCES accounts(id),
    display_label VARCHAR(100) NOT NULL,
    position_number SMALLINT NOT NULL,
    UNIQUE (session_id, position_number),
    UNIQUE (session_id, account_id)
);

CREATE TABLE check_ins (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES confirmed_sessions(id),
    account_id BIGINT NOT NULL REFERENCES accounts(id),
    received_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    latitude DECIMAL(9, 6),
    longitude DECIMAL(9, 6),
    accepted BOOLEAN NOT NULL,
    reason VARCHAR(200),
    UNIQUE (session_id, account_id)
);

CREATE TABLE warnings (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES confirmed_sessions(id),
    account_id BIGINT NOT NULL REFERENCES accounts(id),
    warning_type VARCHAR(30) NOT NULL CHECK (warning_type IN ('MISSED_CHECK_IN', 'SUSPECTED_FALSE_REPORT')),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'EXPLAINED', 'CONFIRMED', 'DISMISSED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    decided_at TIMESTAMP WITH TIME ZONE,
    decided_by BIGINT REFERENCES accounts(id),
    UNIQUE (session_id, account_id, warning_type)
);

CREATE TABLE warning_explanations (
    id BIGSERIAL PRIMARY KEY,
    warning_id BIGINT NOT NULL REFERENCES warnings(id) ON DELETE CASCADE,
    submitted_by BIGINT NOT NULL REFERENCES accounts(id),
    explanation VARCHAR(2000) NOT NULL,
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE background_jobs (
    id BIGSERIAL PRIMARY KEY,
    job_type VARCHAR(40) NOT NULL,
    aggregate_type VARCHAR(40) NOT NULL,
    aggregate_id BIGINT NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED')),
    available_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    claimed_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(1000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX background_jobs_claim_idx
    ON background_jobs(status, available_at, id);

CREATE TABLE audit_events (
    id BIGSERIAL PRIMARY KEY,
    actor_id BIGINT REFERENCES accounts(id),
    event_type VARCHAR(80) NOT NULL,
    aggregate_type VARCHAR(40) NOT NULL,
    aggregate_id BIGINT,
    details TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
