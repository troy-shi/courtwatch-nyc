-- A third venue at 370 Jay Street (NYU, Downtown Brooklyn), about 210 m from 6 MetroTech Center, so a report can be
-- tried from either building. The point is the middle of the building (OpenStreetMap), with the usual 150 m area.
-- Same courts and hours as the other venues; the cover is an original illustration drawn for this project.
INSERT INTO venues (slug, name, address, description, latitude, longitude, radius_meters, court_count,
                    opens_at, closes_at, cover_image)
VALUES ('370-jay-street', '370 Jay Street', '370 Jay St, Brooklyn, NY 11201',
        'Six courts at 370 Jay Street in Downtown Brooklyn, a short walk from 6 MetroTech Center. Report a booking and check in within 150 m of the building; write your name and permit number on the paper sheet and photograph it with the day''s QR code.',
        40.692800, -73.987600, 150, 6, '07:00', '22:00', 'img/venues/370-jay-street.jpg')
ON CONFLICT DO NOTHING;
