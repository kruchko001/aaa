package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Writes golden/changes.json, or finds it as it should be. The C# tests make the new documents out of the old ones with it. */
class ChangeTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Random random = new Random(7);
    private int ids = 1;

    @Test
    void theAppIsToldThis() throws Exception {
        ArrayNode all = JSON.createArrayNode();
        for (String[] c : new String[][] {
            {"{'a':1}", "{'a':1}"}, {"{'a':1}", "{'a':2}"}, {"{'a':1,'b':2}", "{'b':2,'c':null}"}, {"{'a':null}", "{'a':{}}"}, {"{'a':{}}", "{'a':null}"},
            {"{'a':[]}", "{'a':[1]}"}, {"{'a':[1,2,3]}", "{'a':[1,5,3]}"}, {"{'a':[1,2,3]}", "{'a':[1,2]}"}, {"{'a':{'b':1}}", "{'a':[1]}"},
            {"{'l':[{'id':1,'x':1},{'id':2},{'id':3}]}", "{'l':[{'id':1,'x':2},{'id':3},{'id':4}]}"}, // one other, one gone, one new
            {"{'l':[{'id':1},{'id':2}]}", "{'l':[{'id':2},{'id':1}]}"}, {"{'l':[{'id':1},{'id':1}]}", "{'l':[{'id':1},{'id':1,'x':1}]}"},
            {"{'l':[{'id':5},{'id':6}]}", "{'l':[{'id':1},{'id':5},{'id':2},{'id':6,'x':1},{'id':3}]}"}, {"{'l':[{'id':5},{'id':6}]}", "{'l':[]}"},
            {"{'=':1,'~':2,'-':3,'+':4}", "{'=':2,'~':{'=':1},'+':4}"}, // names that mean something in a change
            {"{'t':'2026-12-26T10:00:00Z','d':1.5,'n':9007199254740993}", "{'t':'2026-12-26T11:00:00Z','d':1.25,'n':9007199254740995}"},
        }) {
            all.add(pair(read(c[0]), read(c[1])));
        }
        for (int i = 0; i < 300; i++) {
            JsonNode old = JSON.readTree(thing(4).toString());
            JsonNode now = old.deepCopy();
            for (int n = random.nextInt(5); n >= 0; n--) {
                disturb((ObjectNode) now, 4);
            }
            all.add(pair(old, JSON.readTree(now.toString())));
        }
        StringBuilder text = new StringBuilder("[\n");
        for (int i = 0; i < all.size(); i++) {
            text.append(all.get(i)).append(i + 1 < all.size() ? ",\n" : "\n]\n");
        }
        Path file = golden().resolve("changes.json");
        if (Boolean.getBoolean("golden.write")) {
            Files.writeString(file, text);
        }
        assertEquals(Files.readString(file), text.toString());
    }

    @Test
    void sameAndSmall() throws Exception {
        assertNull(Change.between(read("{'a':[1,{'b':2}],'c':3}"), read("{'c':3,'a':[1,{'b':2}]}")));
        assertEquals("{'~':{'l':{'-':[1],'+':{'2':{'id':4}},'~':{'0':{'~':{'x':{'=':2}}}}}}}".replace('\'', '"'),
                Change.between(read("{'l':[{'id':1,'x':1},{'id':2},{'id':3}]}"), read("{'l':[{'id':1,'x':2},{'id':3},{'id':4}]}")).toString());
    }

    private static JsonNode read(String text) throws Exception {
        return JSON.readTree(text.replace('\'', '"'));
    }

    private static ObjectNode pair(JsonNode old, JsonNode now) {
        ObjectNode p = JSON.createObjectNode();
        p.set("old", old);
        p.set("now", now);
        JsonNode change = Change.between(old, now);
        p.set("change", change);
        JsonNode before = old.deepCopy();
        assertEquals(now, change == null ? old : Change.into(old, change)); // and there the server finds its own way back
        assertEquals(before, old);
        return p;
    }

    private JsonNode value(int depth) {
        return switch (random.nextInt(depth > 0 ? 7 : 4)) {
            case 0 -> JSON.getNodeFactory().numberNode(random.nextLong(-3, 1L << random.nextInt(1, 50)));
            case 1 -> JSON.getNodeFactory().textNode(List.of("", "gold", "Zoë", "\"").get(random.nextInt(4)));
            case 2 -> JSON.getNodeFactory().booleanNode(random.nextBoolean());
            case 3 -> JSON.nullNode();
            case 4 -> thing(depth - 1);
            default -> list(depth - 1);
        };
    }

    private ObjectNode thing(int depth) {
        ObjectNode o = JSON.createObjectNode();
        for (int n = random.nextInt(1, 6); n > 0; n--) {
            o.set("k" + random.nextInt(8), value(depth));
        }
        return o;
    }

    private ArrayNode list(int depth) {
        ArrayNode a = JSON.createArrayNode();
        boolean known = random.nextBoolean();
        for (int n = random.nextInt(6); n > 0; n--) {
            a.add(known ? thing(depth).put("id", ids++) : value(depth));
        }
        return a;
    }

    /** Changes something somewhere. */
    private void disturb(ObjectNode o, int depth) {
        List<String> names = new ArrayList<>();
        o.fieldNames().forEachRemaining(names::add);
        String name = names.isEmpty() ? "k0" : names.get(random.nextInt(names.size()));
        JsonNode at = o.get(name);
        if (at instanceof ObjectNode deeper && random.nextInt(4) > 0) {
            disturb(deeper, depth - 1);
        } else if (at instanceof ArrayNode list && random.nextInt(5) > 0) {
            int place = random.nextInt(list.size() + 1);
            boolean known = !list.isEmpty() && list.get(0).has("id");
            if (place == list.size() || random.nextInt(3) == 0) {
                list.insert(place, known ? thing(1).put("id", ids++) : value(1));
            } else if (list.get(place) instanceof ObjectNode deeper && random.nextBoolean()) {
                JsonNode id = deeper.get("id");
                disturb(deeper, depth - 1);
                if (id != null) {
                    deeper.set("id", id);
                }
            } else {
                list.remove(place);
            }
        } else if (random.nextInt(4) == 0) {
            o.remove(name);
        } else {
            o.set(random.nextBoolean() ? name : "k" + random.nextInt(8), value(depth - 1));
        }
    }

    private static Path golden() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.isDirectory(p.resolve("golden"))) {
            p = p.getParent();
        }
        return p.resolve("golden");
    }
}
