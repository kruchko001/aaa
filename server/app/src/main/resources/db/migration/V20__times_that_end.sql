-- A season is ranked one last time when its claim days begin. The server that writes this row does it, and then nothing changes any more: Seasons.java.
CREATE TABLE season_over (
  season INT    NOT NULL PRIMARY KEY,
  at     BIGINT NOT NULL
) ENGINE=InnoDB;

-- What stands on a board about a replay leaves together with its battle. Of all other news nothing is kept in this index but their numbers, one after the other.
ALTER TABLE alliance_news ADD COLUMN battle_id BIGINT AS (IF(kind = 'replay', n, NULL)) VIRTUAL;
ALTER TABLE alliance_news ADD KEY ix_news_battle (battle_id);

-- Applications that nobody has answered leave after a time.
ALTER TABLE alliance_ask ADD KEY ix_ask_at (at);

-- How far the game had come on that server, by its own clock: no other one falls behind it, and the next one does not begin earlier (Onward.java).
ALTER TABLE server_here ADD COLUMN clock BIGINT NOT NULL DEFAULT 0;
