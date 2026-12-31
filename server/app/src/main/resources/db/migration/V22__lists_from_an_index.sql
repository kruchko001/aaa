-- The best come first and, among equals, whoever was there first: only an index in just that order saves sorting everybody who takes part.
ALTER TABLE live_player DROP KEY ix_live_score, ADD KEY ix_live_score (event_id, score DESC, scored_at);
ALTER TABLE season_player DROP KEY ix_season_triumph, ADD KEY ix_season_triumph (season, triumph DESC, reached_at);
-- A war that is over and has not paid everybody yet. Whoever pays looks only there, and not in all wars of a month.
ALTER TABLE war ADD COLUMN owes BOOLEAN NOT NULL DEFAULT FALSE, ADD KEY ix_war_owes (owes);
UPDATE war w SET w.owes = TRUE WHERE w.state = 'over' AND EXISTS (SELECT 1 FROM war_member m WHERE m.war_id = w.id AND m.paid = FALSE AND m.account_id IS NOT NULL);
