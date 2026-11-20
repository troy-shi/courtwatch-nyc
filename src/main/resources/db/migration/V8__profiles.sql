-- Public profile: a display name and an avatar anyone may see, separate from the name written on
-- the paper sheet (which identifies the player and stays visible only to signed-in users).
ALTER TABLE accounts
    ADD COLUMN display_name VARCHAR(40),
    ADD COLUMN avatar_name VARCHAR(200),
    ADD COLUMN bio VARCHAR(300) NOT NULL DEFAULT '';
CREATE UNIQUE INDEX accounts_display_name_idx ON accounts(lower(display_name)) WHERE display_name IS NOT NULL;
