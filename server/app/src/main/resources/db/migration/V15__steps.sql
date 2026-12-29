-- What a player does changes a few bytes of a town, so only these are written, into a small row of its own. The whole town is written when a session begins, when so
-- much has changed that it is worth it, and by everything that is not an ordinary action.
CREATE TABLE step (
  account_id BIGINT NOT NULL PRIMARY KEY,
  revision   BIGINT NOT NULL,            -- the town as it is now has this one
  base       BIGINT NOT NULL,            -- the revision of the town in village.state from which the change leads to today's. If it is another one, only village counts
  at         BIGINT NOT NULL,
  changed    BLOB   NULL,                -- packed like village.state; null: nothing has changed since
  done       BLOB   NOT NULL,            -- the last request of the session that is playing: whose it was, how far it had counted, and how each of its actions was answered
  stamp      BIGINT NOT NULL,            -- which write this was
  CONSTRAINT fk_step_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- From now on action_log holds only what is not in step.done: the last request of earlier sessions, and everything outside the ordinary actions.
ALTER TABLE session DROP COLUMN last_seq;
