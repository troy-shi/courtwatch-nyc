-- Several venues instead of one configured park. Each published sheet belongs to one venue, so
-- court hours, the one-session-per-player-per-day rule, and conflicts stay per venue and day.
CREATE TABLE venues (
    id BIGSERIAL PRIMARY KEY,
    slug VARCHAR(60) NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    name VARCHAR(120) NOT NULL UNIQUE,
    address VARCHAR(200) NOT NULL DEFAULT '',
    description VARCHAR(2000) NOT NULL DEFAULT '',
    latitude DECIMAL(9, 6) NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude DECIMAL(9, 6) NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    radius_meters INTEGER NOT NULL CHECK (radius_meters BETWEEN 20 AND 2000),
    court_count SMALLINT NOT NULL CHECK (court_count BETWEEN 1 AND 30),
    opens_at TIME NOT NULL,
    closes_at TIME NOT NULL CHECK (closes_at > opens_at),
    cover_image VARCHAR(200),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO venues (slug, name, address, description, latitude, longitude, radius_meters, court_count,
                    opens_at, closes_at, cover_image)
VALUES ('fort-greene-park', 'Fort Greene Park', 'DeKalb Ave & Washington Park, Brooklyn, NY',
        'Six hard courts in Fort Greene Park. A seasonal NYC Parks tennis permit is required; write your name and permit number on the paper sheet at the courts before you play.',
        40.691600, -73.975700, 250, 6, '07:00', '20:00', 'img/venues/fort-greene-park.jpg');

ALTER TABLE published_schedules ADD COLUMN venue_id BIGINT REFERENCES venues(id);
UPDATE published_schedules SET venue_id = (SELECT id FROM venues WHERE slug = 'fort-greene-park');
ALTER TABLE published_schedules ALTER COLUMN venue_id SET NOT NULL;
ALTER TABLE published_schedules DROP CONSTRAINT published_schedules_venue_name_schedule_date_key;
ALTER TABLE published_schedules DROP COLUMN venue_name;
ALTER TABLE published_schedules ADD CONSTRAINT published_schedules_venue_date_key UNIQUE (venue_id, schedule_date);

-- The number of courts now comes from the venue; the application checks it against venues.court_count.
ALTER TABLE reports DROP CONSTRAINT reports_court_number_check;
ALTER TABLE reports ADD CONSTRAINT reports_court_number_check CHECK (court_number BETWEEN 1 AND 30);
ALTER TABLE confirmed_sessions DROP CONSTRAINT confirmed_sessions_court_number_check;
ALTER TABLE confirmed_sessions ADD CONSTRAINT confirmed_sessions_court_number_check CHECK (court_number BETWEEN 1 AND 30);
ALTER TABLE confirmed_slots DROP CONSTRAINT confirmed_slots_court_number_check;
ALTER TABLE confirmed_slots ADD CONSTRAINT confirmed_slots_court_number_check CHECK (court_number BETWEEN 1 AND 30);
ALTER TABLE sheet_observations DROP CONSTRAINT sheet_observations_court_number_check;
ALTER TABLE sheet_observations ADD CONSTRAINT sheet_observations_court_number_check CHECK (court_number BETWEEN 1 AND 30);
