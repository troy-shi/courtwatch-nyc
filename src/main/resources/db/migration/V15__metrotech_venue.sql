-- A second venue at 6 MetroTech Center (NYU Tandon, Downtown Brooklyn), about 1 km from the Fort Greene courts.
-- The point is the middle of the building, so the whole building is inside the 150 m area with room to spare;
-- from there Fort Greene Park refuses the on-site code and check-in. Same hours and courts as Fort Greene.
INSERT INTO venues (slug, name, address, description, latitude, longitude, radius_meters, court_count,
                    opens_at, closes_at, cover_image)
VALUES ('6-metrotech-center', '6 MetroTech Center', '6 MetroTech Center, Brooklyn, NY 11201',
        'Six courts at 6 MetroTech Center in Downtown Brooklyn, next to NYU Tandon. Get the on-site code and check in within 150 m of the building; write your name, permit number and code on the paper sheet before you play.',
        40.694320, -73.986050, 150, 6, '07:00', '21:00', NULL)
ON CONFLICT DO NOTHING;
