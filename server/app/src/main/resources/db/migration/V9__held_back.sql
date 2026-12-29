-- By how many milliseconds an order of a battle has come after its step at most: see Battles.append. Orders that catch up again were held back.
ALTER TABLE battle ADD COLUMN behind BIGINT NOT NULL DEFAULT 0;

-- Whom to look at first, from the last seven days. What our own app never does weighs most; a day of twenty hours is no human one.
-- "stopped" and "replay" are reports of our own errors and say nothing about the player.
CREATE OR REPLACE SQL SECURITY INVOKER VIEW suspect AS
SELECT s.account_id, a.name, s.weight, s.what, s.last_at, a.closed_until
FROM (
  SELECT w.account_id, SUM(w.weight) AS weight, GROUP_CONCAT(DISTINCT w.kind ORDER BY w.kind SEPARATOR ' ') AS what, MAX(w.last_at) AS last_at
  FROM (
    SELECT account_id, kind, last_at, CASE kind
        WHEN 'differs'   THEN 10 * times
        WHEN 'forbidden' THEN 10 * times
        WHEN 'future'    THEN 5 * times
        WHEN 'slow'      THEN times
        WHEN 'held'      THEN times
        WHEN 'refused'   THEN times DIV 20
        WHEN 'flood'     THEN times DIV 100
        WHEN 'hours'     THEN IF(BIT_COUNT(times) >= 20, 10, 0)
        ELSE 0 END AS weight
    FROM watch WHERE day > UNIX_TIMESTAMP() DIV 86400 - 7) w
  WHERE w.weight > 0 GROUP BY w.account_id) s
JOIN account a ON a.id = s.account_id;
