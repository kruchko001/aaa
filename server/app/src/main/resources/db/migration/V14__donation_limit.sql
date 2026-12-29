-- Who has donated how many troops for the last call: {"account": troops}. A new call begins anew.
ALTER TABLE alliance_member ADD COLUMN call_given JSON NULL;
