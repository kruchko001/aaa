package com.astra.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.websocket.CloseReason;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.MessageHandler;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerContainer;
import jakarta.websocket.server.ServerEndpointConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;
import org.apache.tomcat.websocket.server.WsServerContainer;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

/**
 * The line: a WebSocket beside HTTP. What an app sends all the time, its actions, looks and battle orders, takes this way without the headers of a request, and the server can
 * ring ({@link Bell}). It opens like any other request, with the key of the session, and passes the same gate; what it carries is done by the same code as over HTTP and answered
 * with the same words. So an app may change from one to the other at any moment, and one that has no line misses nothing but the bell.
 *
 * <p>Every message is binary. From the app: its number, 1 to 255; what it is; then for {@link #ACTIONS} the length of the mark of the town it has, the mark, and the body of
 * POST /v1/actions; for {@link #ORDERS} the number of the battle in eight bytes and the body of its orders. From the server: the same number, the status in two bytes, and the body.
 * With the number 0 it rings, and the second byte says where to look. Bodies are packed as {@link Wire} does it.
 */
@RestController
class Lines {
    static final String PATH = "/v1/line";
    static final int ACTIONS = 1, ORDERS = 2;
    private static final int LONGEST = 64 * 1024;
    /** The app says something every 90 seconds at least. */
    private static final long SILENT_MS = 200_000, SEND_MS = 10_000;
    /** So many messages may wait for a slow phone. */
    private static final int MOST_WAITING = 16;
    /** An app that was told to look and has not done so is told again after so long. */
    private static final long TELL_AGAIN_MS = 10_000;
    /** Longer messages come in parts. Tomcat keeps room of this size for every line. */
    private static final int PART = 1024;

    private final Web.Gate gate;
    private final Web.Routes routes;
    private final Web.Failures failures;
    private final Slim slim;
    private final Bell bell;
    private final ObjectMapper mapper;
    private final AstraServer.Settings settings;

    Lines(Web.Gate gate, Web.Routes routes, Web.Failures failures, Slim slim, Bell bell, ObjectMapper mapper, AstraServer.Settings settings) {
        this.gate = gate;
        this.routes = routes;
        this.failures = failures;
        this.slim = slim;
        this.bell = bell;
        this.mapper = mapper;
        this.settings = settings;
    }

    @GetMapping(PATH)
    void open(@RequestAttribute(Web.ACCOUNT) long account, @RequestAttribute(Web.TOKEN) String token, HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!settings.line()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
        }
        if (!"websocket".equalsIgnoreCase(request.getHeader("Upgrade"))) {
            throw ApiException.badRequest();
        }
        WsServerContainer container = (WsServerContainer) request.getServletContext().getAttribute(ServerContainer.class.getName());
        container.setDefaultMaxBinaryMessageBufferSize(PART);
        container.setDefaultMaxTextMessageBufferSize(16); // there are none
        container.setAsyncSendTimeout(SEND_MS);
        Line line = new Line(account, token);
        ServerEndpointConfig how = ServerEndpointConfig.Builder.create(Line.class, PATH).configurator(new ServerEndpointConfig.Configurator() {
            @Override
            public <T> T getEndpointInstance(Class<T> type) {
                return type.cast(line);
            }
        }).build();
        container.upgradeHttpToWebSocket(request, response, how, Map.of());
    }

    /** One player's. Messages come one after the other; rings and answers may meet, so whatever goes out waits for its turn. */
    final class Line extends Endpoint implements Bell.Ear {
        private final long account;
        private final String token;
        private final ArrayDeque<ByteBuffer> waiting = new ArrayDeque<>();
        private final ByteArrayOutputStream parts = new ByteArrayOutputStream(0);
        private Session session;
        private boolean sending;
        /** Where the app has been told to look and has not looked since. */
        private int told;
        private long toldAt;

        Line(long account, String token) {
            this.account = account;
            this.token = token;
        }

        @Override
        public void onOpen(Session session, EndpointConfig config) {
            this.session = session;
            session.setMaxIdleTimeout(SILENT_MS);
            session.addMessageHandler(ByteBuffer.class, (MessageHandler.Partial<ByteBuffer>) this::part);
            bell.listen(account, this);
        }

        @Override
        public void onClose(Session session, CloseReason why) {
            bell.leave(account, this);
        }

        @Override
        public void onError(Session session, Throwable why) {
            close(); // the network does that all the time
        }

        @Override
        public void close() {
            bell.leave(account, this);
            try {
                session.close();
            } catch (IOException | IllegalStateException e) {
                // it is gone in any case
            }
        }

        private void part(ByteBuffer part, boolean last) {
            if (parts.size() + part.remaining() > LONGEST) {
                close();
                return;
            }
            byte[] some = new byte[part.remaining()];
            part.get(some);
            if (parts.size() > 0 || !last) {
                parts.writeBytes(some);
                if (!last) {
                    return;
                }
                some = parts.toByteArray();
                parts.reset();
            }
            answer(some);
        }

        private void answer(byte[] message) {
            if (message.length < 3 || message[0] == 0) {
                close();
                return;
            }
            HttpStatus status = HttpStatus.OK;
            Object body;
            boolean ends = false;
            try {
                body = done(message);
            } catch (Exception e) {
                ResponseEntity<Api.Failure> failure = failures.of(e);
                status = HttpStatus.valueOf(failure.getStatusCode().value());
                body = failure.getBody();
                ends = status == HttpStatus.UNAUTHORIZED;
            }
            byte[] text;
            try {
                text = Wire.pack(mapper.writeValueAsBytes(body));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
            byte[] answer = new byte[3 + text.length];
            answer[0] = message[0];
            answer[1] = (byte) (status.value() >> 8);
            answer[2] = (byte) status.value();
            System.arraycopy(text, 0, answer, 3, text.length);
            send(answer);
            if (ends) {
                bell.leave(account, this); // the app hangs up as soon as it has read it
            }
        }

        private Object done(byte[] message) throws IOException {
            if (message[1] == ACTIONS) {
                int from = 3 + message[2];
                Api.ActionBatch batch = read(message, from, Api.ActionBatch.class);
                looks(batch);
                gate.admit(token, false);
                Api.BatchAnswer answer = routes.act(account, token, batch);
                return slim.slim(answer, account, new String(message, 3, from - 3, StandardCharsets.US_ASCII));
            }
            if (message[1] == ORDERS && message.length > 10) {
                Api.OrderBatch batch = read(message, 10, Api.OrderBatch.class);
                gate.admit(token, true);
                return routes.orders(account, token, ByteBuffer.wrap(message, 2, 8).getLong(), batch);
            }
            throw ApiException.badRequest();
        }

        private <T> T read(byte[] message, int from, Class<T> type) throws IOException {
            if (from < 3 || from > message.length) {
                throw ApiException.badRequest();
            }
            byte[] text = Arrays.copyOfRange(message, from, message.length);
            text = Wire.packed(text) ? Wire.unpack(text, Web.MAX_BODY) : text;
            T read = text == null ? null : mapper.readValue(text, type);
            if (read == null) {
                throw ApiException.badRequest();
            }
            return read;
        }

        /** Before it is answered: whatever happens from now on may be missing in the answer, and rings again. */
        private synchronized void looks(Api.ActionBatch batch) {
            Api.Look look = batch.look();
            boolean town = look == null || look.town() == null || look.town() || batch.actions() != null && !batch.actions().isEmpty();
            told &= ~((town ? Bell.TOWN : 0) | (look != null && look.news() != null && look.news() >= 0 ? Bell.BOARD : 0) | (look != null && look.war() ? Bell.WAR : 0));
        }

        @Override
        public void ring(int bits) {
            synchronized (this) {
                long now = System.nanoTime() / 1_000_000;
                if (now - toldAt > TELL_AGAIN_MS) {
                    told = 0;
                }
                bits &= ~told;
                if (bits == 0) {
                    return;
                }
                told |= bits;
                toldAt = now;
            }
            send(new byte[] {0, (byte) bits});
        }

        private void send(byte[] message) {
            boolean full;
            synchronized (waiting) {
                full = waiting.size() >= MOST_WAITING;
                if (!full) {
                    waiting.add(ByteBuffer.wrap(message));
                    if (sending) {
                        return;
                    }
                    sending = true;
                }
            }
            if (full) {
                close();
            } else {
                next();
            }
        }

        private void next() {
            ByteBuffer message;
            synchronized (waiting) {
                message = waiting.poll();
                if (message == null) {
                    sending = false;
                    return;
                }
            }
            try {
                session.getAsyncRemote().sendBinary(message, sent -> {
                    if (sent.isOK()) {
                        next();
                    } else {
                        close();
                    }
                });
            } catch (IllegalStateException e) { // it has been closed meanwhile
                close();
            }
        }
    }
}
