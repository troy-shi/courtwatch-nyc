-- A sheet check can also say the paper line is signed by other players than the booking the app shows:
-- the administrator then revokes that booking and enters the hour as booked from the sheet.
ALTER TABLE reports DROP CONSTRAINT reports_source_check;
ALTER TABLE reports ADD CONSTRAINT reports_source_check CHECK (source IN (
    'PLAYER', 'ADMIN_TRANSCRIPTION', 'SHEET_SHOWS_BOOKED', 'SHEET_SHOWS_EMPTY', 'SHEET_SHOWS_OTHER'));

-- Deleting an account also deletes the photos of the sheet it sent (they show its handwriting); the row stays
-- as a record that there was a photo.
ALTER TABLE evidence_files DROP CONSTRAINT evidence_files_processing_status_check;
ALTER TABLE evidence_files ADD CONSTRAINT evidence_files_processing_status_check
    CHECK (processing_status IN ('PENDING', 'PROCESSING', 'READY', 'FAILED', 'ERASED'));
