-- An administrator can move a booking to the line its players signed. The report keeps what the player sent, so a
-- confirmed report no longer stands for its own court hour; confirmed_slots alone decides who holds an hour.
DROP INDEX reports_one_confirmed_start_idx;
