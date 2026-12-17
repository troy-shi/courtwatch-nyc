-- A cover for 6 MetroTech Center: an original illustration drawn for this project (no photo), so it has no rights issue.
-- Only when no administrator has chosen a cover yet.
UPDATE venues SET cover_image = 'img/venues/6-metrotech-center.jpg'
WHERE slug = '6-metrotech-center' AND cover_image IS NULL;
