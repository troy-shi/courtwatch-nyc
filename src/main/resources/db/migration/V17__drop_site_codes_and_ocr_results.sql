-- Reports are confirmed by location and the day's printed sheet QR code (2026-12-10), so neither on-site codes
-- nor text-recognition results are used any more.
DROP TABLE site_codes;
DROP TABLE ocr_results;

UPDATE venues
SET description = 'Six courts at 6 MetroTech Center in Downtown Brooklyn, next to NYU Tandon. Report a booking and check in within 150 m of the building; write your name and permit number on the paper sheet and photograph it with the day''s QR code.'
WHERE slug = '6-metrotech-center';
