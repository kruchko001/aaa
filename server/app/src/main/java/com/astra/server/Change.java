package com.astra.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * What makes one document out of another, and the way back. The app has the other half, Change.cs; golden/changes.json holds both to the same. A change is an object:
 * <pre>
 * {"=": value}                        something else stands here now, or something new
 * {"~": {name: change}, "-": [name]}  an object in which these parts are other ones, and those are gone
 * {"-": [place], "+": {place: value}, "~": {place: change}}   a list. First those are taken out, counted in the old list; then these are put in,
 *                                     in this order and counted in the new one; then these are changed, counted in the new one as well
 * </pre>
 */
final class Change {
    private static final JsonNodeFactory MAKE = JsonNodeFactory.instance;

    private Change() {}

    /** Null if they are the same. Both must have been read from text: a number that was not is another number to Jackson. */
    static ObjectNode between(JsonNode old, JsonNode now) {
        if (old.equals(now)) {
            return null;
        }
        if (old.isObject() && now.isObject()) {
            return objects((ObjectNode) old, (ObjectNode) now);
        }
        ObjectNode lists = old.isArray() && now.isArray() ? lists((ArrayNode) old, (ArrayNode) now) : null;
        return lists != null ? lists : whole(now);
    }

    /** Like {@link #between} for two documents that have little to do with each other: each of their parts is the same, or another one as a whole. Never null. */
    static ObjectNode parts(JsonNode old, JsonNode now) {
        ObjectNode other = MAKE.objectNode();
        now.properties().stream().filter(e -> !e.getValue().equals(old.get(e.getKey()))).forEach(e -> other.set(e.getKey(), whole(e.getValue())));
        ArrayNode gone = MAKE.arrayNode();
        old.fieldNames().forEachRemaining(name -> {
            if (!now.has(name)) {
                gone.add(name);
            }
        });
        return of(gone, null, other);
    }

    /** Makes the new document. The old one stays as it is; what is the same in both is there only once, so neither may be changed afterwards. */
    static JsonNode into(JsonNode old, JsonNode change) {
        if (change.has("=")) {
            return change.get("=");
        }
        JsonNode gone = change.path("-");
        JsonNode put = change.path("+");
        JsonNode other = change.path("~");
        if (old instanceof ObjectNode o) {
            ObjectNode now = MAKE.objectNode();
            now.setAll(o);
            gone.forEach(name -> now.remove(name.asText()));
            other.properties().forEach(e -> now.set(e.getKey(), into(o.get(e.getKey()), e.getValue())));
            return now;
        }
        ArrayNode now = MAKE.arrayNode(old.size() + put.size());
        now.addAll((ArrayNode) old);
        for (int i = gone.size() - 1; i >= 0; i--) {
            now.remove(gone.get(i).asInt());
        }
        put.properties().forEach(e -> now.insert(Integer.parseInt(e.getKey()), e.getValue()));
        other.properties().forEach(e -> now.set(Integer.parseInt(e.getKey()), into(now.get(Integer.parseInt(e.getKey())), e.getValue())));
        return now;
    }

    private static ObjectNode whole(JsonNode value) {
        ObjectNode change = MAKE.objectNode();
        change.set("=", value);
        return change;
    }

    private static ObjectNode objects(ObjectNode old, ObjectNode now) {
        ObjectNode other = MAKE.objectNode();
        ArrayNode gone = MAKE.arrayNode();
        for (Map.Entry<String, JsonNode> e : now.properties()) {
            JsonNode was = old.get(e.getKey());
            ObjectNode change = was == null ? whole(e.getValue()) : between(was, e.getValue());
            if (change != null) {
                other.set(e.getKey(), change);
            }
        }
        for (Iterator<String> names = old.fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (!now.has(name)) {
                gone.add(name);
            }
        }
        return of(gone, null, other);
    }

    /** Null if it takes the whole new list to say it. */
    private static ObjectNode lists(ArrayNode old, ArrayNode now) {
        ObjectNode other = MAKE.objectNode();
        ObjectNode in = MAKE.objectNode();
        ArrayNode out = MAKE.arrayNode();
        if (!known(old) || !known(now)) { // nobody can say which is which: place by place, if there are as many
            if (old.size() != now.size()) {
                return null;
            }
            for (int i = 0; i < now.size(); i++) {
                change(other, i, old.get(i), now.get(i));
            }
            return of(out, in, other);
        }
        Set<JsonNode> stay = new HashSet<>();
        now.forEach(n -> stay.add(n.get("id")));
        Set<JsonNode> were = new HashSet<>();
        old.forEach(n -> were.add(n.get("id")));
        int at = 0;
        for (int i = 0; i < now.size(); i++) {
            JsonNode id = now.get(i).get("id");
            if (!were.contains(id)) {
                in.set(Integer.toString(i), now.get(i));
                continue;
            }
            for (; at < old.size() && !stay.contains(old.get(at).get("id")); at++) {
                out.add(at);
            }
            if (!old.get(at).get("id").equals(id)) {
                return null; // they stand in another order
            }
            change(other, i, old.get(at++), now.get(i));
        }
        for (; at < old.size(); at++) {
            out.add(at);
        }
        return of(out, in, other);
    }

    private static void change(ObjectNode other, int at, JsonNode old, JsonNode now) {
        ObjectNode change = between(old, now);
        if (change != null) {
            other.set(Integer.toString(at), change);
        }
    }

    /** Whether everything in the list has a number of its own. */
    private static boolean known(ArrayNode list) {
        Set<JsonNode> ids = new HashSet<>();
        for (JsonNode n : list) {
            JsonNode id = n.isObject() ? n.get("id") : null;
            if (id == null || !ids.add(id)) {
                return false;
            }
        }
        return true;
    }

    private static ObjectNode of(ArrayNode out, ObjectNode in, ObjectNode other) {
        ObjectNode change = MAKE.objectNode();
        if (!out.isEmpty()) {
            change.set("-", out);
        }
        if (in != null && !in.isEmpty()) {
            change.set("+", in);
        }
        if (!other.isEmpty()) {
            change.set("~", other);
        }
        return change;
    }
}
