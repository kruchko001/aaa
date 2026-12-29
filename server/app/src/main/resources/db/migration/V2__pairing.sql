-- Pairing by rating band and drawn lot. Ordering by distance in rating always returned the same few havens
-- to everybody of equal rating, and read the whole window to do it.
ALTER TABLE village
  ADD COLUMN band INT AS (rating DIV 50) STORED,
  ADD COLUMN lot  INT NOT NULL DEFAULT 0;

UPDATE village SET lot = FLOOR(RAND() * 2147483647);

-- The key holds every column a search looks at, so it never reads the havens themselves.
ALTER TABLE village ADD KEY ix_village_pairing (band, lot, era, rating, shield_until, raided_until);
