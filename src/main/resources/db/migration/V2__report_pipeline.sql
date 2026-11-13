-- Report pipeline, attendance, and transcription additions on top of the initial schema.

ALTER TABLE reports
    ADD COLUMN source VARCHAR(30) NOT NULL DEFAULT 'PLAYER'
        CHECK (source IN ('PLAYER', 'ADMIN_TRANSCRIPTION')),
    ADD COLUMN distance_meters DECIMAL(10, 1),
    ADD COLUMN reviewed_by BIGINT REFERENCES accounts(id),
    ADD COLUMN reviewed_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN status_changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

-- Second guard next to confirmed_slots: at most one confirmed report may start a court slot.
CREATE UNIQUE INDEX reports_one_confirmed_start_idx
    ON reports(schedule_id, court_number, start_time)
    WHERE status = 'CONFIRMED';

CREATE INDEX reports_status_idx ON reports(status, received_at);

CREATE TABLE report_participants (
    id BIGSERIAL PRIMARY KEY,
    report_id BIGINT NOT NULL REFERENCES reports(id) ON DELETE CASCADE,
    position_number SMALLINT NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    permit_number VARCHAR(40) NOT NULL,
    UNIQUE (report_id, position_number),
    UNIQUE (report_id, permit_number)
);

ALTER TABLE evidence_files
    ADD COLUMN processed_name VARCHAR(200),
    ADD COLUMN thumbnail_name VARCHAR(200);

ALTER TABLE confirmed_sessions
    ADD COLUMN attendance_tracked BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN attendance_evaluated_at TIMESTAMP WITH TIME ZONE;

-- One session per player per day is enforced by the database, not by a Java check.
ALTER TABLE session_participants
    ADD COLUMN schedule_id BIGINT NOT NULL REFERENCES published_schedules(id),
    ADD COLUMN permit_number VARCHAR(40) NOT NULL;

CREATE UNIQUE INDEX session_participants_one_per_day_idx
    ON session_participants(schedule_id, permit_number);

-- Rejected check-in attempts are kept for review; only one accepted check-in may exist.
ALTER TABLE check_ins DROP CONSTRAINT check_ins_session_id_account_id_key;

CREATE UNIQUE INDEX check_ins_one_accepted_idx
    ON check_ins(session_id, account_id)
    WHERE accepted;

-- A suspected false report has no confirmed session, so a warning may point at a report instead.
ALTER TABLE warnings ALTER COLUMN session_id DROP NOT NULL;

ALTER TABLE warnings
    ADD COLUMN report_id BIGINT REFERENCES reports(id),
    ADD CONSTRAINT warnings_target_chk CHECK (session_id IS NOT NULL OR report_id IS NOT NULL);

CREATE UNIQUE INDEX warnings_one_per_report_idx
    ON warnings(report_id, account_id, warning_type)
    WHERE report_id IS NOT NULL;

-- Whole-sheet transcription records blank rows here; booked rows become administrator reports.
CREATE TABLE sheet_observations (
    id BIGSERIAL PRIMARY KEY,
    schedule_id BIGINT NOT NULL REFERENCES published_schedules(id),
    court_number SMALLINT NOT NULL CHECK (court_number BETWEEN 1 AND 6),
    slot_time TIME NOT NULL,
    observed_state VARCHAR(20) NOT NULL CHECK (observed_state IN ('BLANK')),
    observed_by BIGINT NOT NULL REFERENCES accounts(id),
    observed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX sheet_observations_slot_idx
    ON sheet_observations(schedule_id, court_number, slot_time, observed_at DESC);
