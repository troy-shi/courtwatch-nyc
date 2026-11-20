-- Fixes from the 2026-11-20 code review.

-- A notification job that mails several players records each delivered recipient, so a retry
-- after one failed address does not email the others again.
CREATE TABLE notification_deliveries (
    job_id BIGINT NOT NULL REFERENCES background_jobs(id) ON DELETE CASCADE,
    recipient VARCHAR(254) NOT NULL,
    sent_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (job_id, recipient)
);

-- Changing the players of an open report keeps the earlier list as evidence instead of deleting it.
ALTER TABLE report_participants ADD COLUMN superseded_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE report_participants DROP CONSTRAINT report_participants_report_id_position_number_key;
ALTER TABLE report_participants DROP CONSTRAINT report_participants_report_id_permit_number_key;
CREATE UNIQUE INDEX report_participants_current_position_idx
    ON report_participants(report_id, position_number) WHERE superseded_at IS NULL;
CREATE UNIQUE INDEX report_participants_current_permit_idx
    ON report_participants(report_id, permit_number) WHERE superseded_at IS NULL;
