-- The names of the research, laws and help of the alliances, War Bases with allied defenders, live events, seasons.

-- Battles of older simulation rules cannot be run any more; one that was under way would never settle.
UPDATE battle SET state = 'expired' WHERE state IN ('active', 'offered');
-- The towns of a war that was under way were written down under the old rules: it ends without a result.
UPDATE alliance SET war_id = NULL;
DELETE FROM war WHERE state <> 'over';

-- Old names. The towns themselves are brought up to date when they are next read; only what searches look at is changed here.
UPDATE battle SET kind = 'barbarian', source = REPLACE(source, 'wanderer-', 'barbarian-') WHERE kind = 'wanderer';
UPDATE ledger SET resource = CASE resource WHEN 'harvest' THEN 'food' WHEN 'alloy' THEN 'gold' WHEN 'aether' THEN 'oil'
  WHEN 'shards' THEN 'fragments' WHEN 'parts' THEN 'materials' ELSE resource END;
ALTER TABLE ledger MODIFY COLUMN resource VARCHAR(24) NOT NULL; -- blessings and troop tactics are booked too
UPDATE war_member SET nation = CASE nation WHEN 'tarnholt' THEN 'greece' WHEN 'skarnfell' THEN 'germany' WHEN 'vesperi' THEN 'japan'
  WHEN 'corvane' THEN 'rome' WHEN 'lorimere' THEN 'china' WHEN 'osierfold' THEN 'england' WHEN 'umbrel' THEN 'korea' WHEN 'halcyre' THEN 'france' ELSE nation END;
UPDATE village SET state = JSON_SET(state, '$.nation', CASE JSON_UNQUOTE(JSON_EXTRACT(state, '$.nation'))
  WHEN 'tarnholt' THEN 'greece' WHEN 'skarnfell' THEN 'germany' WHEN 'vesperi' THEN 'japan' WHEN 'corvane' THEN 'rome'
  WHEN 'lorimere' THEN 'china' WHEN 'osierfold' THEN 'england' WHEN 'umbrel' THEN 'korea' ELSE 'france' END)
  WHERE JSON_UNQUOTE(JSON_EXTRACT(state, '$.nation')) IN ('tarnholt', 'skarnfell', 'vesperi', 'corvane', 'lorimere', 'osierfold', 'umbrel', 'halcyre');

-- ---------------------------------------------------------------- laws and help
ALTER TABLE alliance
  ADD COLUMN laws     VARCHAR(2000) NOT NULL DEFAULT '{}',   -- levels by law, as every town of the alliance is told
  ADD COLUMN laws_at  BIGINT        NOT NULL DEFAULT 0,      -- when the last level was reached
  ADD COLUMN law_mark VARCHAR(24)   NOT NULL DEFAULT '';     -- the law that leaders ask everybody to pay for

CREATE TABLE alliance_law (
  alliance_id BIGINT      NOT NULL,
  law         VARCHAR(24) NOT NULL,
  level       INT         NOT NULL,
  points      INT         NOT NULL,                          -- towards the next level
  PRIMARY KEY (alliance_id, law),
  CONSTRAINT fk_law_alliance FOREIGN KEY (alliance_id) REFERENCES alliance (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Who has paid for what, by day (UTC): the report of today and of yesterday.
CREATE TABLE alliance_law_day (
  alliance_id BIGINT      NOT NULL,
  day         INT         NOT NULL,
  account_id  BIGINT      NOT NULL,
  law         VARCHAR(24) NOT NULL,
  points      INT         NOT NULL,
  times       INT         NOT NULL,
  PRIMARY KEY (alliance_id, day, account_id, law),
  KEY ix_law_day (day),
  CONSTRAINT fk_law_day_alliance FOREIGN KEY (alliance_id) REFERENCES alliance (id) ON DELETE CASCADE,
  CONSTRAINT fk_law_day_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Work that somebody has asked their allies to shorten. One request of each kind for everybody.
CREATE TABLE help (
  id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  alliance_id BIGINT      NOT NULL,
  account_id  BIGINT      NOT NULL,
  kind        VARCHAR(12) NOT NULL,                          -- building, library, university
  building    INT         NOT NULL,
  what        VARCHAR(24) NOT NULL,                          -- the building or the subject, for the list
  level       INT         NOT NULL,
  minutes     INT         NOT NULL,
  helpers     INT         NOT NULL,                          -- how many can still help
  ends_at     BIGINT      NOT NULL,                          -- when the work is done; tells it from any later work
  UNIQUE KEY uq_help_kind (account_id, kind),
  KEY ix_help_alliance (alliance_id, ends_at),
  CONSTRAINT fk_help_alliance FOREIGN KEY (alliance_id) REFERENCES alliance (id) ON DELETE CASCADE,
  CONSTRAINT fk_help_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE help_given (
  help_id    BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  PRIMARY KEY (help_id, account_id),
  CONSTRAINT fk_given_help FOREIGN KEY (help_id) REFERENCES help (id) ON DELETE CASCADE,
  CONSTRAINT fk_given_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------- who defends a War Base
ALTER TABLE war_member
  MODIFY COLUMN shield TEXT NULL,
  ADD COLUMN donated TEXT NULL,                              -- troops and troop tactics from allies, given on Planning Day
  ADD COLUMN hosts   TEXT NULL,                              -- everybody else who defends, frozen with the layout
  ADD COLUMN allies  TEXT NULL;                              -- coalition troops that join the attacks of this player

-- ---------------------------------------------------------------- live events
CREATE TABLE live_event (
  id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  lane        INT         NOT NULL,                          -- events of different lanes run side by side
  turn        INT         NOT NULL,
  event       VARCHAR(12) NOT NULL,
  starts_at   BIGINT      NOT NULL,
  ends_at     BIGINT      NOT NULL,
  claim_until BIGINT      NOT NULL,
  UNIQUE KEY uq_live_turn (lane, turn),
  KEY ix_live_until (claim_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE live_player (
  event_id    BIGINT       NOT NULL,
  account_id  BIGINT       NOT NULL,
  alliance_id BIGINT       NULL,                             -- the alliance one began the event in: contributions stay with it
  era         INT          NOT NULL,                         -- one's age at the beginning: it sets how much has to be looted
  pool        INT          NOT NULL,                         -- the group one is compared with
  pass        BOOLEAN      NOT NULL DEFAULT FALSE,
  counters    VARCHAR(400) NOT NULL DEFAULT '{}',
  claimed     VARCHAR(400) NOT NULL DEFAULT '',
  points      INT          NOT NULL DEFAULT 0,
  score       INT          NOT NULL DEFAULT 0,
  scored_at   BIGINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (event_id, account_id),
  KEY ix_live_score (event_id, score, scored_at),
  KEY ix_live_pool (event_id, pool, score),
  CONSTRAINT fk_live_event FOREIGN KEY (event_id) REFERENCES live_event (id) ON DELETE CASCADE,
  CONSTRAINT fk_live_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- The name is copied: what was reached stays, even if the alliance closes.
CREATE TABLE live_alliance (
  event_id    BIGINT       NOT NULL,
  alliance_id BIGINT       NOT NULL,
  name        VARCHAR(24)  NOT NULL,
  counters    VARCHAR(400) NOT NULL DEFAULT '{}',
  points      INT          NOT NULL DEFAULT 0,
  score       INT          NOT NULL DEFAULT 0,
  scored_at   BIGINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (event_id, alliance_id),
  KEY ix_live_alliance_score (event_id, score, scored_at),
  CONSTRAINT fk_live_alliance_event FOREIGN KEY (event_id) REFERENCES live_event (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------- seasons. Their number follows from the date alone
CREATE TABLE season_player (
  season      INT    NOT NULL,
  account_id  BIGINT NOT NULL,
  alliance_id BIGINT NULL,                                   -- the first alliance of the season: only it gets a share
  triumph     INT    NOT NULL DEFAULT 0,
  given       INT    NOT NULL DEFAULT 0,                     -- to the alliance
  step        INT    NOT NULL DEFAULT 0,                     -- the rank, counted from the last one
  claimed     INT    NOT NULL DEFAULT 0,                     -- 1 one's own reward, 2 that of the alliance
  reached_at  BIGINT NOT NULL,
  PRIMARY KEY (season, account_id),
  KEY ix_season_triumph (season, triumph, reached_at),
  KEY ix_season_step (season, step),
  CONSTRAINT fk_season_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- No reference to the alliance: a battle that books Triumph must not have to wait for one that is being changed.
CREATE TABLE season_alliance (
  season      INT    NOT NULL,
  alliance_id BIGINT NOT NULL,
  triumph     INT    NOT NULL DEFAULT 0,
  step        INT    NOT NULL DEFAULT 0,
  reached_at  BIGINT NOT NULL,
  PRIMARY KEY (season, alliance_id),
  KEY ix_season_alliance_triumph (season, triumph, reached_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
