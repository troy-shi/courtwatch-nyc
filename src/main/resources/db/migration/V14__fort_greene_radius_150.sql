-- Android's geofencing guide recommends a radius of at least 100-150 m, because Wi-Fi location is usually
-- off by 20-50 m. 150 m from the middle of the six courts covers the courts and their entrances with that
-- margin, without taking in the rest of the park (V7 used 250 m).
UPDATE venues SET radius_meters = 150 WHERE slug = 'fort-greene-park';
