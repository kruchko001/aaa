package com.astra.server;

import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Sends a town only as far as the device does not have it yet. Every town that leaves the server gets a mark, a sum of everything in it. The device names in
 * the header {@link #HEADER} the mark of the town it has, or "none". If it still is the same, the answer holds only the time; if this server remembers the one the device
 * has, only what has changed since; otherwise the whole town. So the memory may be lost at any time, and several servers need not share it. A device that
 * sends no such header always gets the whole town. Whoever does send it also hears only of actions that were refused, and nothing of what is not there.
 */
@RestControllerAdvice
class Slim implements ResponseBodyAdvice<Object> {
    static final String HEADER = "Town";
    /** Of each town the last ones are kept: two answers may be under way at once. */
    private static final int EACH = 2;

    private record Key(long account, String mark) {}

    private final ObjectMapper mapper;
    private final long most;
    /** The memory in parts, so that few have to wait for each other. */
    private final Shelf[] shelves = new Shelf[64];

    Slim(ObjectMapper mapper, AstraServer.Settings settings) {
        this.mapper = mapper;
        this.most = settings.townMemoryMb() * 1024L * 1024L / shelves.length;
        Arrays.setAll(shelves, i -> new Shelf());
    }

    @Override
    public boolean supports(MethodParameter returns, Class<? extends HttpMessageConverter<?>> by) {
        Class<?> type = returns.getParameterType();
        return type == Api.Town.class || type == Api.BatchAnswer.class || type == Api.Started.class || type == Api.Settled.class || type == Api.Offer.class || type == Api.SessionOpened.class;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returns, MediaType media, Class<? extends HttpMessageConverter<?>> by, ServerHttpRequest request,
                                  ServerHttpResponse response) {
        String has = request.getHeaders().getFirst(HEADER);
        Object account = request instanceof ServletServerHttpRequest r ? r.getServletRequest().getAttribute(Web.ACCOUNT) : null;
        return has == null || !(account instanceof Long id) ? body : slim(body, id, has);
    }

    /** The same answer without what the device has already. */
    Object slim(Object body, long id, String has) {
        if (body instanceof Api.Town town) {
            return slim(id, town, has);
        }
        Api.Town town = switch (body) {
            case Api.BatchAnswer a -> a.town();
            case Api.Started s -> s.town();
            case Api.Settled s -> s.town();
            case Api.SessionOpened s -> s.town();
            case Api.Offer o -> o.town();
            case null, default -> null;
        };
        if (town == null && !(body instanceof Api.BatchAnswer)) {
            return body;
        }
        // without the town, which is by far the largest part of it
        ObjectNode answer = mapper.valueToTree(switch (body) {
            case Api.BatchAnswer a -> new Api.BatchAnswer(different(a.answers()), null, a.war(), a.news());
            case Api.Started s -> new Api.Started(null, s.record(), s.change());
            case Api.Settled s -> new Api.Settled(s.battleId(), s.outcome(), null);
            case Api.SessionOpened s -> new Api.SessionOpened(s.token(), s.contentVersion(), s.contentSum(), s.words(), null, s.war(), s.news());
            case Api.Offer o -> o.with(null);
            default -> throw new IllegalStateException("no town in " + body.getClass());
        });
        for (Iterator<JsonNode> all = answer.elements(); all.hasNext(); ) {
            if (all.next().isNull()) {
                all.remove();
            }
        }
        if (town != null) {
            answer.set("town", slim(id, town, has));
        }
        return answer;
    }

    /** Null if everything was done just as the device has shown it. */
    private static List<Api.ActionAnswer> different(List<Api.ActionAnswer> answers) {
        List<Api.ActionAnswer> some = answers.stream().filter(a -> !a.code().equals(VillageRules.OK) || a.made() != null).toList();
        return some.isEmpty() ? null : some;
    }

    private ObjectNode slim(long account, Api.Town town, String has) {
        try {
            byte[] text = mapper.writeValueAsBytes(town.timeless());
            String mark = sum(text);
            ObjectNode answer = mapper.createObjectNode();
            answer.put("serverTime", town.serverTime());
            answer.put("revision", town.revision());
            if (!has.equals(mark)) { // most questions end before this: nothing has changed
                answer.put("mark", mark);
                byte[] old = remembered(account, has);
                remember(account, mark, pack(text));
                ObjectNode now = read(text);
                ObjectNode change = null;
                if (old != null) {
                    change = Change.between(read(unpack(old)), now);
                    change = change != null ? change : mapper.createObjectNode(); // the same in another order
                }
                if (change == null || change.toString().length() > text.length / 2) {
                    answer.setAll(now);
                } else {
                    answer.set("change", change);
                    answer.put("sum", sum(town.village()));
                }
            }
            return answer;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ObjectNode read(byte[] text) throws IOException {
        ObjectNode town = (ObjectNode) mapper.readTree(text);
        town.remove(List.of("serverTime", "revision"));
        return town;
    }

    /** With this the device proves that it has made the same town out of its old one. */
    static String sum(Village v) {
        return sum(v.digest().getBytes(StandardCharsets.UTF_8));
    }

    /** Eleven letters for 64 bits. The app makes the same sum. */
    static String sum(byte[] text) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(text), 8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private final class Shelf {
        /** Packed towns, whoever was needed longest ago first. */
        private final LinkedHashMap<Key, byte[]> towns = new LinkedHashMap<>(64, 0.75f, true);
        private final Map<Long, ArrayDeque<Key>> of = new HashMap<>();
        private long held;

        synchronized byte[] remembered(Key key) {
            return towns.get(key);
        }

        synchronized void remember(Key key, byte[] town) {
            byte[] before = towns.put(key, town);
            held += town.length - (before == null ? 0 : before.length);
            ArrayDeque<Key> own = of.computeIfAbsent(key.account, k -> new ArrayDeque<>());
            own.remove(key);
            own.addLast(key);
            if (own.size() > EACH) {
                forget(own.peekFirst());
            }
            for (Iterator<Key> all = towns.keySet().iterator(); held > most && all.hasNext(); all = towns.keySet().iterator()) {
                forget(all.next());
            }
        }

        private void forget(Key key) {
            held -= towns.remove(key).length;
            ArrayDeque<Key> own = of.get(key.account);
            own.remove(key);
            if (own.isEmpty()) {
                of.remove(key.account);
            }
        }

        synchronized void forgetAll() {
            towns.clear();
            of.clear();
            held = 0;
        }
    }

    private Shelf shelf(long account) {
        return shelves[(int) (account % shelves.length)];
    }

    byte[] remembered(long account, String mark) {
        return shelf(account).remembered(new Key(account, mark));
    }

    void remember(long account, String mark, byte[] town) {
        shelf(account).remember(new Key(account, mark), town);
    }

    /** As if the server had just been started. */
    void forgetAll() {
        for (Shelf s : shelves) {
            s.forgetAll();
        }
    }

    private static byte[] pack(byte[] text) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(text.length / 4);
        try (GZIPOutputStream zip = new GZIPOutputStream(out)) {
            zip.write(text);
        }
        return out.toByteArray();
    }

    private static byte[] unpack(byte[] packed) throws IOException {
        try (GZIPInputStream zip = new GZIPInputStream(new ByteArrayInputStream(packed))) {
            return zip.readAllBytes();
        }
    }
}
