-- What somebody asks their allies to help with. Eight lessons of the Library have names that did not fit, and asking for help with them failed.
ALTER TABLE help MODIFY COLUMN what VARCHAR(40) NOT NULL;
