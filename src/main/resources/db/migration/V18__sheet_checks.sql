-- A sheet check: a player at the courts says the paper sheet and the app disagree about one court hour,
-- with a photo of today's sheet. It is stored as a report of its own kind, never becomes a booking itself,
-- and ends as RESOLVED once an administrator has fixed the app to match the sheet.
ALTER TABLE reports DROP CONSTRAINT reports_source_check;
ALTER TABLE reports ADD CONSTRAINT reports_source_check CHECK (source IN (
    'PLAYER', 'ADMIN_TRANSCRIPTION', 'SHEET_SHOWS_BOOKED', 'SHEET_SHOWS_EMPTY'));

ALTER TABLE reports DROP CONSTRAINT reports_status_check;
ALTER TABLE reports ADD CONSTRAINT reports_status_check CHECK (status IN (
    'PENDING_PROCESSING', 'PENDING_REVIEW', 'CONFIRMED', 'CONFLICT', 'REJECTED', 'CANCELLED', 'REVOKED', 'RESOLVED'));
