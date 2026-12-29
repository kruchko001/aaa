-- What every request of an app would say again and again is written down once, when it signs in: the protocol it speaks and the game data it was told to use.
-- Sessions from before have neither, so whoever still uses one is asked to update.
ALTER TABLE session
  ADD COLUMN protocol INT NOT NULL DEFAULT 0,
  ADD COLUMN content VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT '';
