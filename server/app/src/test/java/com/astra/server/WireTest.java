package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Writes the server's half of golden/wire.json, or finds it as it should be, and reads what the app has packed in the other half. If the usual texts were changed instead
 * of getting a new number, apps and servers of different age would not understand each other any more: this test then fails.
 */
class WireTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MOST = 1 << 20;

    private static List<String> texts() {
        StringBuilder numbers = new StringBuilder("[");
        Random random = new Random(3);
        for (int i = 0; i < 12_000; i++) {
            numbers.append(random.nextInt(1000)).append(i < 11_999 ? "," : "]");
        }
        return List.of("{\"actions\":[{\"id\":\"p3Xq_-9a\",\"seq\":12,\"type\":\"collect\",\"building\":17}]}",
                "{\"town\":{\"serverTime\":1800000000000,\"revision\":77}}", "{\"code\":\"BUSY\"}", "[]", "x", "[" + "7,".repeat(3000) + "7]",
                "{\"words\":\"Straße, forêt, ciudad, 都市 \uD83C\uDFF0\"}", numbers.toString());
    }

    @Test
    void theAppReadsThis() throws Exception {
        Path file = file();
        ObjectNode golden = Files.exists(file) ? (ObjectNode) JSON.readTree(Files.readString(file)) : JSON.createObjectNode();
        ObjectNode now = JSON.createObjectNode();
        now.put("usual", new String(Wire.USUAL, StandardCharsets.US_ASCII));
        for (String text : texts()) {
            byte[] plain = text.getBytes(StandardCharsets.UTF_8);
            byte[] packed = Wire.pack(plain);
            assertTrue(packed.length <= plain.length);
            assertArrayEquals(plain, Wire.packed(packed) ? Wire.unpack(packed, MOST) : packed);
            now.withArray("server").addObject().put("text", text).put("packed", Base64.getEncoder().encodeToString(packed));
        }
        now.set("app", golden.has("app") ? golden.get("app") : JSON.createArrayNode());
        if (Boolean.getBoolean("golden.write")) {
            Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(now) + "\n");
            golden = now;
        }
        assertEquals(golden.get("usual"), now.get("usual"));
        for (JsonNode one : golden.get("server")) { // another zlib may pack otherwise, and is read all the same
            byte[] packed = Base64.getDecoder().decode(one.get("packed").asText());
            assertEquals(one.get("text").asText(), new String(Wire.packed(packed) ? Wire.unpack(packed, MOST) : packed, StandardCharsets.UTF_8));
        }
    }

    @Test
    void whatTheAppHasPackedIsRead() throws Exception {
        JsonNode app = JSON.readTree(Files.readString(file())).get("app");
        assertTrue(app.size() > 5 || Boolean.getBoolean("golden.write"));
        for (JsonNode one : app) {
            byte[] packed = Base64.getDecoder().decode(one.get("packed").asText());
            assertEquals(one.get("text").asText(), new String(Wire.packed(packed) ? Wire.unpack(packed, MOST) : packed, StandardCharsets.UTF_8));
        }
    }

    @Test
    void whatIsDamagedOrTooLongIsNothing() {
        byte[] packed = Wire.pack("[7,7,7,7,7,7,7,7,7,7,7,7,7,7,7,7,7,7]".repeat(100).getBytes(StandardCharsets.US_ASCII));
        assertTrue(packed.length < 100);
        assertNull(Wire.unpack(packed, 3_000)); // a small package can hold a very long text
        assertNull(Wire.unpack(Arrays.copyOf(packed, packed.length - 3), MOST));
        assertNull(Wire.unpack(new byte[] {1}, MOST));
        assertNull(Wire.unpack(new byte[] {1, -1, -1, -1}, MOST));
        assertFalse(Wire.packed(new byte[0]));
    }

    private static Path file() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.isDirectory(p.resolve("golden"))) {
            p = p.getParent();
        }
        return p.resolve("golden").resolve("wire.json");
    }
}
