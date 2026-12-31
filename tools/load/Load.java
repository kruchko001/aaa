import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;

/**
 * Plays with many players at once against a test server, each over a line of their own, in the rhythm of the app. Never point it at the server of real players:
 * it founds towns and fights battles.
 *
 *   java tools/load/Load.java found  <address,address> <file> <players>             founds towns and writes their keys into the file
 *   java tools/load/Load.java play   <address,address> <file> <players> <seconds> [speed] [so many sign in within a second, 1000]
 *
 * With -Dline=true every phone has the line beside HTTP, as the app does: actions, looks and orders go over it, and it looks when it rings.
 *
 * With speed 5 everybody does in a second what a player does in five, so 2,000 lines ask as much as 10,000 players. Of all players, seven in ten are in an
 * alliance; each does something in the town about every twenty seconds, writes to the alliance every five minutes and fights every ten, for a minute.
 * -Dbattle=60 lets everybody fight again after a minute instead of ten; the towns need armies for it, which "found" does not give them.
 * -Dcalm=20 waits so many seconds after the last sign-in before it measures.
 * What is written says when: "news" is how long it takes until an ally has it.
 */
public class Load {
    static final String PROTOCOL = System.getProperty("protocol", "19");
    /** What usually stands in requests and answers (Wire.java): with it both travel packed, as those of the app do. Without the file they travel as they are. */
    static final byte[] USUAL = usual(Path.of(System.getProperty("wire", "golden/wire.json")));
    static final boolean LINE = Boolean.getBoolean("line");
    /** With a line the app looks so often by itself. */
    static final int SAFE = 90_000;
    static final LongAdder RINGS = new LongAdder(), LINE_BYTES = new LongAdder(), HTTP_BYTES = new LongAdder();
    static final AtomicInteger wired = new AtomicInteger();
    static final int LOOK = 30_000, ALONE = 60_000, BOARD = 30_000, DEED = 20_000, BATTLE = 1_000 * Integer.getInteger("battle", 600), TALK = 300_000, FIGHT = 60_000, ORDERS = 10_000;
    static final Pattern TOKEN = Pattern.compile("\"token\":\"([^\"]+)\""),
            MARK = Pattern.compile("\"mark\":\"([^\"]+)\""), BATTLE_ID = Pattern.compile("\"battleId\":(\\d+)"), ACCOUNT = Pattern.compile("\"accountId\":(\\d+)"),
            SAID = Pattern.compile("\"id\":(\\d+)[^{}]*\"words\":\"at (\\d+)\""),
            NEWEST = Pattern.compile("\"news\":\\[\\{\"id\":(\\d+)"),
            SECRET = Pattern.compile("\"secret\":\"([^\"]+)\""), CODE = Pattern.compile("\"code\":\"([A-Z_]+)\""),
            COUNT = Pattern.compile("\"count\":(\\d+)");

    static final class Times {
        final LongAdder count = new LongAdder(), bytes = new LongAdder();
        /** By the logarithm, forty steps for every doubling. */
        final LongAdder[] steps = new LongAdder[1000];

        Times() {
            Arrays.setAll(steps, i -> new LongAdder());
        }

        void add(long micros, long size) {
            count.increment();
            bytes.add(size);
            steps[(int) Math.min(999, Math.max(0, 40 * Math.log(Math.max(1, micros)) / Math.log(2)))].increment();
        }

        double ms(double share) {
            long most = (long) (count.sum() * share), sum = 0;
            for (int i = 0; i < steps.length; i++) {
                sum += steps[i].sum();
                if (sum > most) {
                    return Math.pow(2, (i + 1) / 40.0) / 1000;
                }
            }
            return 0;
        }
    }

    static final Map<String, Times> TIMES = new ConcurrentSkipListMap<>();
    static final Map<String, LongAdder> ANSWERS = new ConcurrentSkipListMap<>();
    static final AtomicInteger online = new AtomicInteger();
    static volatile boolean measured, over;

    record Answer(int status, String text) {}

    /** One line to the server, as one phone has it. */
    static final class Line implements AutoCloseable {
        final InetSocketAddress to;
        final int number;
        Socket socket;
        BufferedInputStream in;
        String token, mark = "none";
        Wire wire;

        Line(InetSocketAddress to, int number) {
            this.to = to;
            this.number = number;
        }

        Answer ask(String kind, String method, String path, String body) throws IOException {
            if (wire != null && (path.equals("/v1/actions") || path.endsWith("/orders"))) {
                long from = System.nanoTime();
                try {
                    byte[] answer = wire.ask(path, mark, pack(body.getBytes(StandardCharsets.UTF_8)));
                    return took(kind, from, (answer[1] & 255) << 8 | answer[2] & 255, Arrays.copyOfRange(answer, 3, answer.length), answer.length + 4);
                } catch (IOException e) {
                    note(kind, "the line broke: " + e.getMessage());
                    wire.close();
                    wire = null;
                }
            }
            for (int attempt = 0; ; attempt++) {
                long from = System.nanoTime();
                try {
                    if (socket == null) {
                        socket = new Socket();
                        socket.setTcpNoDelay(true);
                        socket.setSoTimeout(60_000);
                        // more players than one address has ports
                        socket.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 1, (byte) (1 + number / 20_000)}), 0));
                        socket.connect(to, 30_000);
                        in = new BufferedInputStream(socket.getInputStream(), 2048);
                    }
                    byte[] content = body == null ? new byte[0] : USUAL == null ? body.getBytes(StandardCharsets.UTF_8) : pack(body.getBytes(StandardCharsets.UTF_8));
                    StringBuilder head = new StringBuilder(400).append(method).append(' ').append(path).append(" HTTP/1.1\r\nHost: astra\r\nAccept-Encoding: gzip\r\n").append(USUAL == null ? "" : "User-Agent: Astra/1\r\n")
                            .append(token == null ? "X-Astra-Protocol: " + PROTOCOL : "Authorization: Bearer " + token).append("\r\nTown: ").append(mark);
                    if (body != null) {
                        head.append("\r\nContent-Type: ").append(USUAL == null ? "application/json" : "a/1");
                    }
                    head.append("\r\nContent-Length: ").append(content.length).append("\r\n\r\n");
                    ByteArrayOutputStream all = new ByteArrayOutputStream();
                    all.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
                    all.write(content);
                    socket.getOutputStream().write(all.toByteArray());
                    if (measured) {
                        HTTP_BYTES.add(all.size());
                    }
                    return read(kind, from);
                } catch (IOException e) {
                    close();
                    if (attempt == 1 || over) {
                        note(kind, "lost: " + e.getClass().getSimpleName());
                        throw e;
                    }
                }
            }
        }

        private int heads;

        private String line() throws IOException {
            StringBuilder s = new StringBuilder();
            heads++;
            for (int c = in.read(); c != '\n'; c = in.read()) {
                heads++;
                if (c < 0) {
                    throw new EOFException();
                }
                if (c != '\r') {
                    s.append((char) c);
                }
            }
            return s.toString();
        }

        private Answer read(String kind, long from) throws IOException {
            heads = 0;
            int status = Integer.parseInt(line().split(" ")[1]);
            int length = 0;
            boolean chunked = false, packed = false, ends = false;
            for (String h = line().toLowerCase(); !h.isEmpty(); h = line().toLowerCase()) {
                if (h.startsWith("content-length:")) {
                    length = Integer.parseInt(h.substring(15).strip());
                }
                chunked |= h.startsWith("transfer-encoding:") && h.contains("chunked");
                packed |= h.startsWith("content-encoding:") && h.contains("gzip");
                ends |= h.startsWith("connection:") && h.contains("close");
            }
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (chunked) {
                for (int size = Integer.parseInt(line(), 16); size > 0; size = Integer.parseInt(line(), 16)) {
                    body.write(in.readNBytes(size));
                    line();
                }
                line();
            } else {
                body.write(in.readNBytes(length));
            }
            if (measured) {
                HTTP_BYTES.add(heads + body.size());
            }
            byte[] content = body.toByteArray();
            if (packed) {
                try (InputStream open = new GZIPInputStream(new ByteArrayInputStream(content))) {
                    content = open.readAllBytes();
                }
            }
            if (ends) {
                close();
            }
            return took(kind, from, status, content, body.size());
        }

        private Answer took(String kind, long from, int status, byte[] content, int size) throws IOException {
            long micros = (System.nanoTime() - from) / 1000;
            String text = new String(unpack(content), StandardCharsets.UTF_8);
            if (measured) {
                TIMES.computeIfAbsent(kind, k -> new Times()).add(micros, size);
            }
            String code = status == 200 ? "" : find(CODE, text);
            note(kind, status + (code == null || code.isEmpty() ? "" : " " + code));
            String now = find(MARK, text);
            mark = now == null ? mark : now;
            return new Answer(status, text);
        }

        void wire() throws IOException {
            wire = new Wire(this);
        }

        @Override
        public void close() {
            try {
                if (socket != null) {
                    socket.close();
                }
            } catch (IOException e) {
                // it is gone in any case
            }
            socket = null;
            if (over && wire != null) {
                wire.close();
            }
        }
    }

    /** The WebSocket of one phone, as far as it needs one. */
    static final class Wire {
        final Socket socket = new Socket();
        final java.util.concurrent.LinkedBlockingQueue<byte[]> answers = new java.util.concurrent.LinkedBlockingQueue<>();
        final java.util.concurrent.LinkedBlockingQueue<Integer> rings = new java.util.concurrent.LinkedBlockingQueue<>();
        volatile boolean broken;
        private volatile String why = "";
        private int number;

        Wire(Line of) throws IOException {
            socket.setTcpNoDelay(true);
            socket.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 2, (byte) (1 + of.number / 20_000)}), 0));
            socket.connect(of.to, 30_000);
            socket.setSoTimeout(30_000);
            socket.getOutputStream().write(("GET /v1/line HTTP/1.1\r\nHost: astra\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nAuthorization: Bearer "
                    + of.token + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream(), 1024);
            StringBuilder head = new StringBuilder();
            while (head.indexOf("\r\n\r\n") < 0) {
                int c = in.read();
                if (c < 0) {
                    throw new EOFException();
                }
                head.append((char) c);
            }
            if (!head.toString().startsWith("HTTP/1.1 101")) {
                throw new IOException(head.toString());
            }
            socket.setSoTimeout(0);
            wired.incrementAndGet();
            Thread.startVirtualThread(() -> listen(in));
        }

        private void listen(BufferedInputStream in) {
            try {
                while (true) {
                    int kind = in.read() & 15, length = in.read();
                    if (length == 126) {
                        length = in.read() << 8 | in.read();
                    } else if (length < 0 || length == 127) {
                        throw new EOFException();
                    }
                    byte[] all = in.readNBytes(length);
                    if (measured) {
                        LINE_BYTES.add(length + (length < 126 ? 2 : 4));
                    }
                    if (kind == 8 || all.length < length) {
                        throw new EOFException();
                    } else if (all[0] == 0) {
                        if (measured) {
                            RINGS.increment();
                        }
                        rings.add((int) all[1]);
                    } else {
                        answers.add(all);
                    }
                }
            } catch (IOException e) {
                why = e.toString();
                close();
            }
        }

        byte[] ask(String path, String mark, byte[] body) throws IOException {
            number = number % 255 + 1;
            ByteArrayOutputStream m = new ByteArrayOutputStream();
            m.write(number);
            if (path.equals("/v1/actions")) {
                m.write(1);
                m.write(mark.length());
                m.writeBytes(mark.getBytes(StandardCharsets.US_ASCII));
            } else {
                m.write(2);
                m.writeBytes(java.nio.ByteBuffer.allocate(8).putLong(Long.parseLong(path.split("/")[3])).array());
            }
            m.writeBytes(body);
            byte[] all = m.toByteArray();
            ByteArrayOutputStream frame = new ByteArrayOutputStream();
            frame.write(0x82);
            if (all.length < 126) {
                frame.write(128 | all.length);
            } else {
                frame.write(128 | 126);
                frame.write(all.length >> 8);
                frame.write(all.length);
            }
            byte[] mask = new byte[4];
            ThreadLocalRandom.current().nextBytes(mask);
            frame.writeBytes(mask);
            for (int i = 0; i < all.length; i++) {
                frame.write(all[i] ^ mask[i & 3]);
            }
            if (measured) {
                LINE_BYTES.add(frame.size());
            }
            socket.getOutputStream().write(frame.toByteArray());
            try {
                byte[] answer = broken ? null : answers.poll(30, java.util.concurrent.TimeUnit.SECONDS);
                if (answer == null || answer.length == 0 || (answer[0] & 255) != number) {
                    throw new IOException(broken ? "cut off, " + why : "no answer");
                }
                return answer;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
        }

        void close() {
            if (!broken) {
                broken = true;
                wired.decrementAndGet();
                answers.add(new byte[0]);
            }
            try {
                socket.close();
            } catch (IOException e) {
                // it is gone in any case
            }
        }
    }

    // ------------------------------------------------------------------ as in Wire.java

    static byte[] usual(Path file) {
        if (!Files.exists(file)) {
            return null;
        }
        try {
            Matcher m = Pattern.compile("\"usual\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*+)\"").matcher(Files.readString(file));
            return m.find() ? m.group(1).replaceAll("\\\\(.)", "$1").getBytes(StandardCharsets.US_ASCII) : null;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] pack(byte[] text) {
        Deflater zip = new Deflater(6, true);
        zip.setDictionary(USUAL);
        zip.setInput(text);
        zip.finish();
        byte[] to = new byte[text.length + 100];
        to[0] = 1;
        int n = 1 + zip.deflate(to, 1, to.length - 1);
        zip.end();
        return n < text.length ? Arrays.copyOf(to, n) : text;
    }

    static byte[] unpack(byte[] body) throws IOException {
        if (body.length == 0 || body[0] != 1) {
            return body;
        }
        Inflater zip = new Inflater(true);
        try {
            zip.setDictionary(USUAL);
            zip.setInput(body, 1, body.length - 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream(body.length * 4);
            byte[] part = new byte[4096];
            while (!zip.finished()) {
                out.write(part, 0, zip.inflate(part));
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            throw new IOException(e);
        } finally {
            zip.end();
        }
    }

    static void note(String kind, String what) {
        if (measured) {
            ANSWERS.computeIfAbsent(kind + " > " + what, k -> new LongAdder()).increment();
        }
    }

    static String find(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    static List<InetSocketAddress> addresses(String text) {
        return Arrays.stream(text.split(",")).map(a -> new InetSocketAddress(a.substring(0, a.lastIndexOf(':')), Integer.parseInt(a.substring(a.lastIndexOf(':') + 1)))).toList();
    }

    public static void main(String[] args) throws Exception {
        List<InetSocketAddress> to = addresses(args[1]);
        Path file = Path.of(args[2]);
        int players = Integer.parseInt(args[3]);
        if (args[0].equals("found")) {
            found(to, file, players);
        } else {
            play(to, file, players, Integer.parseInt(args[4]), args.length > 5 ? Double.parseDouble(args[5]) : 1, args.length > 6 ? Integer.parseInt(args[6]) : 1_000);
        }
    }

    static void found(List<InetSocketAddress> to, Path file, int players) throws Exception {
        ConcurrentHashMap<Integer, String> all = new ConcurrentHashMap<>();
        Semaphore few = new Semaphore(48);
        CountDownLatch done = new CountDownLatch(players);
        for (int i = 0; i < players; i++) {
            int n = i;
            few.acquire();
            Thread.startVirtualThread(() -> {
                try (Line line = new Line(to.get(n % to.size()), n)) {
                    String text = line.ask("found", "POST", "/v1/accounts", "").text;
                    all.put(n, find(ACCOUNT, text) + " " + find(SECRET, text));
                } catch (IOException e) {
                    System.err.println(e);
                } finally {
                    few.release();
                    done.countDown();
                }
            });
        }
        done.await();
        Files.write(file, new TreeMap<>(all).values());
        System.out.println(all.size() + " towns founded");
    }

    static void play(List<InetSocketAddress> to, Path file, int players, int seconds, double speed, int rush) throws Exception {
        List<String> keys = Files.readAllLines(file);
        AtomicLong failed = new AtomicLong();
        long ramp = Math.max(3_000, players * 1_000L / rush);
        List<Thread> all = new ArrayList<>();
        for (int i = 0; i < Math.min(players, keys.size()); i++) {
            int n = i;
            all.add(Thread.startVirtualThread(() -> {
                try (Line line = new Line(to.get(n % to.size()), n)) {
                    Thread.sleep(ThreadLocalRandom.current().nextLong(ramp));
                    player(line, keys.get(n).split(" "), speed);
                } catch (InterruptedException e) {
                    // time is up
                } catch (Exception e) {
                    failed.incrementAndGet();
                }
            }));
        }
        Thread.sleep(ramp + 1_000L * Integer.getInteger("calm", 3)); // the rush of all sign-ins has to be over
        measured = true;
        long from = System.nanoTime();
        int most = online.get();
        Thread.sleep(seconds * 1000L);
        measured = false;
        double took = (System.nanoTime() - from) / 1e9;
        int last = online.get();
        int lines = wired.get();
        over = true;
        all.forEach(Thread::interrupt);
        long total = 0, bytes = 0;
        System.out.printf("%-10s %9s %9s %8s %8s %8s %8s%n", "request", "count", "a second", "half ms", "95% ms", "99% ms", "bytes");
        for (Map.Entry<String, Times> e : TIMES.entrySet()) {
            Times t = e.getValue();
            long count = t.count.sum();
            total += count;
            bytes += t.bytes.sum();
            System.out.printf("%-10s %9d %9.1f %8.1f %8.1f %8.1f %8d%n", e.getKey(), count, count / took, t.ms(.5), t.ms(.95), t.ms(.99), t.bytes.sum() / Math.max(1, count));
        }
        System.out.printf("%d players at the beginning, %d at the end, speed %.1f: as many requests as %.0f players. %.0f requests a second, %.1f MB a second, %d gave up%n",
                most, last, speed, last * speed, total / took, bytes / took / 1e6, failed.get());
        System.out.printf("all bytes of requests and answers with their heads: HTTP %.1f KB a second, the line %.1f KB a second; %d lines open, %.1f rings a second%n",
                HTTP_BYTES.sum() / took / 1e3, LINE_BYTES.sum() / took / 1e3, lines, RINGS.sum() / took);
        ANSWERS.forEach((k, n) -> {
            if (!k.endsWith("> 200")) {
                System.out.println("  " + k + ": " + n.sum());
            }
        });
        System.exit(0);
    }

    static void rest(double ms, double speed) throws InterruptedException {
        Thread.sleep((long) Math.max(1, ms * (.8 + .4 * ThreadLocalRandom.current().nextDouble()) / speed));
    }

    static void player(Line line, String[] key, double speed) throws Exception {
        String who = "{\"accountId\":" + key[0] + ",\"secret\":\"" + key[1] + "\"}";
        Answer in = line.ask("sign in", "POST", "/v1/sessions", who);
        if (in.status != 200) {
            throw new IOException(in.text);
        }
        line.token = find(TOKEN, in.text);
        online.incrementAndGet();
        try {
            if (LINE) {
                line.wire();
            }
            boolean allied = in.text.contains("\"membership\":{");
            long seq = 0, newest = 1;
            double now = 0, look = LOOK * Math.random(), news = 0, deed = DEED * Math.random(), battle = BATTLE * Math.random(), talk = allied ? TALK * Math.random() : Double.MAX_VALUE;
            while (true) {
                double next = Math.min(Math.min(look, talk), Math.min(deed, battle));
                Integer rang = null;
                long slept = System.nanoTime();
                double nap = Math.max(1, next - now);
                if (line.wire == null) {
                    rest(nap, speed);
                } else {
                    rang = line.wire.rings.poll((long) Math.max(1, nap * (.8 + .4 * ThreadLocalRandom.current().nextDouble()) / speed), java.util.concurrent.TimeUnit.MILLISECONDS);
                }
                if (rang != null) { // it looks at once, for all that is there
                    now = Math.min(next - 1, now + (System.nanoTime() - slept) / 1e6 * speed);
                    look = now;
                    news = now;
                    next = now;
                }
                now = next;
                if (next == battle && rang == null) {
                    fight(line, speed);
                    now += FIGHT;
                    battle = now + 2 * BATTLE * Math.random();
                    look = Math.max(look, now);
                    deed = Math.max(deed, now);
                    continue;
                }
                if (next == talk && rang == null) {
                    talk = now + 2 * TALK * Math.random();
                    line.ask("talk", "POST", "/v1/alliance/chat", "{\"id\":\"" + Long.toHexString(ThreadLocalRandom.current().nextLong()) + "\",\"name\":\"at " + System.nanoTime() + "\"}");
                    continue;
                }
                String actions = "";
                if (next == deed && rang == null) {
                    seq++;
                    actions = "{\"id\":\"" + Long.toHexString(ThreadLocalRandom.current().nextLong()) + "\",\"seq\":" + seq + ",\"type\":\"collect\",\"building\":" + (2 + ThreadLocalRandom.current().nextInt(20)) + "}";
                    deed = now + DEED;
                }
                look = now + (line.wire != null ? SAFE : allied ? LOOK : ALONE); // the town comes with everything
                boolean board = allied && news - now < (line.wire != null ? SAFE / 2 : 4_000), stands = board; // nobody has the window of the alliance open, so these only go along
                news = board ? now + (line.wire != null ? SAFE : BOARD) : news;
                Answer a = line.ask(actions.isEmpty() ? "look" : "deed", "POST", "/v1/actions", "{" + (actions.isEmpty() ? "" : "\"actions\":[" + actions + "]")
                        + (board && !actions.isEmpty() ? "," : "") + (board ? "\"look\":{" + (stands ? "\"war\":true," : "") + "\"news\":" + newest + "}" : "") + "}");
                if (a.status == 401) {
                    throw new IOException(a.text);
                }
                for (Matcher said = SAID.matcher(a.text); measured && said.find(); ) {
                    if (Long.parseLong(said.group(1)) > newest && newest > 1) { // not what was there before
                        TIMES.computeIfAbsent("news", k -> new Times()).add((System.nanoTime() - Long.parseLong(said.group(2))) / 1000, 0);
                    }
                }
                var told = NEWEST.matcher(a.text);
                if (told.find()) { // like the app: only what is newer comes the next time
                    newest = Long.parseLong(told.group(1));
                }
            }
        } finally {
            online.decrementAndGet();
        }
    }

    static void fight(Line line, double speed) throws Exception {
        String id = Long.toHexString(ThreadLocalRandom.current().nextLong());
        Answer offer = line.ask("search", "POST", "/v1/battles", "{\"requestId\":\"" + id + "\",\"mission\":\"\",\"breakTreaty\":true}");
        if (offer.status != 200) {
            return;
        }
        String battle = "/v1/battles/" + find(BATTLE_ID, offer.text);
        rest(5_000, speed);
        if (line.ask("start", "POST", battle + "/start", "{\"change\":true}").status != 200) {
            return;
        }
        // whoever is in the army comes from the edge of the ground, half a second after the other, as steps since the battle began: so the server has a real battle to compute
        List<Integer> army = new ArrayList<>();
        int begins = offer.text.indexOf("\"army\":[");
        Matcher slots = COUNT.matcher(begins < 0 ? "" : offer.text.substring(begins, offer.text.indexOf(']', begins)));
        for (int slot = 0; slots.find(); slot++) {
            for (int i = Integer.parseInt(slots.group(1)); i > 0; i--) {
                army.add(slot);
            }
        }
        int sent = 0;
        for (int t = 0; t < FIGHT - 5_000; t += ORDERS) {
            rest(ORDERS, speed);
            StringBuilder brief = new StringBuilder();
            int from = sent;
            for (; sent < army.size() && sent < from + 15; sent++) {
                brief.append(brief.isEmpty() ? "" : ",").append(sent == from ? 10 + 4 * sent : 4).append(",0,").append(army.get(sent)).append(",500,").append(4_000 + sent * 7_919 % 50_000);
            }
            line.ask("orders", "POST", battle + "/orders", "{\"from\":" + from + ",\"brief\":[" + brief + "]}");
        }
        line.ask("finish", "POST", battle + "/finish", "{\"from\":" + sent + ",\"brief\":[]}");
    }
}
