-- Many units side by side, each with a database and servers of its own. What they need to know of each other: Units.java, Moves.java.

-- Which unit this database belongs to. One row, written at the first start.
CREATE TABLE unit (
  one    TINYINT NOT NULL PRIMARY KEY DEFAULT 1,
  number INT     NOT NULL,
  CONSTRAINT one_unit CHECK (one = 1)
) ENGINE=InnoDB;

-- The numbers of towns, alliances and battles say which unit they come from. The counters of MySQL cannot do that: a town that moves in brings a
-- number of another unit along, and the counter would go on from there.
CREATE TABLE sequence (
  name VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  next BIGINT NOT NULL
) ENGINE=InnoDB;

-- Most players who were there at once, by day: how full the unit is.
CREATE TABLE unit_day (
  day  INT NOT NULL PRIMARY KEY,
  most INT NOT NULL
) ENGINE=InnoDB;

ALTER TABLE account
  ADD COLUMN away  INT NULL,                     -- the unit the town has moved to: only its name is left here. Null: it is here
  ADD COLUMN moves INT NOT NULL DEFAULT 0,       -- how often it has moved: of two messages about it the one with more counts
  MODIFY COLUMN recruit_code VARCHAR(12) NULL;

-- Towns on their way: no longer here, and not yet confirmed by the other unit. Everything that belongs to the town lies in the package.
CREATE TABLE leaving (
  account_id BIGINT   NOT NULL PRIMARY KEY,
  unit       INT      NOT NULL,
  package    LONGBLOB NOT NULL,
  try_at     BIGINT   NOT NULL,
  KEY ix_leaving_try (try_at)
) ENGINE=InnoDB;

-- A friend may live in another unit: then their age is written down here, and asked for from time to time.
ALTER TABLE recruit
  ADD COLUMN era    INT    NOT NULL DEFAULT 0,
  ADD COLUMN ask_at BIGINT NOT NULL DEFAULT 9223372036854775807,   -- never, for those who are here
  ADD KEY ix_recruit_ask (ask_at);

-- What an alliance of another unit had reached when one of its former members moved here: it still counts for their rewards, and for nothing else.
ALTER TABLE live_alliance ADD COLUMN away BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE season_alliance ADD COLUMN away BOOLEAN NOT NULL DEFAULT FALSE;
