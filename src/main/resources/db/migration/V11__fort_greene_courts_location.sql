-- The Fort Greene tennis courts are at the park's DeKalb Ave & S. Portland Ave corner (NYC Parks facility
-- listing), not at Washington Park. The point is the middle of the six courts (OpenStreetMap), so the
-- on-site radius is measured from the courts rather than from the middle of the park.
UPDATE venues
SET address = 'DeKalb Ave & S. Portland Ave, Brooklyn, NY', latitude = 40.690554, longitude = -73.975459
WHERE slug = 'fort-greene-park';
