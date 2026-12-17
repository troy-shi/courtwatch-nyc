-- An administrator can hide a court from players instead of deleting it: its sheets, bookings and history stay,
-- it leaves the court list and takes no new reports or sheets, and it can be shown again.
ALTER TABLE venues ADD COLUMN hidden BOOLEAN NOT NULL DEFAULT FALSE;
