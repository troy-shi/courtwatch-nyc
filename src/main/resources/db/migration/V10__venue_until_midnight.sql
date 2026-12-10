-- Fort Greene Park is open until midnight: 23:59:59.999999 stands for the end of the day,
-- so the last session runs 23:00-24:00 (see Venue.endHour).
UPDATE venues SET closes_at = '23:59:59.999999' WHERE slug = 'fort-greene-park';
