-- An administrator can warn any player: for a booking that does not match the paper sheet, or for a wrong report,
-- with an optional comment the player sees. Such a warning may stand alone; a missed check-in always has its session.
ALTER TABLE warnings ADD COLUMN comment VARCHAR(300);
ALTER TABLE warnings DROP CONSTRAINT warnings_warning_type_check;
ALTER TABLE warnings ADD CONSTRAINT warnings_warning_type_check
    CHECK (warning_type IN ('MISSED_CHECK_IN', 'SHEET_MISMATCH', 'SUSPECTED_FALSE_REPORT'));
ALTER TABLE warnings DROP CONSTRAINT warnings_target_chk;
ALTER TABLE warnings ADD CONSTRAINT warnings_target_chk CHECK (warning_type <> 'MISSED_CHECK_IN' OR session_id IS NOT NULL);
