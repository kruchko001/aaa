package com.astra.server;

import com.astra.content.Content;
import com.astra.rules.Raids;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.sim.BattleRecord;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class AstraServer {
    /** Three of them for every line, and Tomcat reads their size once, from here. What is longer comes and goes in parts. */
    static final int LINE_BUFFER = 1024;

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT); // whatever language this computer speaks: in Arabic or Persian a number in a query would get digits that MySQL cannot read
        System.setProperty("org.apache.tomcat.websocket.DEFAULT_BUFFER_SIZE", "" + LINE_BUFFER);
        SpringApplication.run(AstraServer.class, args);
    }

    @ConfigurationProperties("astra")
    public record Settings(int minProtocol, boolean paceCheck, long sweepMs, int townMemoryMb, int rowMemoryMb, long rememberMs, long gatherMs, long boardMs, boolean seenAtOnce, int keepDays, boolean line, String contentFile, War war, Limit limit, Region region, Unit unit) {
        /** A World War counts its battles when it ends, and nothing may leave before that. */
        private static final int KEPT_AT_LEAST = 7;

        public Settings {
            keepDays = Math.max(KEPT_AT_LEAST, keepDays);
        }
    }

    /** How long the parts of a world war take, and how long an alliance looks for another one before barbarians step in. {@code smaller}: sizes the game does not offer, for tests. */
    public record War(long planningMs, long battleMs, long fallbackMs, List<Integer> smaller) {
        public War {
            smaller = smaller == null ? List.of() : smaller;
        }
    }

    /** Requests of one account: so many come back in a second, and so many can be used up at once. 0: no limit. */
    public record Limit(int perSecond, int burst) {}

    /** The header in which the proxy in front says from which region somebody comes, and the regions where the game is not offered, separated by commas. */
    public record Region(String header, String blocked) {}

    /**
     * Which of many units this server belongs to, the file with the addresses of all, the key they know each other by, and with how many players at once a unit
     * is full: from then on new towns are founded in the next one.
     */
    public record Unit(int number, String file, String key, int players) {}

    /** Said only about the few buildings that are being upgraded, not about each one that is not; and what only the campaign has stands in no town that travels. */
    private abstract static class Seldom {
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        public boolean busy;
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        public String outpost;
    }

    /** Few towns have bought the second place at the Blacksmith, and a town travels often. */
    private abstract static class Bought {
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Village.Study secondStudy;
    }

    @Bean
    Jackson2ObjectMapperBuilderCustomizer shorter() {
        return b -> b.mixIn(Content.PlacedDef.class, Seldom.class).mixIn(BattleRecord.StructureStat.class, Seldom.class).mixIn(Village.class, Bought.class);
    }

    /** Most requests have 300 bytes and most answers less. With Tomcat's own 8 KB each way, 24,000 connections that wait would hold 400 MB. */
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> smallBuffers() {
        return tomcat -> tomcat.addConnectorCustomizers(c -> {
            c.setProperty("socket.appReadBufSize", "2048");
            c.setProperty("socket.appWriteBufSize", "2048");
        });
    }

    @Bean
    GameData gameData(Settings settings) {
        return GameData.load(settings.contentFile());
    }

    @Bean
    Content content(GameData data) {
        return data.content();
    }

    @Bean
    VillageRules villageRules(Content content) {
        return new VillageRules(content);
    }

    @Bean
    RecordBuilder recordBuilder(Content content, VillageRules rules) {
        return new RecordBuilder(content, rules);
    }

    @Bean
    Raids raids(Content content, VillageRules rules) {
        return new Raids(content, rules);
    }

    /** The only time authority. No time from a device is ever used. */
    @Bean
    Onward clock(JdbcClient db) {
        Onward clock = new Onward(System::currentTimeMillis, System::nanoTime);
        clock.notBefore(db.sql("SELECT COALESCE(MAX(clock), 0) FROM server_here").query(Long.class).single());
        return clock;
    }
}
