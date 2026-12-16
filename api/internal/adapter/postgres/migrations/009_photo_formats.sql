-- Item photos are now stored as WebP under a key without an extension; the JPEGs stored before
-- keep their ".jpg" key.
ALTER TABLE photos ADD COLUMN key_suffix text NOT NULL DEFAULT '.jpg';
ALTER TABLE photos ALTER COLUMN key_suffix SET DEFAULT '';
