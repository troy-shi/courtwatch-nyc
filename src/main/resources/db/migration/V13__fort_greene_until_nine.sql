-- Match the paper sign-up sheet, which runs 7a to 8p: the last session starts at 20:00 and ends at 21:00.
-- (V10 had opened it until midnight.) Doubles, two hours, can therefore start at 19:00 at the latest.
UPDATE venues SET closes_at = '21:00' WHERE slug = 'fort-greene-park';
