-- What members of an alliance write to each other stands among the news: kind "chat", n is the account of the writer.
ALTER TABLE alliance_news ADD COLUMN words VARCHAR(160) NOT NULL DEFAULT '', ADD KEY ix_news_kind (alliance_id, kind, at), ADD KEY ix_news_old (kind, at);

-- Until when the people who run the game let nobody read what this player writes; 0: no limit.
ALTER TABLE account ADD COLUMN muted_until BIGINT NOT NULL DEFAULT 0;

-- Messages that somebody has reported, with their words, because the message itself may be deleted meanwhile.
CREATE TABLE chat_report (
  news_id     BIGINT       NOT NULL,
  reporter    BIGINT       NOT NULL,
  writer      BIGINT       NOT NULL,
  alliance_id BIGINT       NOT NULL,
  words       VARCHAR(160) NOT NULL,
  said_at     BIGINT       NOT NULL,
  at          BIGINT       NOT NULL,
  PRIMARY KEY (news_id, reporter),
  KEY ix_report_at (at),
  CONSTRAINT fk_report_reporter FOREIGN KEY (reporter) REFERENCES account (id) ON DELETE CASCADE,
  CONSTRAINT fk_report_writer FOREIGN KEY (writer) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One line for each message somebody has complained about.
CREATE SQL SECURITY INVOKER VIEW complaint AS
SELECT r.news_id, r.writer, a.name, COUNT(*) AS times, MAX(r.words) AS words, r.alliance_id, r.said_at, MAX(r.at) AS last_at, a.muted_until
FROM chat_report r JOIN account a ON a.id = r.writer
GROUP BY r.news_id, r.writer, a.name, r.alliance_id, r.said_at, a.muted_until;

-- Maintenance: between the two times nobody gets in. There is exactly one row.
CREATE TABLE pause (
  id       TINYINT NOT NULL PRIMARY KEY DEFAULT 1,
  from_at  BIGINT  NOT NULL,
  until_at BIGINT  NOT NULL,
  CONSTRAINT one_pause CHECK (id = 1)
) ENGINE=InnoDB;
INSERT INTO pause (id, from_at, until_at) VALUES (1, 0, 0);
