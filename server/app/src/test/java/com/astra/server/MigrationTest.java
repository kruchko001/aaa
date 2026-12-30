package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.rules.Command;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;

/** A database that was in use before the names of the research were taken over. */
class MigrationTest {
    private static final String OLD_TOWN = """
            {"schema":4,"nextId":20,"resources":{"harvest":5000,"alloy":4000,"aether":300,"shards":70,"parts":9,"supplies":12},
             "buildings":[{"id":1,"type":"starhearth","level":9,"x":25,"y":25,"since":0,"job":null},{"id":2,"type":"grove","level":8,"x":20,"y":25,"since":1000,"job":null},
              {"id":3,"type":"quarry","level":7,"x":31,"y":25,"since":1000,"job":{"startedAt":5,"endsAt":10,"paid":{"harvest":3}}},
              {"id":4,"type":"archive","level":5,"x":12,"y":12,"since":0,"job":null},{"id":5,"type":"sanctum","level":6,"x":16,"y":12,"since":0,"job":null},
              {"id":6,"type":"yard","level":1,"x":20,"y":12,"since":0,"job":null},{"id":7,"type":"stonechoir","level":1,"x":24,"y":12,"since":0,"job":null},
              {"id":8,"type":"cinderpot","level":2,"x":30,"y":12,"since":0,"job":null},{"id":9,"type":"findhall","level":1,"x":12,"y":18,"since":0,"job":null}],
             "nation":"skarnfell","stock":{"warden":20,"slinger":5,"mend":2,"surge":1,"gnat":2},"unitLevels":{"warden":6,"slinger":5,"ramhorn":6,"rattler":1},
             "queues":{"muster":{"since":4,"batches":[{"item":"warden","count":3,"eachMs":9,"paidEach":{"harvest":30}}]}},"study":{"unit":"slinger","startedAt":1,"endsAt":9,"paid":{"alloy":5}},
             "land":[9,10],"clearing":null,"guests":[{"unit":"ramhorn","level":5,"count":2,"from":"warden"}],"spoils":{"harvest":100},
             "stats":{"level:starhearth":9,"built:lodge":3,"raidsWon":4,"captains":1},"claimed":["g-muster","g-lodge","yard"],"missionStars":{"cold-kiln":3,"white-kettle":2},
             "learned":{"furrows":4,"footings":2,"orla-1":1},"lessons":{"archive":{"subject":"coats","startedAt":1,"endsAt":99999999999999,"paid":{"alloy":7}}},
             "finds":[{"id":11,"house":"findhall","kind":"f-bowl","rank":2,"wing":"home","traits":["gathering","damage:muster"],"polish":[1,0]},
              {"id":12,"house":"roundhouse","kind":"c-ada","rank":1,"wing":"","traits":["stores"],"polish":[0]}],
             "nextVisit":0,"captains":{"shieldmaiden":{"level":3,"restUntil":0}},"leader":"shieldmaiden","gear":{"g-vest":2},"worn":{"warden":"g-vest"},"luck":77}""";

    private static Flyway flyway(MySQLContainer<?> mysql, String target) {
        return Flyway.configure().dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword()).target(target).load();
    }

    @Test
    void anOlderDatabaseIsBroughtUpToDate() {
        try (MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")) {
            mysql.start();
            flyway(mysql, "4").migrate();
            JdbcClient db = JdbcClient.create(new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword()));
            for (int id = 1; id <= 2; id++) {
                db.sql("INSERT INTO account (id, name, secret_hash, created_at) VALUES (?, ?, ?, 0)").params(id, "Town " + id, new byte[32]).update();
                db.sql("INSERT INTO village (account_id, schema_no, revision, state, era, rating, shield_until, raided_until, updated_at) VALUES (?, 4, 1, ?, 9, 1000, 0, 0, 0)")
                        .params(id, id == 1 ? OLD_TOWN : OLD_TOWN.replace("\"skarnfell\"", "\"\"")).update();
            }
            for (List<Object> b : List.<List<Object>>of(List.of("a", "wanderer", "wanderer-7", "settled"), List.of("b", "raid", "", "active"), List.of("c", "raid", "", "offered"))) {
                db.sql("INSERT INTO battle (attacker_id, request_id, kind, source, opponent, state, deadline, created_at, record, orders) VALUES (1, ?, ?, ?, 'x', ?, 0, 0, '{}', '[]')")
                        .params(b).update();
            }
            db.sql("INSERT INTO ledger (account_id, reason, resource, amount, at) VALUES (1, 'loot', 'aether', 5, 0), (1, 'loot', 'harvest', 7, 0), (1, 'loot', 'harvest', 1, 0), (1, 'raided', 'alloy', -2, 0)").update();
            db.sql("INSERT INTO alliance (id, name, emblem, doors, min_rating, members, war_id, founded_at) VALUES (1, 'Old Friends', 1, 'open', 0, 1, 2, 0)").update();
            db.sql("INSERT INTO alliance (id, name, emblem, doors, min_rating, members, glory, founded_at) VALUES (2, 'Winners', 1, 'open', 0, 0, 170, 0)").update();
            for (int war = 1; war <= 2; war++) {
                db.sql("INSERT INTO war (id, size, state, created_at, planning_until, battle_until) VALUES (?, 1, ?, 0, 0, 0)").params(war, war == 1 ? "over" : "battle").update();
                db.sql("INSERT INTO war_side (war_id, side, alliance_id, name, emblem, level, glory) VALUES (?, 0, 1, 'Old Friends', 1, 1, 0)").param(war).update();
                db.sql("INSERT INTO war_member (war_id, side, place, account_id, name, era, nation, layout) VALUES (?, 0, 1, 1, 'Town 1', 9, 'umbrel', '[]')").param(war).update();
            }

            flyway(mysql, "latest").migrate();

            assertEquals(List.of("barbarian barbarian-7 settled", "raid  expired", "raid  expired"),
                    db.sql("SELECT CONCAT(kind, ' ', source, ' ', state) FROM battle ORDER BY id").query(String.class).list());
            assertEquals(List.of("loot {\"oil\": 5, \"food\": 8}", "raided {\"gold\": -2}"),
                    db.sql("SELECT CONCAT(reason, ' ', amounts) FROM ledger ORDER BY id").query(String.class).list());
            assertEquals(List.of(1L), db.sql("SELECT id FROM war").query(Long.class).list(), "a war under the old rules ends without a result");
            assertEquals("korea", db.sql("SELECT nation FROM war_member").query(String.class).single());
            assertEquals(List.of(1_000, 3_780 + 132), db.sql("SELECT glory FROM alliance ORDER BY id").query(Integer.class).list(), "before the first win, and as far into the third division as before");
            assertTrue(db.sql("SELECT war_id FROM alliance WHERE id = 1").query(Long.class).list().contains(null));
            assertEquals("{}", db.sql("SELECT laws FROM alliance WHERE id = 1").query(String.class).single());
            assertEquals(List.of("germany", ""), db.sql("SELECT nation FROM village ORDER BY account_id").query(String.class).list(),
                    "searches read the nation from the document");

            assertEquals(List.of(0L, 0L), db.sql("SELECT closed_until FROM account").query(Long.class).list(), "nobody's town is closed");
            assertEquals(0, db.sql("SELECT COUNT(*) FROM suspect").query(Integer.class).single());

            Content content = Content.loadBundled();
            Json json = new Json(new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true), new VillageRules(content), content);
            check(json.readVillage(db.sql("SELECT CONVERT(UNCOMPRESS(state) USING utf8mb4) FROM village WHERE account_id = 1").query(String.class).single()));
        }
    }

    /** Bastions took four tiles once and take twelve now: each goes to the nearest place it fits, or is taken down and paid back. */
    @Test
    void bastionsFindANewPlace() throws Exception {
        Content content = Content.loadBundled();
        VillageRules rules = new VillageRules(content);
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, rules, content);
        Village v = Village.create(content, 0);
        int[][] stood = {{25, 18}, {18, 29}, {34, 29}, {25, 34}};
        for (int[] at : stood) { // a wall on both sides of each, as people build them
            put(v, "bastion", 3, at[0], at[1]);
            put(v, "wall", 1, at[0] - 1, at[1]);
            put(v, "wall", 1, at[0] + 2, at[1]);
        }
        int first = v.buildings.stream().filter(b -> b.type.equals("bastion")).findFirst().orElseThrow().id;
        v.plans.put("home", new java.util.TreeMap<>(java.util.Map.of(first, 1234, 1, 77)));
        long gold = v.amount("gold");
        Village now = old(json, mapper, v);
        List<Village.Building> bastions = now.buildings.stream().filter(b -> b.type.equals("bastion")).toList();
        assertEquals(4, bastions.size());
        assertEquals(List.of(0, 3, 1, 2), bastions.stream().map(b -> b.turn).toList(), "their backs to the town");
        for (int i = 0; i < 4; i++) {
            Village.Building b = bastions.get(i);
            assertTrue(rules.free(now, content.building("bastion"), b.turn, b.x, b.y, b.id), "nothing stands in the way of another");
            assertTrue(Math.abs(b.x + 1 - stood[i][0]) + Math.abs(b.y + 1 - stood[i][1]) <= 6, "not far from where it was: " + b.x + " " + b.y);
            assertEquals(content.building("bastion").top(8), b.level, "as good as in its age");
        }
        assertEquals(java.util.Set.of(1), now.plans.get("home").keySet(), "a layout has to be told anew where they stand");
        assertEquals(gold, now.amount("gold"));
        assertEquals(now.buildings.size(), old(json, mapper, now).buildings.size());

        for (int tile = 0; tile < content.rules.gridSize * content.rules.gridSize; tile++) { // walls on every tile that is left
            int x = tile % content.rules.gridSize;
            int y = tile / content.rules.gridSize;
            if (rules.free(v, content.building("wall"), 0, x, y, 0)) {
                put(v, "wall", 1, x, y);
            }
        }
        Village full = old(json, mapper, v);
        long back = 0;
        for (int level = 1; level <= content.building("bastion").top(8); level++) {
            back += content.building("bastion").at(level).cost.get("gold");
        }
        long left = full.buildings.stream().filter(b -> b.type.equals("bastion")).count();
        assertTrue(left < 4, "there is no room for all of them");
        assertEquals(gold + (4 - left) * back, full.amount("gold"));
    }

    /** Artifacts had no type and could stand in either hall. As many as there are exhibits for stay on display, nothing is lost, and what they give stays. */
    @Test
    void artifactsMoveIntoExhibits() throws Exception {
        Content content = Content.loadBundled();
        VillageRules rules = new VillageRules(content);
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, rules, content);
        Village v = Village.create(content, 0);
        put(v, "museum", 1, 12, 12);
        put(v, "alliancegate", 1, 40, 12);
        com.fasterxml.jackson.databind.node.ObjectNode town = mapper.valueToTree(v);
        town.put("schema", 6);
        String[] traits = {"stores", "hp:barracks", "damage:barracks", "strength", "light"};
        for (int i = 0; i < 9; i++) {
            var f = town.withArray("finds").addObject();
            f.put("id", 100 + i).put("house", "museum").put("kind", i % 2 == 0 ? "f-mask" : "f-crown").put("rank", 1 + i % 5).put("wing", i < 4 ? "home" : i < 7 ? "war" : "");
            for (int t = 0; t < 5; t++) {
                f.withArray("traits").add(traits[(i + t) % 5]);
                f.withArray("polish").add(t == 0 ? 10 : 3);
            }
        }
        Village now = json.readVillage(town.toString());
        assertEquals(9, now.finds.size());
        for (String hall : List.of("home", "war")) {
            assertEquals(rules.museum.exhibits(content.museum.types.get(0), hall, 1) + rules.museum.exhibits(content.museum.types.get(1), hall, 1), now.finds.stream().filter(f -> f.wing.equals(hall)).count(), "every exhibit for weapons and armor is taken: " + hall);
            for (Content.TypeDef t : content.museum.types) {
                assertTrue(now.finds.stream().filter(f -> f.wing.equals(hall) && rules.museum.typeOf(f).equals(t.id)).count() <= rules.museum.exhibits(t, hall, 1));
            }
        }
        for (Village.Find f : now.finds) {
            assertTrue(f.wing.isEmpty() || f.wing.equals(content.find(f.kind).hall));
            assertEquals(List.of(10, 4, 4, 4, 4), f.levels);
            assertEquals(5, f.traits.size());
            assertEquals(1 + (f.id - 100) % 5, f.rank);
        }
        assertEquals(List.of("weapon", "armor"), now.finds.stream().filter(f -> f.id >= 107).map(f -> content.find(f.kind).type).toList(), "what it gives decides");
        assertEquals(mapper.writeValueAsString(now), mapper.writeValueAsString(json.readVillage(mapper.writeValueAsString(now))), "a town of today is left alone");
    }

    /** The Library and the University teach other things now, and far more of them. A town gets as large a share of those as it had of the old ones. */
    @Test
    void whatWasLearnedBecomesAShareOfWhatThereIsNow() throws Exception {
        Content content = Content.loadBundled();
        VillageRules rules = new VillageRules(content);
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, rules, content);
        Village v = Village.create(content, 0);
        v.buildings.get(0).level = 12; // the twelfth age, and what stood in it had one level for each age since its first
        put(v, "library", 8, 12, 12);
        put(v, "university", 6, 17, 12);
        put(v, "museum", 6, 22, 12);
        long all = content.growth.subjects.stream().filter(s -> s.school.equals("library"))
                .mapToLong(s -> java.util.stream.IntStream.rangeClosed(1, s.most).filter(n -> rules.growth.lessonEra(s.id, n) <= 12).count()).sum();
        int some = -1;
        for (int[] had : new int[][] {{306, 0}, {153, 74}, {1, 1}}) { // all there was up to that age, half of it, next to nothing
            v.learned.clear();
            v.learned.put("fortification", had[0] - had[0] / 3);
            v.learned.put("banking", had[0] / 3);
            v.learned.put("catherine-1", had[1]);
            v.learned.put("d-allterrain", 1);
            v.learned.values().removeIf(level -> level == 0);
            Village now = old(json, mapper, v);
            assertEquals(2, now.learned.remove("d-allterrain"), "the first level is a lesson too now");
            int technologies = 0;
            int skills = 0;
            for (var e : now.learned.entrySet()) {
                Content.SubjectDef s = content.subject(e.getKey());
                assertTrue(rules.growth.lessonEra(s.id, e.getValue()) <= 12, s.id + " comes later");
                assertTrue(rules.growth.prepared(now, s, e.getValue()), s.id + " builds on something that is missing");
                assertFalse(rules.growth.strikes(s.id), "nobody gets what is paid in Sapphires");
                technologies += s.school.equals("library") ? e.getValue() : 0;
                skills += s.school.equals("university") ? e.getValue() : 0;
            }
            assertEquals((double) had[0] / 306, (double) technologies / all, .01);
            assertEquals(had[1] > 0, skills > 0);
            assertTrue(some < 0 || technologies < some);
            some = technologies;
            assertEquals(mapper.writeValueAsString(now), mapper.writeValueAsString(json.readVillage(mapper.writeValueAsString(now))), "once only");
        }
    }

    /** There was one level for each age once. Everything keeps its age: the best level of it that this age allows, and never one of a later age. */
    @Test
    void everythingKeepsItsAge() {
        Content content = Content.loadBundled();
        VillageRules rules = new VillageRules(content);
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, rules, content);
        com.fasterxml.jackson.databind.node.ObjectNode old = mapper.valueToTree(Village.create(content, 0));
        old.put("schema", 7);
        com.fasterxml.jackson.databind.node.ArrayNode buildings = old.putArray("buildings");
        Object[][] had = {{"towncenter", 9, 9}, {"barracks", 9, 9}, {"farm", 6, 6}, {"tower", 9, 9}, {"library", 4, 8}, {"waracademy", 5, 9}, {"wall", 5, 7}, {"pyramids", 1, 9}, {"embassy", 0, 0}, {"manufactory", 1, 9}};
        int id = 1;
        for (Object[] b : had) {
            buildings.addObject().put("id", id++).put("type", (String) b[0]).put("level", (int) b[1]).put("x", 20).put("y", 20);
        }
        com.fasterxml.jackson.databind.node.ObjectNode job = buildings.addObject().put("id", id).put("type", "caravan").put("level", 5).putObject("job"); // on its way to the sixth
        job.put("startedAt", 1).put("endsAt", Long.MAX_VALUE).putObject("paid").put("food", 7);
        old.putObject("unitLevels").put("soldier", 9).put("archer", 7);
        old.putObject("study").put("unit", "archer").put("startedAt", 1).put("endsAt", Long.MAX_VALUE).putObject("paid");
        old.putObject("generals").putObject("alexander").put("level", 12); // five for each age from the sixth on: the eighth
        old.putObject("learned").put("tech-pottery", 5).put("d-inspiration", 2);
        old.putObject("missionStars").put("home", 5).put("medja", 5).put("assyria", 4);
        old.put("paved", 6);
        com.fasterxml.jackson.databind.node.ArrayNode things = old.putArray("things");
        for (String kind : List.of("chest", "deposit", "tree", "camp", "stag", "seep")) { // nobody finds oil in the ninth age any more than in the eighth: it is of one age each
            things.addObject().put("id", id++).put("kind", kind).put("x", 10).put("y", 10).put("left", 4);
        }
        old.putObject("comesAt").put("game", 5).put("growth", 6);
        old.putArray("finds").addObject().put("id", id++).put("house", "museum").put("kind", content.growth.finds.get(0).id).put("rank", 1).putArray("traits").add("strength").add("hp:recon");
        old.putObject("bag").put("s-any-480", 2).put("s-any-60", 1).put("s-study-15", 3);
        old.putArray("claimed").add("g-house").add("12m11");
        old.put("tickets", 4).put("prizes", 1);
        old.put("racks", 3).putArray("assemblies").addObject().put("id", id).put("part", "gears").put("count", 2).putObject("paidEach").put("food", 9);
        old.putObject("resources").put("food", 1);
        int pieces = id;
        for (String[] p : new String[][] {{"m-kit", "archer", "0"}, {"m-kit", "machinegun", "1"}, {"m-kit", "", "0"}}) {
            old.withArray("pieces").addObject().put("id", id++).put("kind", p[0]).put("level", 2).put("on", p[1]).put("place", Integer.parseInt(p[2]));
        }
        old.withArray("lines").addObject().put("material", "iron").put("since", 1);
        old.withArray("lines").addObject().put("material", "").put("since", 1);
        old.withArray("lines").addObject().put("material", "carbon").put("since", 1);
        old.putObject("met").put("c-hatshepsut", 1).put("c-other", 0);

        Village v = json.readVillage(old.toString());
        assertEquals(List.of("chest-4", "deposit-3", "tree-2", "camp-persian", "stag", "seep-2"), v.things.stream().map(t -> t.kind).toList());
        v.things.forEach(t -> assertEquals(content.thing(t.kind).uses, t.left, t.kind));
        assertEquals(java.util.Map.of("game", 5L), v.comesAt, "what no longer exists would come for ever");
        assertEquals(List.of("strength:shooting", "hp:airstrip"), v.finds.get(0).traits);
        assertEquals(List.of(6, 2, 0), List.of(v.racks, v.received, v.assemblies.size()));
        assertEquals(java.util.Map.of("s-any-360", 2, "s-any-60", 5, "s-study-30", 3), v.bag);
        assertEquals(java.util.Set.of("g-house"), v.claimed, "a quest that is gone");
        assertEquals(List.of("archer", "", ""), v.pieces.stream().map(p -> p.on).toList(), "who is not ready for it lays it down");
        assertEquals(pieces, v.pieces.get(0).id);
        assertEquals(2, v.lines.size(), "the third slot opens later");
        assertEquals(100, v.amount("carbon"), "and what was in it is paid out");
        assertEquals(19, v.amount("food"), "components were being made of other materials: they are paid back");
        assertEquals(Village.SCHEMA, v.schema);
        for (int i = 0; i < had.length; i++) {
            Village.Building b = v.buildings.get(i);
            int age = (int) had[i][2];
            assertEquals(age == 0, b.level == 0, b.type);
            if (b.type.equals("towncenter")) {
                assertEquals(age, b.level, "its level is the age");
            } else if (age > 0) {
                Content.BuildingDef def = content.building(b.type);
                assertTrue(b.level == 1 || def.at(b.level).era <= age, b.type + " is of a later age now");
                assertTrue(b.level == def.levels.size() || def.at(b.level + 1).era > age, b.type + " could be better in its age");
            }
        }
        Village.Building caravan = v.buildings.get(had.length);
        assertTrue(caravan.job == null, "what was being built is finished");
        assertEquals(content.building("caravan").top(6), caravan.level);
        assertEquals(content.unit("soldier").top(9), v.unitLevel("soldier"));
        assertEquals(content.unit("archer").top(9), v.unitLevel("archer"), "it was studied for the ninth age, and that is finished");
        assertTrue(v.study == null);
        assertEquals(content.unit("alexander").top(8), v.generals.get("alexander").level);
        assertEquals(5, v.learned.get("tech-pottery"));
        assertTrue(rules.command.directiveLevel(v, "d-inspiration") <= content.directive("d-inspiration").levels.size());
        assertEquals(java.util.Map.of("assyria", 4), v.missionStars, "where a campaign begins nobody fights any more");
        assertEquals(6, content.building("road").at(v.paved).era);
        String now = mapper.valueToTree(v).toString();
        assertEquals(now, mapper.valueToTree(json.readVillage(now)).toString(), "and that happens once");
    }

    private static void put(Village v, String type, int level, int x, int y) {
        Village.Building b = new Village.Building();
        b.id = v.nextId++;
        b.type = type;
        b.level = level;
        b.x = x;
        b.y = y;
        v.buildings.add(b);
    }

    /** The town as it was written before bastions grew. */
    private static Village old(Json json, ObjectMapper mapper, Village v) throws Exception {
        return json.readVillage(narrow(mapper, v).put("schema", 6).toString());
    }

    /** A town on the ground of 54 tiles with eight plots in a row, as it was up to schema 8. */
    private static com.fasterxml.jackson.databind.node.ObjectNode narrow(ObjectMapper mapper, Village v) {
        com.fasterxml.jackson.databind.node.ObjectNode town = mapper.valueToTree(v);
        com.fasterxml.jackson.databind.node.ArrayNode land = town.putArray("land");
        v.land.forEach(plot -> land.add(plot / 9 * 8 + plot % 9));
        town.remove("clearings"); // there was only one at a time
        for (Village.Clearing c : v.clearings) {
            town.set("clearing", mapper.valueToTree(c));
            town.withObject("/clearing").put("plot", c.plot / 9 * 8 + c.plot % 9);
        }
        v.plans.forEach((name, plan) -> plan.forEach((id, tile) -> {
            int turn = tile / 3600;
            int off = id == 1 ? 1 : 0; // the Town Center was smaller, around the same middle
            town.withObject("/plans/" + name).put(String.valueOf(id), (turn * 54 + tile / 60 % 60 + off) * 54 + tile % 60 + off);
        }));
        town.get("buildings").forEach(b -> {
            int off = b.get("type").asText().equals("towncenter") ? 1 : b.get("type").asText().equals("museum") ? -1 : 0; // so was the Museum larger
            ((com.fasterxml.jackson.databind.node.ObjectNode) b).put("x", b.get("x").asInt() + off).put("y", b.get("y").asInt() + off);
        });
        return town;
    }

    /** Four directives were learned once and are found in chests now. Whoever knew one has its charges, and what was being learned is paid back. */
    @Test
    void learnedDirectivesBecomeCharges() throws Exception {
        Content content = Content.loadBundled();
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, new VillageRules(content), content);
        Village v = Village.create(content, 0);
        v.learned.put("d-valor", 2);
        v.learned.put("d-agility", 1);
        v.directives.addAll(List.of("d-valor", "d-cripple", "d-interference", "", "", ""));
        Village.Lesson l = new Village.Lesson();
        l.subject = "d-cripple";
        l.endsAt = 5;
        l.paid.put("oil", 450_000L);
        v.lessons.put("dronefactory", l);
        Village now = json.readVillage(narrow(mapper, v).put("schema", 8).toString());
        assertEquals(java.util.Map.of("d-valor-2", content.directive("d-valor").at(2).charges), now.bag);
        assertEquals(java.util.Map.of("d-agility", 1), now.learned);
        assertEquals(List.of("d-valor-2", "", "d-interference", "", "", ""), now.directives);
        assertTrue(now.lessons.isEmpty());
        assertEquals(v.amount("oil") + 450_000, now.amount("oil"));
    }

    /** The ground grew by a row and a column of plots. Whatever stands, belongs to the town or is planned stays where it was. */
    @Test
    void theGroundGrows() throws Exception {
        Content content = Content.loadBundled();
        VillageRules rules = new VillageRules(content);
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, rules, content);
        Village v = Village.create(content, 0);
        v.land.addAll(List.of(1, 9, 7 * 9 + 7)); // the last one is the corner of the old ground
        Village.Clearing begun = new Village.Clearing();
        begun.plot = 6 * 9 + 5;
        begun.endsAt = 5;
        v.clearings.add(begun);
        v.plans.put("town1", new java.util.TreeMap<>(java.util.Map.of(1, rules.warBase.tile(25, 25, 0), 2, rules.warBase.tile(50, 3, 3))));
        v.generals.put("alexander", new Village.General());
        v.generals.get("alexander").level = 3;
        v.generals.put("cleopatra", new Village.General());
        v.generals.get("cleopatra").level = 5;
        v.leader = "alexander";
        String before = mapper.writeValueAsString(v);
        Village now = json.readVillage(narrow(mapper, v).put("schema", 8).toString());
        assertTrue(now.generals.get("alexander").trained, "the next attack is as free as it was");
        assertTrue(!now.generals.get("cleopatra").trained && !now.fuelled);
        now.generals.get("alexander").trained = false;
        assertEquals(before, mapper.writeValueAsString(now));
        assertEquals(content.rules.startLand.size() + 3, now.land.size());
        for (Village.Building b : now.buildings) {
            int plot = rules.plotAt(b.x, b.y);
            assertEquals(v.land.contains(plot), now.land.contains(plot), b.type + ": one Fruit Tree waits outside of the first land");
        }
    }

    /** Many buildings cover more ground than before. In a town without a gap everybody finds a place, near the old one, and nobody stands on somebody else. */
    @Test
    void buildingsGrow() throws Exception {
        Content content = Content.loadBundled();
        VillageRules rules = new VillageRules(content);
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, rules, content);
        Village v = Village.create(content, 0);
        v.buildings.removeIf(b -> b.id != 1);
        v.buildings.get(0).x = 25;
        v.buildings.get(0).y = 25;
        v.land.clear();
        for (int plot = 0; plot < 81; plot++) {
            v.land.add(plot);
        }
        String[] three = {"barracks", "barracks", "factory", "oilwell", "castle", "barracks", "factory", "oilwell"};
        for (int i = 0; i < three.length; i++) { // side by side, right above the Town Center
            put(v, three[i], 1, 13 + 3 * i, 22);
        }
        String[] two = {"tower", "garrison", "catapult", "stables", "redoubt", "airdefense", "tower", "garrison", "catapult", "commandpost", "waracademy", "missilesilo"};
        for (int i = 0; i < two.length; i++) {
            put(v, two[i], 1, 13 + 2 * i, 20);
        }
        for (int i = 0; i < 24; i++) {
            put(v, "wall", 1, 13 + i, 19);
        }
        java.util.TreeMap<Integer, Integer> plan = new java.util.TreeMap<>();
        v.buildings.forEach(b -> plan.put(b.id, rules.warBase.tile(b.x, b.y, 0)));
        v.plans.put("war1", plan);
        com.fasterxml.jackson.databind.node.ObjectNode town = mapper.valueToTree(v);
        town.remove("clearings");
        Village now = json.readVillage(town.put("schema", 9).toString());
        assertEquals(24, now.buildings.get(0).x);
        assertEquals(24, now.buildings.get(0).y);
        assertEquals(v.buildings.stream().map(b -> b.type).toList(), now.buildings.stream().map(b -> b.type).toList());
        java.util.Set<Integer> taken = new java.util.HashSet<>();
        java.util.Set<Integer> planned = new java.util.HashSet<>();
        for (Village.Building b : now.buildings) {
            com.astra.content.Content.BuildingDef def = content.building(b.type);
            assertTrue(rules.ground(now, def.size, b.x, b.y), b.type);
            int tile = now.plans.get("war1").get(b.id);
            for (int i = 0; i < def.size * def.size; i++) {
                if (def.covers(b.turn, i % def.size, i / def.size)) {
                    assertTrue(taken.add((b.y + i / def.size) * 60 + b.x + i % def.size), b.type + " stands on something");
                    assertTrue(planned.add((rules.warBase.tileY(tile) + i / def.size) * 60 + rules.warBase.tileX(tile) + i % def.size), b.type + " is planned on something");
                }
            }
            Village.Building old = v.at(b.id);
            assertTrue(Math.max(Math.abs(b.x - old.x), Math.abs(b.y - old.y)) <= 9, () -> b.type + " is far from home");
        }
        String once = mapper.writeValueAsString(now);
        assertEquals(once, mapper.writeValueAsString(json.readVillage(once)), "and that happens once");
    }

    /**
     * The first level of new troops came with the Blacksmith and is studied now, commanders were paid for and come with the Castle now, and the XP of a wonder are
     * spread over its stages. Whoever had something keeps it, and gets back what is given away now.
     */
    @Test
    void whoeverHadNewTroopsKeepsThem() throws Exception {
        Content content = Content.loadBundled();
        VillageRules rules = new VillageRules(content);
        ObjectMapper mapper = new ObjectMapper();
        Json json = new Json(mapper, rules, content);
        Village v = Village.create(content, 0);
        v.buildings.get(0).level = 8;
        put(v, "blacksmith", 2, 15, 15);
        put(v, "castle", 1, 20, 15);
        put(v, "pyramids", 3, 25, 15);
        v.unitLevels.put("rangedcav", 4);
        v.study = new Village.Study();
        v.study.unit = "archer"; // from the first level to the second
        v.study.endsAt = 5;
        Village.Lesson l = new Village.Lesson();
        l.subject = "ripley";
        l.endsAt = 5;
        l.paid.put("food", 900_000L);
        v.lessons.put(Command.LESSON, l);
        com.fasterxml.jackson.databind.node.ObjectNode town = mapper.valueToTree(v);
        Village now = json.readVillage(town.put("schema", 10).toString());
        assertEquals(java.util.Map.of("archer", 1, "rangedcav", 4), now.unitLevels, "all that the Blacksmith has opened, and nobody else");
        assertEquals(java.util.Map.of("ripley", 1), now.commanders);
        assertTrue(now.lessons.isEmpty());
        assertEquals(v.amount("food") + 900_000, now.amount("food"));
        assertEquals(rules.xp(v) + content.unit("archer").at(1).xp + 3 * (2_750 - 550), rules.xp(now), "every stage has brought 2,750 XP");
        String once = mapper.writeValueAsString(now);
        assertEquals(once, mapper.writeValueAsString(json.readVillage(once)), "and that happens once");
        now.buildings.removeIf(b -> b.type.equals("pyramids"));
        assertEquals(rules.xp(v) + content.unit("archer").at(1).xp + 3 * (2_750 - 550), rules.xp(now), "nor is it lost with the wonder");
        com.astra.rules.Action claim = new com.astra.rules.Action();
        claim.type = "claimStudy";
        assertEquals("OK", rules.apply(now, claim, 10));
        assertEquals(2, now.unitLevels.get("archer"));
    }

    /** Nothing may be lost and nothing may be unknown to the rules. */
    private static void check(Village v) {
        Content content = Content.loadBundled();
        for (Village.Building b : v.buildings) {
            assertNotNull(content.building(b.type), b.type);
            assertTrue(b.level <= content.building(b.type).levels.size(), b.type);
        }
        assertEquals(List.of("towncenter", "farm", "caravan", "blacksmith", "waracademy", "factory", "stonehenge", "catapult", "museum"), v.buildings.stream().map(b -> b.type).toList());
        assertEquals(9, v.buildings.get(0).level);
        assertEquals(4, v.buildings.get(4).level, "the War Academy begins three ages later, and brings two levels then");
        assertEquals(1, v.buildings.get(7).level, "but nothing falls below its first level");
        assertEquals(5_000, v.amount("food"));
        assertEquals(4_000 + 2 * 8_900 + 7, v.amount("gold"), "troops that are gone have been paid back, and a lesson that nobody gives any more");
        assertEquals(300 + 2 * 1_000, v.amount("oil"));
        v.stock.keySet().forEach(i -> assertTrue(content.unit(i) != null || content.tactic(i) != null, i));
        assertEquals(70, v.amount("fragments"));
        assertEquals(50 + 3 * 10, v.amount("crowns"));
        assertEquals("germany", v.nation);
        assertEquals(20, v.inStock("soldier"));
        assertEquals(2, v.inStock("firstaid"));
        assertEquals(3, v.unitLevel("batteringram"));
        assertEquals(5, v.unitLevel("archer"), "the best of the sixth age, whatever number that has");
        assertEquals("soldier", v.queues.get("barracks").batches.get(0).item);
        assertEquals(null, v.study, "what was being studied is finished");
        assertEquals(2, v.guests.get(0).level);
        assertEquals("warden", v.guests.get(0).from, "a name somebody gave themselves stays");
        assertEquals(100L, v.warLoot.get("food"));
        assertEquals(9L, v.stats.get("level:towncenter"));
        assertEquals(java.util.Set.of("g-barracks", "g-house"), v.claimed, "the first Factory belongs to the quests of its age now");
        v.claimed.forEach(q -> assertNotNull(content.quest(q), q));
        v.missionStars.keySet().forEach(m -> assertNotNull(content.mission(m), m));
        assertEquals(java.util.Map.of("assyria", 5), v.missionStars, "three stars were everything there was to win, and where a campaign begins there is no battle now");
        v.learned.keySet().forEach(s -> assertNotNull(content.subject(s), s));
        assertTrue(v.lessons.isEmpty());
        assertTrue(v.learned.size() > 2, "it had learned something, and still has: " + v.learned);
        for (Village.Find f : v.finds) {
            assertNotNull(content.find(f.kind), f.kind);
            f.traits.forEach(t -> assertNotNull(content.benefit(t), t));
        }
        Village.Find artifact = v.finds.get(0);
        assertEquals("weapon", content.find(artifact.kind).type, "it gives what a weapon gives, and there is an exhibit for one");
        assertEquals(List.of("home", "home", 2), List.of(content.find(artifact.kind).hall, artifact.wing, artifact.rank));
        assertEquals(List.of(List.of("rate:food", "damage:barracks"), List.of(2, 1), List.of(3, 3)), List.of(artifact.traits, artifact.levels, artifact.tiers));
        Village.Find councilor = v.finds.get(1);
        assertTrue(councilor.traits.isEmpty() && councilor.levels.isEmpty() && councilor.tiers.isEmpty());
        assertEquals(java.util.Map.of("c-hatshepsut", 1), v.met, "whoever sits in the council already is in the collection");
        assertEquals(5, v.generals.get("joanofarc").level, "the best of the sixth age, whatever number that has");
        assertEquals("joanofarc", v.leader);
        assertEquals(List.of("m-camouflage 1 "), v.pieces.stream().map(p -> p.kind + " " + p.level + " " + p.on).toList(), "it fits nobody who had it, but nothing is lost");
        assertEquals(List.of(3L, 3L, 3L, 0L), List.of(v.amount("iron"), v.amount("carbon"), v.amount("titanium"), v.amount("materials")));
        assertEquals(77, v.luck);
        VillageRules rules = new VillageRules(content);
        rules.settle(v, 1_800_000_000_000L);
        assertEquals(23, v.inStock("soldier"));
        assertEquals(5, v.unitLevel("archer"), "what the Blacksmith had begun then is done");
    }
}
