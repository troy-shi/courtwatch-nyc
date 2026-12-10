-- Both venues stay open until 22:00: the sheet runs 7a to 9p, so the last session starts at 21:00.
-- (V13 had closed Fort Greene at 21:00.) Doubles, two hours, can therefore start at 20:00 at the latest.
UPDATE venues SET closes_at = '22:00' WHERE slug IN ('fort-greene-park', '6-metrotech-center');
