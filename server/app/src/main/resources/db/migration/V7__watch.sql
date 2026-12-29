-- Until when the people who run the game keep a town closed; 0: it is open. Nobody gets in meanwhile.
ALTER TABLE account ADD COLUMN closed_until BIGINT NOT NULL DEFAULT 0;

-- What the server noticed about the devices of a player, counted by UTC day. It changes nothing by itself: people look at it.
CREATE TABLE watch (
  account_id BIGINT       NOT NULL,
  day        INT          NOT NULL,
  kind       VARCHAR(12)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,   -- what they mean: Watch.java
  times      INT          NOT NULL,                                         -- for "hours" one bit for each hour in which something was done
  last_at    BIGINT       NOT NULL,
  note       VARCHAR(400) NOT NULL,                                         -- about the last time
  PRIMARY KEY (account_id, day, kind),
  KEY ix_watch_day (day),
  CONSTRAINT fk_watch_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Whom to look at first, from the last seven days. What our own app never does weighs most; a day of twenty hours is no human one.
-- "stopped" and "replay" are reports of our own errors and say nothing about the player.
CREATE SQL SECURITY INVOKER VIEW suspect AS
SELECT s.account_id, a.name, s.weight, s.what, s.last_at, a.closed_until
FROM (
  SELECT w.account_id, SUM(w.weight) AS weight, GROUP_CONCAT(DISTINCT w.kind ORDER BY w.kind SEPARATOR ' ') AS what, MAX(w.last_at) AS last_at
  FROM (
    SELECT account_id, kind, last_at, CASE kind
        WHEN 'differs'   THEN 10 * times
        WHEN 'forbidden' THEN 10 * times
        WHEN 'future'    THEN 5 * times
        WHEN 'slow'      THEN times
        WHEN 'refused'   THEN times DIV 20
        WHEN 'flood'     THEN times DIV 100
        WHEN 'hours'     THEN IF(BIT_COUNT(times) >= 20, 10, 0)
        ELSE 0 END AS weight
    FROM watch WHERE day > UNIX_TIMESTAMP() DIV 86400 - 7) w
  WHERE w.weight > 0 GROUP BY w.account_id) s
JOIN account a ON a.id = s.account_id;
