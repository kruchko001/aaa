-- Daily goals, Strikes and the league boat are kept in the towns. Here is what lies between towns.

-- A Strike looks for a town of one's own age, by lot.
ALTER TABLE village ADD KEY ix_village_strike (era, lot);

-- The Tournament of Glory. Stars are counted through all divisions, from 1 on.
ALTER TABLE alliance
  ADD COLUMN streak     INT    NOT NULL DEFAULT 0,           -- World Wars won in a row
  ADD COLUMN gauntlet   INT    NOT NULL DEFAULT 0,           -- the one its glory belongs to; 0: it has not begun any
  ADD COLUMN first_star INT    NOT NULL DEFAULT 1,           -- where it began this gauntlet: only stars above it are rewarded
  ADD COLUMN best_star  INT    NOT NULL DEFAULT 1,           -- how far it has come in this gauntlet
  ADD COLUMN fades_at   BIGINT NOT NULL DEFAULT 0,           -- when glory is lost next for want of a war; 0: not now
  ADD KEY ix_alliance_gauntlet (gauntlet),
  ADD KEY ix_alliance_fades (fades_at);

-- Up to which star somebody has had the rewards of a gauntlet, in whatever alliance.
CREATE TABLE glory_claim (
  account_id BIGINT NOT NULL PRIMARY KEY,
  gauntlet   INT    NOT NULL,
  star       INT    NOT NULL,
  CONSTRAINT fk_glory_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Everything the towns may refer to, and how far it goes. Newer game data may add to it and never take away.
CREATE TABLE content_known (
  kind VARCHAR(12) NOT NULL,
  id   VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  most BIGINT      NOT NULL,                                 -- the last level; for a version the checksum of the file
  PRIMARY KEY (kind, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
