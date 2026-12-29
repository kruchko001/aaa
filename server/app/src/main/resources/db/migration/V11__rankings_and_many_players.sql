-- Everything that is written again and again is stored packed: a town takes a sixth of the room, the record of a battle a twentieth. The form is that of MySQL's own
-- COMPRESS, so it can still be read by hand: SELECT CONVERT(UNCOMPRESS(state) USING utf8mb4) FROM village (Packed.java).
ALTER TABLE village
  ADD COLUMN packed  MEDIUMBLOB  NULL,
  ADD COLUMN nation  VARCHAR(16) NOT NULL DEFAULT '',
  ADD COLUMN placed  BOOLEAN     NOT NULL DEFAULT FALSE,     -- in a league: from the first attack on
  ADD COLUMN held_by BIGINT      NOT NULL DEFAULT 0,         -- who scouts or attacks it until raided_until
  ADD COLUMN scouted BOOLEAN     NOT NULL DEFAULT FALSE;     -- the attack has not begun yet
UPDATE village v SET packed = COMPRESS(CAST(state AS CHAR CHARACTER SET utf8mb4)), nation = COALESCE(JSON_UNQUOTE(JSON_EXTRACT(state, '$.nation')), ''),
  placed = rating <> 1000 OR EXISTS (SELECT 1 FROM battle b WHERE b.attacker_id = v.account_id AND b.state = 'settled' AND b.kind IN ('raid', 'barbarian'));
ALTER TABLE village DROP COLUMN state, DROP KEY ix_village_search, ADD KEY ix_village_rank (placed, rating DESC);
ALTER TABLE village CHANGE COLUMN packed state MEDIUMBLOB NOT NULL;

ALTER TABLE battle
  ADD COLUMN packed      MEDIUMBLOB NULL,
  ADD COLUMN sim         INT        NOT NULL DEFAULT 0,      -- the rules of battle it was recorded under, how many steps it has at most, and how long each takes:
  ADD COLUMN steps       INT        NOT NULL DEFAULT 0,      -- whoever hands in orders need not unpack the record
  ADD COLUMN step_ms     INT        NOT NULL DEFAULT 0,
  ADD COLUMN medals_won  INT        NOT NULL DEFAULT 0,      -- what all stars bring the attacker, and what none of them costs: settled with the offer
  ADD COLUMN medals_lost INT        NOT NULL DEFAULT 0;
UPDATE battle SET packed = COMPRESS(record), sim = COALESCE(JSON_EXTRACT(record, '$.simVersion'), 0), steps = COALESCE(JSON_EXTRACT(record, '$.maxTicks'), 0),
  step_ms = COALESCE(JSON_EXTRACT(record, '$.tickMs'), 0);
ALTER TABLE battle DROP COLUMN record, ADD KEY ix_battle_old (settled_at), ADD KEY ix_battle_unseen (defender_id, seen, state);
ALTER TABLE battle CHANGE COLUMN packed record MEDIUMBLOB NOT NULL;
-- Offers from before know nothing of their Medals.
UPDATE battle SET state = 'expired' WHERE state = 'offered';

-- Every town asks again and again whether somebody of its alliance calls for fighters: without this, all fifty members are read each time.
ALTER TABLE alliance_member ADD KEY ix_member_call (alliance_id, call_open), DROP KEY ix_member_alliance;

-- Alliance Medals: from those of the members, the strongest counting most. Whoever changes a member's Medals leaves a note here; the server's clock adds them up.
ALTER TABLE alliance ADD COLUMN medals INT NOT NULL DEFAULT 0, ADD KEY ix_alliance_medals (medals DESC), DROP KEY ix_alliance_glory, ADD KEY ix_alliance_glory (glory DESC);
CREATE TABLE medal_note (
  alliance_id BIGINT NOT NULL PRIMARY KEY
) ENGINE=InnoDB;
INSERT INTO medal_note (alliance_id) SELECT id FROM alliance;

-- The Tournament of Glory now begins at 1,001 and its last division at 20,160. Everybody keeps division and stars; whoever has not won a World War yet stands before it.
ALTER TABLE alliance MODIFY COLUMN glory INT NOT NULL DEFAULT 1000, MODIFY COLUMN first_star INT NOT NULL DEFAULT 0, MODIFY COLUMN best_star INT NOT NULL DEFAULT 0;
UPDATE alliance SET first_star = 0, best_star = 0, fades_at = 0, glory = 1000 WHERE glory = 0;
UPDATE alliance SET glory = CASE
    WHEN glory < 60   THEN 1001  + CEIL(glory * 1159 / 60)
    WHEN glory < 160  THEN 2160  + CEIL((glory - 60) * 1620 / 100)
    WHEN glory < 320  THEN 3780  + CEIL((glory - 160) * 2100 / 160)
    WHEN glory < 560  THEN 5880  + CEIL((glory - 320) * 2620 / 240)
    WHEN glory < 900  THEN 8500  + CEIL((glory - 560) * 3200 / 340)
    WHEN glory < 1400 THEN 11700 + CEIL((glory - 900) * 3900 / 500)
    WHEN glory < 2100 THEN 15600 + CEIL((glory - 1400) * 4560 / 700)
    ELSE 20160 + (glory - 2100) * 5 END
  WHERE glory <> 1000 OR best_star > 0;
UPDATE war_side s JOIN war w ON w.id = s.war_id JOIN alliance a ON a.id = s.alliance_id SET s.glory = a.glory WHERE w.state <> 'over';
UPDATE war_side s JOIN war w ON w.id = s.war_id JOIN war_side o ON o.war_id = s.war_id AND o.side = 1 - s.side SET s.glory = o.glory WHERE w.state <> 'over' AND s.alliance_id IS NULL;
