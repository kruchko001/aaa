-- Several servers on one database tell each other whom to ring (Bell.java, docs/ARCHITECTURE.md, "The line"). With one server alone nothing is written to ring.
CREATE TABLE server_here (
  name CHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  at   BIGINT NOT NULL                          -- by the clock of the database
) ENGINE=InnoDB;
CREATE TABLE ring (
  id     BIGINT  NOT NULL AUTO_INCREMENT PRIMARY KEY,
  at     BIGINT  NOT NULL,
  server CHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL, -- who rings
  kind   CHAR(1) CHARACTER SET ascii NOT NULL,  -- p player, a alliance, w war
  target BIGINT  NOT NULL,
  but    BIGINT  NOT NULL,                      -- this player knows it already, 0 for nobody
  bits   TINYINT NOT NULL,                      -- 1 town, 2 board, 4 war
  KEY ix_ring_at (at)
) ENGINE=InnoDB;
