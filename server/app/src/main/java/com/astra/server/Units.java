package com.astra.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The other units. One database carries only so many players, so there are many units, each with a database and servers of its own, and a player lives in one of them. Raids,
 * alliances and World Wars happen inside a unit. Players see nothing of it: a town that wants to join an alliance elsewhere moves there ({@link Moves}), leaderboards are
 * put together ({@link Crowd}), and codes for devices and friends lead to the right one ({@link Abroad}).
 *
 * <p>Which ones there are says a file that can be changed at any time, one unit in a line: its number and the addresses of its servers. Without such a file this server is on its own.
 */
@Component
class Units {
    /** Numbers of one unit: unit 3 begins with 3,000,000,000,000. */
    static final long SPAN = 1_000_000_000_000L;
    /** So many units there can be: two letters in a code name them. */
    static final int MOST = 1_000;
    static final String KEY = "Inside-Key";
    /** How many servers have passed a request on. */
    static final String HOPS = "Hops";
    static final int MOST_HOPS = 4;
    /** In an answer: the unit that gave it. */
    static final String UNIT = "Unit";
    /** This one leads: its events are those of all. It always exists. */
    static final int FIRST = 0;
    private static final Duration PATIENCE = Duration.ofSeconds(10);
    /** Whoever asks all others does not wait longer than this for the slowest one. */
    private static final Duration TOGETHER = Duration.ofSeconds(2);
    private static final Logger LOG = LoggerFactory.getLogger(Units.class);

    /** What another server has answered, unread. */
    record Answer(int status, byte[] body, int unit) {}

    private final ObjectMapper mapper;
    private final int own;
    private final Path file;
    private final byte[] key;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(1)).executor(threads).build();
    private volatile Map<Integer, List<String>> others = Map.of();
    private FileTime readAt;

    Units(ObjectMapper mapper, AstraServer.Settings settings) {
        AstraServer.Unit unit = settings.unit();
        this.mapper = mapper;
        this.own = unit.number();
        this.file = unit.file() == null || unit.file().isBlank() ? null : Path.of(unit.file().strip());
        this.key = (unit.key() == null ? "" : unit.key().strip()).getBytes(StandardCharsets.UTF_8);
        if (file != null && key.length < 32) {
            throw new IllegalStateException("ASTRA_UNITS needs ASTRA_INSIDE_KEY, the same 32 letters or more for all units");
        }
        if (file == null && own != FIRST) {
            throw new IllegalStateException("ASTRA_UNIT " + own + " needs ASTRA_UNITS, the list of all units");
        }
        read();
    }

    /** Reads the list again if it was changed. A damaged one leaves everything as it is. */
    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    void read() {
        if (file == null) {
            return;
        }
        try {
            FileTime changed = Files.getLastModifiedTime(file);
            if (changed.equals(readAt)) {
                return;
            }
            Map<Integer, List<String>> all = parse(Files.readAllLines(file));
            if (!all.containsKey(own) || !all.containsKey(FIRST)) {
                throw new IllegalArgumentException("unit " + own + " or unit " + FIRST + " is missing");
            }
            all.remove(own);
            others = all;
            readAt = changed;
            LOG.info("this is unit {}, and there are {} others", own, all.size());
        } catch (IOException | RuntimeException e) {
            if (readAt == null) {
                throw new IllegalStateException("the list of units " + file + " cannot be read", e);
            }
            LOG.error("the list of units {} cannot be read, the old one still counts", file, e);
        }
    }

    static Map<Integer, List<String>> parse(List<String> lines) {
        Map<Integer, List<String>> all = new TreeMap<>();
        for (String line : lines) {
            String[] parts = line.replaceFirst("#.*", "").strip().split("\\s+");
            if (parts[0].isEmpty()) {
                continue;
            }
            int number = Integer.parseInt(parts[0]);
            List<String> at = List.of(parts).subList(1, parts.length);
            if (number < 0 || number >= MOST || at.isEmpty() || !at.stream().allMatch(a -> a.matches("https?://[^/\\s]+")) || all.put(number, at) != null) {
                throw new IllegalArgumentException("in this line something is wrong: " + line);
            }
        }
        return all;
    }

    int own() {
        return own;
    }

    /** Whether there are any others. */
    boolean many() {
        return !others.isEmpty();
    }

    Set<Integer> others() {
        return others.keySet();
    }

    /** Where a town, an alliance or a battle with this number was founded. */
    static int of(long id) {
        return (int) Math.min(MOST, Math.max(0, id) / SPAN);
    }

    /** Whether a request that says so really comes from another unit. */
    boolean inside(String said) {
        return key.length > 0 && file != null && said != null && MessageDigest.isEqual(key, said.getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ codes and tokens

    /** Before a token: the entrance reads from it where to send a request. Nothing for the first unit. */
    static String mark(int unit) {
        return unit == FIRST ? "" : unit + ".";
    }

    /** Before a code that people type: two letters for the unit. Nothing for the first unit. */
    String letters() {
        int many = Recruits.LETTERS.length();
        return own == FIRST ? "" : "" + Recruits.LETTERS.charAt(own / many) + Recruits.LETTERS.charAt(own % many);
    }

    /** Which unit a code comes from that has {@code length} letters without its mark. */
    int ofCode(String code, int length) {
        if (code.length() != length + 2) {
            return FIRST;
        }
        int high = Recruits.LETTERS.indexOf(code.charAt(0)), low = Recruits.LETTERS.indexOf(code.charAt(1));
        return high < 0 || low < 0 ? FIRST : high * Recruits.LETTERS.length() + low;
    }

    // ------------------------------------------------------------------ asking them

    /** Sends a request to a server of that unit; to the next one, if the first cannot be reached. Null if none can. An answer that is lost on the way is an IOException. */
    Answer send(int unit, String method, String path, Map<String, String> headers, Object body) throws IOException {
        List<String> servers = new ArrayList<>(others.getOrDefault(unit, List.of()));
        Collections.shuffle(servers);
        byte[] text = body == null ? null : mapper.writeValueAsBytes(body);
        for (String server : servers) {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server + path)).timeout(PATIENCE).header("Content-Type", "application/json")
                    .method(method, text == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(text));
            headers.forEach(request::header);
            try {
                HttpResponse<byte[]> r = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
                return new Answer(r.statusCode(), r.body(), (int) r.headers().firstValueAsLong(UNIT).orElse(unit));
            } catch (HttpConnectTimeoutException | ConnectException e) {
                LOG.warn("unit {}: {} cannot be reached", unit, server);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
        }
        return null;
    }

    /** Asks for something that only servers are told. What the other one refuses is refused here with the same words; if it cannot be reached, it is BUSY. */
    <T> T ask(int unit, String method, String path, Object body, int hops, Class<T> as) {
        if (hops >= MOST_HOPS || !others.containsKey(unit)) {
            throw busy();
        }
        try {
            Answer a = send(unit, method, "/inside" + path, Map.of(KEY, new String(key, StandardCharsets.UTF_8), HOPS, "" + (hops + 1)), body);
            if (a == null) {
                throw busy();
            }
            if (a.status >= 200 && a.status < 300) {
                return a.body.length == 0 ? null : mapper.readValue(a.body, as);
            }
            Api.Failure f = mapper.readValue(a.body, Api.Failure.class);
            HttpStatus status = HttpStatus.resolve(a.status);
            throw new ApiException(status == null ? HttpStatus.BAD_GATEWAY : status, f.code(), f.millis());
        } catch (IOException e) {
            LOG.warn("unit {} did not answer {}", unit, path, e);
            throw busy();
        }
    }

    /** Nothing was done, or it may be repeated: the app comes again in a moment. */
    static ApiException busy() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BUSY");
    }

    /** Asks all others at once. Whoever does not answer is left out. */
    <T> Map<Integer, T> askAll(String path, Class<T> as) {
        Map<Integer, Future<T>> asked = new TreeMap<>();
        for (int unit : others.keySet()) {
            asked.put(unit, threads.submit(() -> ask(unit, "GET", path, null, 0, as)));
        }
        Map<Integer, T> all = new TreeMap<>();
        long until = System.nanoTime() + TOGETHER.toNanos();
        asked.forEach((unit, answer) -> {
            try {
                all.put(unit, answer.get(Math.max(0, until - System.nanoTime()), TimeUnit.NANOSECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException e) {
                LOG.debug("unit {} is left out", unit, e);
            }
        });
        return all;
    }
}
