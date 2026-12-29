-- Battles of older simulation rules cannot be run any more; one that was under way would never settle.
UPDATE battle SET state = 'expired' WHERE state IN ('active', 'offered');

CREATE TABLE alliance (
  id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name            VARCHAR(24)  NOT NULL,
  emblem          INT          NOT NULL,
  doors           VARCHAR(4)   NOT NULL,             -- open: anyone may join, ask: somebody has to agree
  min_rating      INT          NOT NULL,
  xp              BIGINT       NOT NULL DEFAULT 0,
  glory           INT          NOT NULL DEFAULT 0,
  wins            INT          NOT NULL DEFAULT 0,
  draws           INT          NOT NULL DEFAULT 0,
  losses          INT          NOT NULL DEFAULT 0,
  members         INT          NOT NULL,
  war_id          BIGINT       NULL,                 -- the war that is under way
  search_size     INT          NOT NULL DEFAULT 0,   -- not 0: looking for an opponent
  search_since    BIGINT       NOT NULL DEFAULT 0,
  search_strength INT          NOT NULL DEFAULT 0,
  founded_at      BIGINT       NOT NULL,
  UNIQUE KEY uq_alliance_name (name),
  KEY ix_alliance_glory (glory),
  KEY ix_alliance_search (search_size, search_since)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE alliance_member (
  account_id  BIGINT  NOT NULL PRIMARY KEY,          -- nobody is in two alliances
  alliance_id BIGINT  NOT NULL,
  standing    INT     NOT NULL,                      -- 0 friend, 1 voice, 2 second, 3 speaker
  joined_at   BIGINT  NOT NULL,
  sent        INT     NOT NULL DEFAULT 0,
  war_ready   BOOLEAN NOT NULL DEFAULT TRUE,
  call_at     BIGINT  NOT NULL DEFAULT 0,            -- last call for fighters
  call_open   INT     NOT NULL DEFAULT 0,            -- room still wanted by it
  KEY ix_member_alliance (alliance_id),
  CONSTRAINT fk_member_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE,
  CONSTRAINT fk_member_alliance FOREIGN KEY (alliance_id) REFERENCES alliance (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE alliance_ask (
  alliance_id BIGINT NOT NULL,
  account_id  BIGINT NOT NULL,
  at          BIGINT NOT NULL,
  PRIMARY KEY (alliance_id, account_id),
  CONSTRAINT fk_ask_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE,
  CONSTRAINT fk_ask_alliance FOREIGN KEY (alliance_id) REFERENCES alliance (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- What the board of an alliance shows. No free text: every kind has its words in the client.
CREATE TABLE alliance_news (
  id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  alliance_id BIGINT      NOT NULL,
  at          BIGINT      NOT NULL,
  kind        VARCHAR(12) NOT NULL,
  who         VARCHAR(24) NOT NULL,
  other       VARCHAR(40) NOT NULL,
  n           INT         NOT NULL,
  KEY ix_news_alliance (alliance_id, id),
  CONSTRAINT fk_news_alliance FOREIGN KEY (alliance_id) REFERENCES alliance (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE war (
  id             BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  size           INT         NOT NULL,
  state          VARCHAR(8)  NOT NULL,               -- planning, battle, tally, over
  created_at     BIGINT      NOT NULL,
  planning_until BIGINT      NOT NULL,
  battle_until   BIGINT      NOT NULL,
  over_at        BIGINT      NULL,
  KEY ix_war_state (state, planning_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Names are copied: a war outlives the alliances in it.
CREATE TABLE war_side (
  war_id       BIGINT      NOT NULL,
  side         INT         NOT NULL,
  alliance_id  BIGINT      NULL,                     -- null: wanderers
  name         VARCHAR(24) NOT NULL,
  emblem       INT         NOT NULL,
  level        INT         NOT NULL,
  glory        INT         NOT NULL,
  result       VARCHAR(4)  NOT NULL DEFAULT '',      -- win, draw, loss
  glory_change INT         NOT NULL DEFAULT 0,
  xp_gain      INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (war_id, side),
  KEY ix_war_side_alliance (alliance_id, war_id),
  CONSTRAINT fk_side_war FOREIGN KEY (war_id) REFERENCES war (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE war_member (
  war_id       BIGINT      NOT NULL,
  side         INT         NOT NULL,
  place        INT         NOT NULL,                 -- 1 is the strongest
  account_id   BIGINT      NULL,
  name         VARCHAR(40) NOT NULL,
  era          INT         NOT NULL,
  nation       VARCHAR(16) NOT NULL,
  layout       MEDIUMTEXT  NOT NULL,                 -- frozen when the battle begins
  attacks_used INT         NOT NULL DEFAULT 0,
  stars_won    INT         NOT NULL DEFAULT 0,
  best_stars   INT         NOT NULL DEFAULT 0,       -- the best attack on this haven
  best_percent INT         NOT NULL DEFAULT 0,
  best_steps   INT         NOT NULL DEFAULT 0,
  best_by      VARCHAR(40) NOT NULL DEFAULT '',
  busy_until   BIGINT      NOT NULL DEFAULT 0,       -- somebody is attacking it
  paid         BOOLEAN     NOT NULL DEFAULT FALSE,
  PRIMARY KEY (war_id, side, place),
  KEY ix_war_member_account (account_id, war_id),
  KEY ix_war_member_paid (paid, war_id),
  CONSTRAINT fk_war_member_war FOREIGN KEY (war_id) REFERENCES war (id) ON DELETE CASCADE,
  CONSTRAINT fk_war_member_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- A battle in a war carries the war and who attacks whom. Wanderers attack without an account.
ALTER TABLE battle
  MODIFY COLUMN attacker_id BIGINT NULL,
  ADD COLUMN war_id     BIGINT NULL,
  ADD COLUMN war_side   INT    NOT NULL DEFAULT 0,
  ADD COLUMN war_place  INT    NOT NULL DEFAULT 0,
  ADD COLUMN war_target INT    NOT NULL DEFAULT 0,
  ADD KEY ix_battle_war (war_id, state, settled_at),
  ADD CONSTRAINT fk_battle_war FOREIGN KEY (war_id) REFERENCES war (id) ON DELETE SET NULL;
