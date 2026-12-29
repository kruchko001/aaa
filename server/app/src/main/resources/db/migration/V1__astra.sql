-- Times are UTC milliseconds from the server clock.
CREATE TABLE account (
  id          BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name        VARCHAR(24)  NOT NULL,
  secret_hash BINARY(32)   NOT NULL,
  created_at  BIGINT       NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One active session per account: a new sign-in replaces the row and so ends the older one.
CREATE TABLE session (
  account_id  BIGINT       NOT NULL PRIMARY KEY,
  token_hash  BINARY(32)   NOT NULL,
  last_seq    BIGINT       NOT NULL,
  opened_at   BIGINT       NOT NULL,
  seen_at     BIGINT       NOT NULL,
  UNIQUE KEY uq_session_token (token_hash),
  CONSTRAINT fk_session_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- The haven is one document with its own schema number. Columns beside it exist to be searched.
CREATE TABLE village (
  account_id   BIGINT   NOT NULL PRIMARY KEY,
  schema_no    INT      NOT NULL,
  revision     BIGINT   NOT NULL,
  state        JSON     NOT NULL,
  era          INT      NOT NULL,
  rating       INT      NOT NULL,
  shield_until BIGINT   NOT NULL,
  raided_until BIGINT   NOT NULL,
  updated_at   BIGINT   NOT NULL,
  KEY ix_village_search (rating, era),
  CONSTRAINT fk_village_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- The earlier answer to every action, so that a repeat changes nothing.
CREATE TABLE action_log (
  account_id BIGINT      NOT NULL,
  action_id  VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  code       VARCHAR(24) NOT NULL,
  at         BIGINT      NOT NULL,
  PRIMARY KEY (account_id, action_id),
  KEY ix_action_log_at (at),
  CONSTRAINT fk_action_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE battle (
  id             BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  attacker_id    BIGINT      NOT NULL,
  defender_id    BIGINT      NULL,
  request_id     VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  kind           VARCHAR(10) NOT NULL,             -- mission, raid, wanderer
  source         VARCHAR(40) NOT NULL,             -- mission or wanderer id
  opponent       VARCHAR(40) NOT NULL,
  state          VARCHAR(10) NOT NULL,             -- offered, active, settled, expired
  deadline       BIGINT      NOT NULL,             -- offer lapses / battle is settled without the player
  created_at     BIGINT      NOT NULL,
  started_at     BIGINT      NULL,
  settled_at     BIGINT      NULL,
  record         MEDIUMTEXT  NOT NULL,
  orders         MEDIUMTEXT  NOT NULL,
  outcome        TEXT        NULL,
  stars          INT         NULL,
  percent        INT         NULL,
  client_agreed  BOOLEAN     NULL,                 -- did the device reach the same hash?
  seen           BOOLEAN     NOT NULL DEFAULT FALSE,
  UNIQUE KEY uq_battle_request (attacker_id, request_id),
  KEY ix_battle_state (state, deadline),
  KEY ix_battle_attacker (attacker_id, state, created_at),
  KEY ix_battle_defender (defender_id, state, settled_at),
  CONSTRAINT fk_battle_attacker FOREIGN KEY (attacker_id) REFERENCES account (id) ON DELETE CASCADE,
  CONSTRAINT fk_battle_defender FOREIGN KEY (defender_id) REFERENCES account (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Everything that changes hands outside the ordinary village actions.
CREATE TABLE ledger (
  id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  account_id BIGINT      NOT NULL,
  battle_id  BIGINT      NULL,
  reason     VARCHAR(20) NOT NULL,
  resource   VARCHAR(12) NOT NULL,
  amount     BIGINT      NOT NULL,
  at         BIGINT      NOT NULL,
  KEY ix_ledger_account (account_id, at),
  CONSTRAINT fk_ledger_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
