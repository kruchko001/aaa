package com.astra.server;

import com.astra.content.Content;
import com.astra.rules.Action;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** The HTTP surface: thin, no rules in here. */
public final class Web {
    static final String ACCOUNT = "astra.account";
    static final String TOKEN = "astra.token";
    static final String PROTOCOL_HEADER = "X-Astra-Protocol";
    static final int MAX_BODY = 512 * 1024;

    private Web() {}

    @RestController
    @RequestMapping("/v1")
    static class Routes {
        private final Accounts accounts;
        private final Links links;
        private final Towns towns;
        private final Battles battles;
        private final Alliances alliances;
        private final Wars wars;
        private final Parliament parliament;
        private final Prizes prizes;
        private final GameData data;
        private final Watch watch;
        private final Abroad abroad;
        private final Limits limits;

        Routes(Accounts accounts, Links links, Towns towns, Battles battles, Alliances alliances, Wars wars, Parliament parliament, Prizes prizes,
               GameData data, Watch watch, Abroad abroad, Limits limits) {
            this.accounts = accounts;
            this.links = links;
            this.towns = towns;
            this.battles = battles;
            this.alliances = alliances;
            this.wars = wars;
            this.parliament = parliament;
            this.prizes = prizes;
            this.data = data;
            this.watch = watch;
            this.abroad = abroad;
            this.limits = limits;
        }

        @PostMapping("/accounts")
        Api.Registered register(HttpServletRequest request) {
            int hops = hops(request);
            abroad.found(hops, spoken(request));
            if (hops > 0 && !limits.founds()) {
                throw Units.busy(); // whoever has sent it asks the next unit
            }
            return accounts.register();
        }

        @PostMapping("/sessions")
        Api.SessionOpened signIn(@RequestBody Api.SignIn who, HttpServletRequest request, HttpServletResponse response) {
            abroad.signIn(who, hops(request), spoken(request));
            if (hops(request) > 0) {
                response.setHeader(Units.UNIT, "" + abroad.unit()); // whoever has sent it here remembers it
            }
            Api.SessionOpened open = accounts.signIn(who, Gate.protocolOf(request));
            request.setAttribute(ACCOUNT, who.accountId());
            Heard also = hear(who.accountId(), who.look(), open.town());
            return new Api.SessionOpened(open.token(), open.contentVersion(), open.contentSum(), open.words(), open.town(), also.war, also.news);
        }

        /** How many servers have passed this request on: 0 if it comes from a device. */
        private static int hops(HttpServletRequest request) {
            String said = request.getHeader(Units.HOPS);
            return said == null ? 0 : said.matches("\\d") ? Integer.parseInt(said) : Units.MOST_HOPS;
        }

        /** What a device has said about itself, for the server that answers in our place. */
        private static Map<String, String> spoken(HttpServletRequest request) {
            Map<String, String> all = new HashMap<>();
            for (String name : List.of(PROTOCOL_HEADER, Slim.HEADER)) {
                if (request.getHeader(name) != null) {
                    all.put(name, request.getHeader(name));
                }
            }
            return all;
        }

        private record Heard(Api.WarSign war, List<Api.News> news) {}

        /** What was asked for beside the town. Nothing without an alliance, as the town will say. {@code town} is as fresh as an answer has to be, or null. */
        private Heard hear(long account, Api.Look look, Api.Town town) {
            boolean news = look != null && look.news() != null && look.news() >= 0;
            if (look == null || !look.war() && !news) {
                return new Heard(null, null);
            }
            if (town != null && town.membership() == null) {
                return new Heard(null, null);
            }
            try {
                return new Heard(!look.war() ? null : town == null ? wars.sign(account) : wars.sign(town.membership()), news ? alliances.news(account, look.news()) : null);
            } catch (ApiException e) {
                return new Heard(null, null);
            }
        }

        /** Link Device: a code for this town. */
        @PostMapping("/link")
        Api.Link link(@RequestAttribute(ACCOUNT) long account) {
            return links.offer(account);
        }

        @PostMapping("/link/look")
        Api.Linked lookAtLink(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.LinkCode with) {
            return abroad.look(new Abroad.Asker(account, with.code()), 0);
        }

        /** Answers with a key to the other town. With it the device signs in anew. */
        @PostMapping("/link/use")
        Api.Registered useLink(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.LinkCode with) {
            return abroad.use(new Abroad.Asker(account, with.code()), 0);
        }

        /** Shuts out every other device with this town. */
        @PostMapping("/link/alone")
        Api.Link unlink(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.Unlink me) {
            return links.alone(account, me);
        }

        @GetMapping("/content/{version}")
        ResponseEntity<byte[]> content(@PathVariable String version) {
            if (!version.equals(data.content().version)) {
                throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
            }
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                    .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePublic().immutable())
                    .body(data.json());
        }

        /** The names and descriptions of the game data in another language: English text to its translation. */
        @GetMapping("/words/{language}/{version}")
        ResponseEntity<byte[]> words(@PathVariable String language, @PathVariable String version) {
            GameData.Words words = data.words().get(language);
            if (words == null || !words.version().equals(version)) {
                throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
            }
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                    .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePublic().immutable())
                    .body(words.json());
        }

        /** Everything the player does in the town, and the regular questions: one request for all that is due. */
        @PostMapping("/actions")
        Api.BatchAnswer act(@RequestAttribute(ACCOUNT) long account, @RequestAttribute(TOKEN) String token,
                            @RequestBody Api.ActionBatch batch) {
            Api.Look look = batch.look();
            boolean regular = look != null && (look.war() || look.news() != null && look.news() >= 0); // it is time to look what others have done
            boolean town = look == null || look.town() == null || look.town();
            List<Action> actions = batch.actions() == null ? List.of() : batch.actions();
            if (actions.isEmpty() && !town) {
                accounts.require(token);
            }
            Api.BatchAnswer done = towns.act(account, token, actions, town, !regular);
            Heard also = hear(account, look, done.town()); // what was done is answered in any case
            return new Api.BatchAnswer(done.answers(), done.town(), also.war, also.news);
        }

        @PostMapping("/battles")
        Api.Offer offer(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.BattleRequest request) {
            return battles.offer(account, request).with(towns.view(account));
        }

        @GetMapping("/battles")
        List<Api.LogEntry> log(@RequestAttribute(ACCOUNT) long account) {
            return battles.log(account);
        }

        @PostMapping("/battles/{id}/start")
        Api.Started start(@RequestAttribute(ACCOUNT) long account, @PathVariable long id, @RequestBody(required = false) Api.StartRequest how) {
            return battles.start(account, id, how != null && how.change());
        }

        @PostMapping("/battles/{id}/orders")
        Api.OrdersTaken orders(@RequestAttribute(ACCOUNT) long account, @RequestAttribute(TOKEN) String token, @PathVariable long id,
                               @RequestBody Api.OrderBatch batch) {
            Api.OrdersTaken taken = battles.orders(account, token, id, batch);
            if (taken == null) {
                accounts.require(token); // it says so if this is the reason
                throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
            }
            return taken;
        }

        @PostMapping("/battles/{id}/finish")
        Api.Settled finish(@RequestAttribute(ACCOUNT) long account, @PathVariable long id,
                           @RequestBody(required = false) Api.OrderBatch last) {
            return battles.finish(account, id, last);
        }

        @PostMapping("/battles/{id}/award")
        Api.Town award(@RequestAttribute(ACCOUNT) long account, @PathVariable long id) {
            return battles.award(account, id);
        }

        /** Somebody else's town, or their War Base. */
        @GetMapping("/towns/{id}")
        Api.Home visit(@PathVariable long id, @RequestParam(defaultValue = "false") boolean war) {
            return abroad.visit(id, war, 0);
        }

        @GetMapping("/battles/{id}/replay")
        Api.Replay replay(@RequestAttribute(ACCOUNT) long account, @PathVariable long id) {
            return battles.replay(account, id);
        }

        @GetMapping("/ranking")
        Api.Ranking ranking(@RequestAttribute(ACCOUNT) long account) {
            return towns.ranking(account);
        }

        @GetMapping("/alliances")
        List<Api.AllianceRow> find(@RequestAttribute(ACCOUNT) long account, @RequestParam(defaultValue = "") String name,
                                   @RequestParam(defaultValue = "0") int medals, @RequestParam(defaultValue = "0") int glory) {
            return abroad.find(account, name, medals, glory);
        }

        @GetMapping("/alliances/daily")
        List<Api.AllianceRow> dailyAlliance(@RequestAttribute(ACCOUNT) long account) {
            return alliances.daily(account);
        }

        @GetMapping("/alliances/ranking")
        List<Api.AllianceRow> allianceRanking(@RequestParam(defaultValue = "medals") String by) {
            return alliances.ranking(by.equals("glory"));
        }

        /** A look is several questions one after the other. What it is about may go away in between; asked once more, the answer says so. */
        private static <T> T look(Supplier<T> all) {
            try {
                return all.get();
            } catch (EmptyResultDataAccessException e) {
                return all.get();
            }
        }

        @GetMapping("/alliance")
        Api.Alliance alliance(@RequestAttribute(ACCOUNT) long account) {
            return look(() -> alliances.mine(account));
        }

        /** What is new on the board since the last look. */
        @GetMapping("/alliance/news")
        List<Api.News> news(@RequestAttribute(ACCOUNT) long account, @RequestParam(defaultValue = "0") long after) {
            return alliances.news(account, after);
        }

        @GetMapping(value = "/alliance/news", params = "before")
        List<Api.News> olderNews(@RequestAttribute(ACCOUNT) long account, @RequestParam long before) {
            return alliances.older(account, before);
        }

        @GetMapping("/alliance/laws")
        Api.Laws laws(@RequestAttribute(ACCOUNT) long account) {
            return look(() -> parliament.view(account));
        }

        /** Answers with the town, which knows the alliance; the rest is looked up when a window shows it. */
        @PostMapping("/alliance/{verb}")
        Api.Town alliance(@RequestAttribute(ACCOUNT) long account, @PathVariable String verb, @RequestBody Api.AllianceRequest request) {
            abroad.act(account, verb, request);
            return towns.view(account);
        }

        @GetMapping("/war")
        Api.War war(@RequestAttribute(ACCOUNT) long account) {
            return look(() -> wars.view(account));
        }

        /** How the war stands, in a few numbers. */
        @GetMapping("/war/sign")
        Api.WarSign warSign(@RequestAttribute(ACCOUNT) long account) {
            return look(() -> wars.sign(account));
        }

        @GetMapping("/war/{place}")
        Api.Scouted scout(@RequestAttribute(ACCOUNT) long account, @PathVariable int place) {
            return look(() -> wars.scout(account, place));
        }

        @GetMapping("/war/ally/{place}")
        Api.Ally ally(@RequestAttribute(ACCOUNT) long account, @PathVariable int place) {
            return look(() -> wars.ally(account, place));
        }

        @GetMapping("/events")
        List<Api.LiveEvent> events(@RequestAttribute(ACCOUNT) long account) {
            return prizes.events(account);
        }

        @GetMapping("/events/{id}/ranks")
        Api.EventRanks eventRanks(@RequestAttribute(ACCOUNT) long account, @PathVariable long id) {
            return prizes.ranks(account, id);
        }

        /** Answers with the town: what a reward brought is in its cargo. */
        @PostMapping("/event/{verb}")
        Api.Town event(@RequestAttribute(ACCOUNT) long account, @PathVariable String verb, @RequestBody Api.PrizeRequest request) {
            prizes.event(account, verb, request);
            return towns.view(account);
        }

        @PostMapping("/glory/claim")
        Api.Town claimGlory(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.PrizeRequest request) {
            prizes.glory(account, request);
            return towns.view(account);
        }

        @GetMapping("/season")
        Api.Season season(@RequestAttribute(ACCOUNT) long account) {
            return prizes.season(account);
        }

        @PostMapping("/season/claim")
        Api.Town claimSeason(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.PrizeRequest request) {
            prizes.season(account, request);
            return towns.view(account);
        }

        /** What waits in the inbox, in this language where it can be had. */
        @GetMapping("/letters")
        List<Api.Letter> letters(@RequestAttribute(ACCOUNT) long account, @RequestParam(defaultValue = "en") String language) {
            return prizes.letters(account, language);
        }

        @PostMapping("/letters/open")
        Api.Town openLetter(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.PrizeRequest request) {
            prizes.letter(account, request);
            return towns.view(account);
        }

        @GetMapping("/recruits")
        Api.Recruits recruits(@RequestAttribute(ACCOUNT) long account) {
            return prizes.recruits(account);
        }

        @PostMapping("/recruits/{verb}")
        Api.Town recruit(@RequestAttribute(ACCOUNT) long account, @PathVariable String verb, @RequestBody Api.PrizeRequest request) {
            prizes.recruit(account, verb, request);
            return towns.view(account);
        }

        /** A device tells that something went wrong with it. */
        @PostMapping("/report")
        void report(@RequestAttribute(ACCOUNT) long account, @RequestBody Api.Report report) {
            watch.report(account, report);
        }
    }

    /** Refuses clients that are too old, ended sessions, closed towns, floods and stale content before any rule runs. */
    @Configuration
    static class Gate implements WebMvcConfigurer, HandlerInterceptor {
        /**
         * What may come with older game data. A battle is frozen in its record: once offered it can be fought to its end, even if the data
         * are exchanged meanwhile. And errors are told by whoever has them.
         */
        private static final Pattern ANY_CONTENT = Pattern.compile("/v1/battles/\\d+/(start|orders|finish)|/v1/report");

        /** These prove themselves whose they are, and change nothing outside the town. */
        private static final String ACTIONS = "/v1/actions";
        private static final Pattern ORDERS = Pattern.compile("/v1/battles/\\d+/orders");

        /** What is let through during maintenance: the end of a battle that has begun, and news about errors. */
        private static final Pattern UNDER_WAY = Pattern.compile("/v1/battles/\\d+/(orders|finish)|/v1/report");

        private final Accounts accounts;
        private final Content content;
        private final AstraServer.Settings settings;
        private final Doors doors;
        private final Limits limits;
        private final Watch watch;
        private final Towns towns;

        Gate(Accounts accounts, Content content, AstraServer.Settings settings, Doors doors, Limits limits, Watch watch, Towns towns) {
            this.towns = towns;
            this.accounts = accounts;
            this.content = content;
            this.settings = settings;
            this.doors = doors;
            this.limits = limits;
            this.watch = watch;
        }

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(this).addPathPatterns("/v1/**");
        }

        private void checkProtocol(int protocol) {
            if (protocol < settings.minProtocol()) {
                throw new ApiException(HttpStatus.UPGRADE_REQUIRED, "UPDATE_REQUIRED");
            }
        }

        /** An app says it when it signs in. From then on its session knows. */
        static int protocolOf(HttpServletRequest request) {
            try {
                return request.getIntHeader(PROTOCOL_HEADER);
            } catch (NumberFormatException e) {
                return -1;
            }
        }

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if (request.getContentLengthLong() > MAX_BODY) {
                throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "BAD_REQUEST");
            }
            String path = request.getRequestURI();
            boolean open = path.equals("/v1/accounts") || path.equals("/v1/sessions") || path.startsWith("/v1/content/") || path.startsWith("/v1/words/");
            if (open) {
                checkProtocol(protocolOf(request));
            }
            doors.check(request, UNDER_WAY.matcher(path).matches());
            if (open) {
                return true;
            }
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header == null || !header.startsWith("Bearer ")) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_ENDED");
            }
            String token = header.substring(7);
            Accounts.Session session = path.equals(ACTIONS) || ORDERS.matcher(path).matches() ? accounts.suppose(token) : accounts.require(token);
            request.setAttribute(ACCOUNT, session.account());
            request.setAttribute(TOKEN, token);
            admit(session, path, ANY_CONTENT.matcher(path).matches());
            return true;
        }

        private void admit(Accounts.Session session, String path, boolean anyContent) {
            checkProtocol(session.protocol());
            if (!limits.take(session.account())) {
                watch.note(session.account(), Watch.FLOOD, path.substring(0, Math.min(100, path.length())));
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY");
            }
            if (!anyContent && !content.version.equals(session.content())) {
                throw ApiException.conflict("CONTENT_STALE");
            }
        }

        /** What comes over a line that is open already: actions and looks, or orders. Both prove themselves whose they are. */
        void admit(String token, boolean orders) {
            doors.pause(orders);
            admit(accounts.suppose(token), Lines.PATH, orders);
        }

        @Override
        public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception e) {
            String path = request.getRequestURI();
            if (request.getAttribute(ACCOUNT) instanceof Long account && !path.equals(ACTIONS) && !ORDERS.matcher(path).matches()) {
                towns.busy(account);
            }
        }
    }

    @RestControllerAdvice
    static class Failures {
        private static final Logger LOG = LoggerFactory.getLogger(Failures.class);
        /** MySQL: an option forbids it (super_read_only), it is being shut down, or it is in the read-only mode. */
        private static final Set<Integer> READ_ONLY = Set.of(1290, 1053, 1836);

        /** For answers that do not go out over HTTP. */
        ResponseEntity<Api.Failure> of(Exception e) {
            return switch (e) {
                case ApiException a -> refused(a);
                case PessimisticLockingFailureException p -> busy(p);
                case CannotGetJdbcConnectionException c -> busy(c);
                case CannotCreateTransactionException c -> busy(c);
                case com.fasterxml.jackson.core.JsonProcessingException j -> unreadable(j);
                default -> other(e);
            };
        }

        @ExceptionHandler
        ResponseEntity<Api.Failure> refused(ApiException e) {
            return ResponseEntity.status(e.status).body(new Api.Failure(e.code, e.millis));
        }

        /** Another server has answered. Its words go on as they are. */
        @ExceptionHandler
        ResponseEntity<byte[]> relayed(Abroad.Relayed e, HttpServletRequest request, HttpServletResponse response) {
            if (Routes.hops(request) > 0) {
                response.setHeader(Units.UNIT, "" + e.answer.unit());
            }
            return ResponseEntity.status(e.answer.status()).contentType(MediaType.APPLICATION_JSON).body(e.answer.body());
        }

        /** Two requests met on the same rows, or everybody came at once and the database has no line left. Nothing was changed; everything is safe to repeat. */
        @ExceptionHandler({PessimisticLockingFailureException.class, CannotGetJdbcConnectionException.class, CannotCreateTransactionException.class})
        ResponseEntity<Api.Failure> busy(Exception e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Api.Failure("BUSY"));
        }

        private final AtomicLong told = new AtomicLong(System.nanoTime() - 5_000_000_001L);

        /**
         * The line to the database broke, or it only reads because another one takes its place. That passes, and it is no fault of the request:
         * after a few SERVER_ERRORs the app would give up what it has not sent yet.
         */
        static boolean databaseAway(Throwable e) {
            for (int deep = 0; e != null && deep < 20; e = e.getCause(), deep++) {
                if (e instanceof SQLException s && (READ_ONLY.contains(s.getErrorCode()) || s.getSQLState() != null && s.getSQLState().startsWith("08"))) {
                    return true;
                }
                if (e instanceof TransactionSystemException) { // neither the end nor the way back got through
                    return true;
                }
            }
            return false;
        }

        /** What was sent is no JSON, or a number in the address is none, or too long for one. */
        @ExceptionHandler({HttpMessageNotReadableException.class, TypeMismatchException.class})
        ResponseEntity<Api.Failure> unreadable(Exception e) {
            return ResponseEntity.badRequest().body(new Api.Failure("BAD_REQUEST"));
        }

        @ExceptionHandler
        ResponseEntity<Api.Failure> other(Exception e) {
            if (e instanceof ErrorResponse known) {
                return ResponseEntity.status(known.getStatusCode()).body(new Api.Failure("BAD_REQUEST"));
            }
            if (databaseAway(e)) {
                long now = System.nanoTime();
                long last = told.get();
                if (now - last > 5_000_000_000L && told.compareAndSet(last, now)) { // one line for thousands of requests
                    LOG.warn("the database is away or only reads: {}", e.getMessage());
                }
                return busy(e);
            }
            LOG.error("request failed", e);
            return ResponseEntity.internalServerError().body(new Api.Failure("SERVER_ERROR"));
        }
    }
}
