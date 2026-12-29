-- For a million towns: whatever is kept leaves again one day, and is found without looking through everything (docs/ARCHITECTURE.md, "What is kept, and for how long").
-- Orders lie packed once a battle is over. While it runs they are the text they were.
ALTER TABLE battle MODIFY orders MEDIUMBLOB NOT NULL;
-- One row for each booking instead of one for each kind of goods.
CREATE TABLE booking (
  id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  account_id BIGINT      NOT NULL,
  battle_id  BIGINT      NULL,
  reason     VARCHAR(20) NOT NULL,
  amounts    JSON        NOT NULL,             -- {"food": 5, "gold": -3}
  at         BIGINT      NOT NULL,
  KEY ix_booking_account (account_id, at),
  CONSTRAINT fk_booking_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO booking (account_id, battle_id, reason, amounts, at)
  SELECT account_id, battle_id, reason, JSON_OBJECTAGG(resource, amount), at FROM (
    SELECT MIN(id) AS first, account_id, battle_id, reason, resource, SUM(amount) AS amount, at FROM ledger GROUP BY account_id, battle_id, reason, resource, at) each_kind
  GROUP BY account_id, battle_id, reason, at ORDER BY MIN(first);
DROP TABLE ledger;
RENAME TABLE booking TO ledger;
ALTER TABLE alliance_news DROP KEY ix_news_old, ADD KEY ix_news_at (at);
ALTER TABLE war ADD KEY ix_war_over (over_at);
ALTER TABLE letter ADD KEY ix_letter_until (until_at);
