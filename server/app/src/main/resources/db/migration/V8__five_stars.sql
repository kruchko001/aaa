-- Up to five stars, detachments, commanders, drones that are flown and no longer trained.

-- Battles of older simulation rules cannot be run any more. An offer lapses; a battle that was under way is called off by the server, and the army comes home.
UPDATE battle SET state = 'expired' WHERE state = 'offered';
-- A war that was under way had other stars and defenders that are gone: it ends without a result.
UPDATE alliance SET war_id = NULL;
DELETE FROM war WHERE state <> 'over';
-- Towns have been paid back for what they had of it (OldNames.java).
DELETE FROM content_known WHERE kind = 'unit' AND id = 'drone';
-- The Library and the University teach something else now. Towns get as large a share of it as they had of the old (Json.java); whoever studied is paid back.
DELETE FROM content_known WHERE kind = 'subject' AND id NOT LIKE 'd-%';
DELETE FROM help WHERE kind <> 'building';

-- Attacks of other players: peace nobody is told of, and what a defender can claim. host_id: whose town somebody fought against a copy of.
ALTER TABLE village ADD COLUMN quiet BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE battle
  ADD COLUMN host_id     BIGINT       NULL,
  ADD COLUMN award       VARCHAR(400) NULL,
  ADD COLUMN award_taken BOOLEAN      NOT NULL DEFAULT FALSE,
  ADD KEY ix_battle_host (host_id, state, settled_at),
  ADD CONSTRAINT fk_battle_host FOREIGN KEY (host_id) REFERENCES account (id) ON DELETE SET NULL;

-- A town opened to one's own alliance for friendly battles. One for each player.
CREATE TABLE challenge (
  id          BIGINT  NOT NULL AUTO_INCREMENT PRIMARY KEY,
  alliance_id BIGINT  NOT NULL,
  account_id  BIGINT  NOT NULL,
  war_base    BOOLEAN NOT NULL,
  at          BIGINT  NOT NULL,
  UNIQUE KEY uq_challenge_account (account_id),
  CONSTRAINT fk_challenge_alliance FOREIGN KEY (alliance_id) REFERENCES alliance (id) ON DELETE CASCADE,
  CONSTRAINT fk_challenge_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- The board now also tells of battles and challenges, by their number.
ALTER TABLE alliance_news MODIFY COLUMN n BIGINT NOT NULL;

-- The War Chest somebody has earned, by its name in the inventory; empty for none. spied: what Spies can find out about the town, frozen with its layout.
ALTER TABLE war_member
  ADD COLUMN chest VARCHAR(16) NOT NULL DEFAULT '',
  ADD COLUMN spied TEXT NULL;

-- Letters for the inbox. reader: 'all', 'town:<account>' or 'alliance:<id>'. words: {"en": ["title", "text"], "de": [...]}; a leader's letter to the
-- alliance is {"say": ["name", "<number of the phrase>"]}. gift: a reward as the game data write it, or null. newcomers: also for towns founded later.
CREATE TABLE letter (
  id        BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  reader    VARCHAR(40) NOT NULL,
  words     JSON        NOT NULL,
  gift      JSON        NULL,
  newcomers BOOLEAN     NOT NULL DEFAULT FALSE,
  from_at   BIGINT      NOT NULL,
  until_at  BIGINT      NOT NULL,
  KEY ix_letter_reader (reader, until_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- Read, or its gift claimed.
CREATE TABLE letter_done (
  letter_id  BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  at         BIGINT NOT NULL,
  PRIMARY KEY (letter_id, account_id),
  CONSTRAINT fk_letter_done_letter FOREIGN KEY (letter_id) REFERENCES letter (id) ON DELETE CASCADE,
  CONSTRAINT fk_letter_done_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO letter (reader, words, gift, newcomers, from_at, until_at) VALUES ('all',
  '{"en": ["Welcome to Astra", "Your town is small today. Build Houses, look after your Farms and Caravans, and take one age after the other. Here is something to begin with."],
    "de": ["Willkommen bei Astra", "Deine Stadt ist heute noch klein. Baue Häuser, kümmere dich um deine Farmen und Karawanen und nimm ein Zeitalter nach dem anderen. Hier ist etwas für den Anfang."],
    "es": ["Te damos la bienvenida a Astra", "Tu ciudad todavía es pequeña. Construye Casas, cuida tus Granjas y Caravanas, y avanza era por era. Aquí tienes algo para empezar."],
    "fr": ["Bienvenue dans Astra", "Votre ville est encore petite. Construisez des Maisons, occupez-vous de vos Fermes et de vos Caravanes, et franchissez les âges un par un. Voici de quoi commencer."]}',
  '{"loot": {"crowns": 10}, "items": {"present": 1}}', TRUE, 0, 4102444800000);

-- Recruit a Friend: everybody's code, and who came with it. claimed: the ages whose rewards the recruiter has had, one bit for each.
ALTER TABLE account ADD COLUMN recruit_code VARCHAR(8) NULL, ADD UNIQUE KEY uq_account_recruit (recruit_code);
CREATE TABLE recruit (
  account_id BIGINT NOT NULL PRIMARY KEY,           -- nobody is recruited twice
  by_id      BIGINT NOT NULL,
  at         BIGINT NOT NULL,
  claimed    INT    NOT NULL DEFAULT 0,
  KEY ix_recruit_by (by_id),
  CONSTRAINT fk_recruit_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE,
  CONSTRAINT fk_recruit_by FOREIGN KEY (by_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Link Device: what the device that has a town shows for some minutes, only as a hash. Used once.
CREATE TABLE link_code (
  account_id BIGINT     NOT NULL PRIMARY KEY,
  code_hash  BINARY(32) NOT NULL,
  until_at   BIGINT     NOT NULL,
  UNIQUE KEY uq_link_code (code_hash),
  CONSTRAINT fk_link_code_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- The keys of the devices that were linked. That of the first device stands in account.
CREATE TABLE account_key (
  account_id  BIGINT     NOT NULL,
  secret_hash BINARY(32) NOT NULL,
  created_at  BIGINT     NOT NULL,
  PRIMARY KEY (account_id, secret_hash),
  CONSTRAINT fk_account_key_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
