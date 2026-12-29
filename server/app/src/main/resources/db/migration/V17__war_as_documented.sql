-- Whoever fights in a World War needs a Command Post. Until a town is saved the next time, it is taken for granted.
ALTER TABLE village ADD COLUMN post BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE village SET post = TRUE WHERE era >= 4;
-- How strong a War Base is, from 0 to 53: what it is worth to whoever wins a star there. Coalitions for attacks are formed until the war ends, so none are kept here.
ALTER TABLE war_member ADD COLUMN strength INT NOT NULL DEFAULT 0, DROP COLUMN allies;
UPDATE war_member SET strength = (era - 1) * 3 + 1;
-- How many World Wars an alliance has begun in this gauntlet.
ALTER TABLE alliance ADD COLUMN gauntlet_wars INT NOT NULL DEFAULT 0;
UPDATE alliance SET gauntlet_wars = 1;
-- What an alliance says about itself, and the language it speaks.
ALTER TABLE alliance ADD COLUMN motto VARCHAR(80) NOT NULL DEFAULT '', ADD COLUMN language VARCHAR(2) NOT NULL DEFAULT '';
