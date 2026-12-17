-- One kind of sheet check. A player only points at a court hour that looks wrong and may add a note; the
-- administrator compares the photo with the app and chooses the fix. What older checks said becomes their note.
ALTER TABLE reports ADD COLUMN note VARCHAR(300);
ALTER TABLE reports DROP CONSTRAINT reports_source_check;
UPDATE reports SET source = 'SHEET_CHECK', note = CASE source
        WHEN 'SHEET_SHOWS_BOOKED' THEN 'Signed on the paper sheet, free in the app.'
        WHEN 'SHEET_SHOWS_EMPTY' THEN 'Empty on the paper sheet, booked in the app.'
        ELSE 'Signed by other players on the paper sheet than the app shows.' END
    WHERE source IN ('SHEET_SHOWS_BOOKED', 'SHEET_SHOWS_EMPTY', 'SHEET_SHOWS_OTHER');
ALTER TABLE reports ADD CONSTRAINT reports_source_check CHECK (source IN ('PLAYER', 'ADMIN_TRANSCRIPTION', 'SHEET_CHECK'));
