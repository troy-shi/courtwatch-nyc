-- Changes after confirmation: players cancel or withdraw, administrators revoke, clear sheet
-- observations, and disable accounts. Nothing is deleted from history; constraints that protect
-- live data become partial so ended records no longer block the slot or the player's day.

-- Reports gain two end states.
ALTER TABLE reports DROP CONSTRAINT reports_status_check;
ALTER TABLE reports ADD CONSTRAINT reports_status_check CHECK (status IN (
    'PENDING_PROCESSING', 'PENDING_REVIEW', 'CONFIRMED', 'CONFLICT', 'REJECTED', 'CANCELLED', 'REVOKED'));

-- A session is ACTIVE until the reporter cancels it (before it starts) or an administrator revokes it.
ALTER TABLE confirmed_sessions
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'CANCELLED', 'REVOKED')),
    ADD COLUMN ended_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN ended_by BIGINT REFERENCES accounts(id),
    ADD COLUMN end_reason VARCHAR(300),
    ADD CONSTRAINT confirmed_sessions_end_chk CHECK ((status = 'ACTIVE') = (ended_at IS NULL));

-- Participants of an ended session are released, so the one-session-per-day rule only counts live ones.
ALTER TABLE session_participants ADD COLUMN released_at TIMESTAMP WITH TIME ZONE;
DROP INDEX session_participants_one_per_day_idx;
CREATE UNIQUE INDEX session_participants_one_per_day_idx
    ON session_participants(schedule_id, permit_number)
    WHERE released_at IS NULL;

-- An administrator can clear an earlier blank observation; the latest observation wins.
ALTER TABLE sheet_observations DROP CONSTRAINT sheet_observations_observed_state_check;
ALTER TABLE sheet_observations ADD CONSTRAINT sheet_observations_observed_state_check
    CHECK (observed_state IN ('BLANK', 'CLEARED'));

CREATE INDEX audit_events_created_idx ON audit_events(created_at DESC, id DESC);
