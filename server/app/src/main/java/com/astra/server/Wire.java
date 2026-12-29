package com.astra.server;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * How texts travel between the app and the server. Most of them are short, and in a short text packing finds nothing to save: so both sides know beforehand what usually
 * stands in them, and only what is different travels. Wire.cs in the app is the other end; golden/wire.json holds both to the same.
 *
 * <p>A packed text begins with the byte 1, the number of the {@link #USUAL} texts it was packed with, followed by plain deflate. Everything else is a text as it is: JSON
 * never begins with that. The usual texts must never be changed: other ones get another number, and with it the app says which ones it knows ({@link #SPEAKS}).
 */
final class Wire {
    /** An app that calls itself this in User-Agent, its shortest header, can unpack. */
    static final String SPEAKS = "Astra/1";
    /** What the app calls a request it may have packed. */
    static final String TYPE = "a/1";
    private static final byte MARK = 1;
    private static final int LEVEL = 6;

    private Wire() {}

    /** The same text again if packing it saves nothing. */
    static byte[] pack(byte[] text) {
        Deflater zip = new Deflater(LEVEL, true);
        try {
            zip.setDictionary(USUAL);
            zip.setInput(text);
            zip.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(64 + text.length / 4);
            out.write(MARK);
            byte[] part = new byte[4096];
            while (!zip.finished()) {
                out.write(part, 0, zip.deflate(part));
            }
            return out.size() < text.length ? out.toByteArray() : text;
        } finally {
            zip.end();
        }
    }

    static boolean packed(byte[] body) {
        return body.length > 0 && body[0] == MARK;
    }

    /** Null if it cannot be read, or would be longer than {@code most}. */
    static byte[] unpack(byte[] body, int most) {
        Inflater zip = new Inflater(true);
        try {
            zip.setDictionary(USUAL);
            zip.setInput(body, 1, body.length - 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream(body.length * 4);
            byte[] part = new byte[4096];
            while (!zip.finished()) {
                int n = zip.inflate(part);
                if (n == 0 || out.size() + n > most) {
                    return null;
                }
                out.write(part, 0, n);
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            return null;
        } finally {
            zip.end();
        }
    }

    /** Made out of recorded requests and answers: what helps most stands at the end. */
    static final byte[] USUAL = ("cavalry\":{\"=\":3},\"rangedcav\":{\"=\":9},\"rangedsiege\":{\"=\":3},\"soldier\":{\"=\":19},\"supplywagon\":{\"=\":4}}}45,\"revision\":7,\"mark\":\",\"change\":{\"~\":"
            + "{\"village\":{\"~\":{\"resources\":{\"~\":{\"oil\":{\"=\":86ace\":32,\"name\":\"Town 1008\",\"score\":8,\"mine\":false},{\"place\":33,\"name\":\"Town 379\",\"score\":8,\""
            + "mine\":false},{\"place\":34,\"name\":\"75}}}}},\"voyages\":{\"~\":{\"0\":{\"~\":{\"startedAt\":{\"=\":179844279164},\"got:gold\":{\"=\":65eneral\":{\"=\":\"napoleon\"}"
            + "}}}},\"goalsPaid\":{\"=\":[\"tourist\"]}}}}},\"sum\":\"}}ce\":9,\"name\":\"Town 841\",\"score\":8,\"mine\":false},{\"place\":10,\"name\":\"Town 1494\",\"score\":8,\"mi"
            + "ne\":false},{\"place\":11,\"name\":\"Town 1920\",\"score\":8,\"mine\":false},{\"place\":5,\"name\":\"Town 102\",\"score\":8,\"mine\":false},{\"place\":6,\"name\":\"To"
            + "wn 637\",\"score\":8,00000],[1,5,10,15,20]],\"counters\":{},\"mine\":{},\"points\":0,\"score\":0,\"pass\":false,\"alliance\":\"\",\"place\":0,\"group\":0,\"claime"
            + "d\":place\":16,\"name\":\"Town 1434\",\"score\":8,\"mine\":false},{\"place\":17,\"name\":\"Town 1681\",\"score\":8,\"mine\":false},{\"place\":18,\"name\"cavalry\":{\""
            + "=\":4},\"commando\":{\"=\":2},\"decoy\":{\"=\":1},\"demolition\":{\"=\":1},\"fighter\":{\"=\":1},\"firstaid\":{\"=\":1},\"73,\"revision\":31,\"mark\":\",\"change\":{\"~\":"
            + "{\"village\":{\"~\":{\"stock\":{\"~\":{\"archer\":{\"=\":20},\"a{\"answers\":[{\"id\":\",\"code\":\"ERA_REQUIRED\"}],\"town\":{\"serverTime\":1798442790699,\"revision\""
            + ":20}}ems\":{\"present\":1}},\"at\":0,\"until\":4102444800000}]\":\"Town 1081\",\"score\":8,\"mine\":false},{\"place\":19,\"name\":\"Town 55\",\"score\":8,\"mine\":f"
            + "alse},{\"place\":20,\"name\":\"Town 1801\",\"scTown 1753\",\"score\":8,\"mine\":false},{\"place\":35,\"name\":\"Town 1267\",\"score\":5,\"mine\":false}],\"alliance"
            + "s\":[{\"place\":1,\"name\":\"Lossaultrally\":{\"=\":1},\"barrage\":{\"=\":1},\"batteringram\":{\"=\":10},\"bazooka\":{\"=\":1},\"betrayal\":{\"=\":1},\"cavalry\":{\"=\":"
            + "4},\"commanplywagon\":{\"=\":5},\"t-bowman\":{\"=\":1},\"t-cataphract\":{\"=\":1},\"t-phalanx\":{\"=\":1},\"t-raider\":{\"=\":1}}},\"generals\":{\"~\":{\"alexanceRan"
            + "k\":0,\"given\":0,\"counts\":false,\"members\":0,\"ready\":0,\"players\":[{\"place\":1,\"name\":\"Town 1764\",\"score\":8,\"mine\":false},{\"pad 3\",\"score\":16,\"mi"
            + "ne\":false},{\"place\":2,\"name\":\"Load 1\",\"score\":16,\"mine\":false},{\"place\":3,\"name\":\"Load 27\",\"score\":16,\"mi88},\"got:food\":{\"=\":36400}}},\"build"
            + "ings\":{\"~\":{\"14\":{\"~\":{\"level\":{\"=\":2},\"since\":{\"=\":1798442788416,25,34],[10,25,50,80,120],[20,50,100,160,240]],\"counters\":{},\"mine\":{},\"poi"
            + "nts\":0,\"score\":0,\"pass\":false,\"alliance\":\"\",\"pla\":[],\"ready\":[]},{\"id\":2,\"event\":\"front\",\"phase\":\"countdown\",\"until\":1798485638000,\"startsAt"
            + "\":1798485638000,\"targets\":[[5,10,[{\"id\":1,\"from\":\"\",\"title\":\"Welcome to Astra\",\"text\":\"Your town is small today. Build Houses, look after yo"
            + "ur Farms and Carav\":{\"=\":1},\"lightsiege\":{\"=\":4},\"machinegun\":{\"=\":1},\"rangedcav\":{\"=\":10},\"rangedsiege\":{\"=\":4},\"recon\":{\"=\":1},\"sabotage\":"
            + "{\"=ans, and take one age after the other. Here is something to begin with.\",\"gift\":{\"share\":0,\"loot\":{\"crowns\":10},\"goods\":0,\"it8,\"mine\":fal"
            + "se},{\"place\":14,\"name\":\"Town 979\",\"score\":8,\"mine\":false},{\"place\":15,\"name\":\"Town 36\",\"score\":8,\"mine\":false},{\"{\"answers\":[{\"id\":\",\"code\":"
            + "\"NOT_ENOUGH\"}],\"town\":{\"serverTime\":17984427893{\"number\":743,\"phase\":\"active\",\"until\":1799625600000,\"triumph\":0,\"place\":0,\"rank\":0,\"alliance"
            + "\":\"\",\"allianceTriumph\":0,\"allian18}}},\"queues\":{\"~\":{\"barracks\":{\"~\":{\"batches\":{\"=\":[{\"item\":\"soldier\",\"count\":1,\"eachMs\":6560,\"paidEach\":{"
            + "\"food\":1,\"generals\":{\"~\":{\"joanofarc\":{\"~\":{\"restUntil\":{\"=\":0}}}}}}},\"openBattle\":{\"=\":0}}},\"sum\":\"}}1}}},\"buildings\":{\"~\":{\"163\":{\"~\":{\"si"
            + "nce\":{\"=\":1798442790696}}}}},\"stats\":{\"~\":{\"collected\":{\"=\":232{\"town\":{\"serverTime\":1798442790826,\"revision\":13,\"mark\":\",\"change\":{\"~\":{\"vi"
            + "llage\":{\"~\":{\"resources\":{\"~\":{\"gold\":{\"=\":192{\"requestId\":\"\",\"breakTreaty\":true,\"after\":{\"from\":,\"brief\":[,\"hash\":\"\"crowns\":true},{\"id\":\"\"t"
            + "ype\":\"raze\",\"building\":\",\"type\":\"cancel\",\"building\":\",\"type\":\"milestone\",\"target\":\"\",\"type\":\"learn\",\"target\":\"\",\"type\":\"study\",\"target\":\"\",\""
            + "type\":\"claim\",\"target\":\"\",\"type\":\"craft\",\"target\":\"\",\"type\":\"sail\",\"target\":\"\",\"type\":\"use\",\"target\":\"\",\"type\":\"plan\",\"target\":\"\",\"type\":\"fe"
            + "tch\",\"building\":\",\"type\":\"work\",\"building\":\",\"type\":\"finish\",\"building\":\",\"type\":\"speed\",\"building\":\",\"type\":\"move\",\"building\":\",\"x\":,\"y\":\","
            + "\"type\":\"place\",\"target\":\"tower\",\"x\":1,\"y\":2},{\"id\":\"\",\"type\":\"upgrade\",\"building\":\",\"type\":\"train\",\"target\":\"soldier\",\"building\":1,\"count\":}"
            + "],\"look\":{\"war\":true,\"news\":{\"actions\":[{\"id\":\"\",\"seq\":1,\"type\":\"collect\",\"building\":2},{\"id\":\"").getBytes(StandardCharsets.US_ASCII);
}
