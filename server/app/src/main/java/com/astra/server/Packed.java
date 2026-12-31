package com.astra.server;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Texts as MySQL's COMPRESS and UNCOMPRESS know them: their length in four bytes, the lowest first, and then zlib. They are packed here and not in the
 * database, which all servers share.
 */
final class Packed {
    /** Quick rather than small: what is written with every step of a player is soon written again. */
    private static final int LEVEL = 3;
    /** For what is written once and kept for weeks: a quarter smaller, for a millisecond more. Higher levels hardly save more. */
    private static final int KEPT = 6;
    /** Shorter texts stay as they are. */
    private static final int SHORT = 200;
    private static final int HEAD = 4;
    /** zlib makes no text shorter than a thousandth. */
    private static final long MOST = 1100;

    private Packed() {}

    static byte[] pack(byte[] text) {
        return pack(text, LEVEL);
    }

    /** Smaller, but slower. */
    static byte[] keep(byte[] text) {
        return pack(text, KEPT);
    }

    /** A list in JSON that may be packed or not: with a packed one the fourth byte is 0, which no text has. */
    static byte[] keepList(String text) {
        byte[] plain = text.getBytes(StandardCharsets.UTF_8);
        return plain.length < SHORT ? plain : keep(plain);
    }

    static String list(byte[] kept) {
        return new String(kept.length > HEAD && kept[HEAD - 1] == 0 ? unpack(kept) : kept, StandardCharsets.UTF_8);
    }

    private static byte[] pack(byte[] text, int level) {
        Deflater zip = new Deflater(level);
        try {
            zip.setInput(text);
            zip.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(HEAD + text.length / 4);
            for (int i = 0; i < HEAD; i++) {
                out.write(text.length >> 8 * i);
            }
            byte[] part = new byte[8192];
            while (!zip.finished()) {
                out.write(part, 0, zip.deflate(part));
            }
            return out.toByteArray();
        } finally {
            zip.end();
        }
    }

    static byte[] unpack(byte[] packed) {
        int length = 0;
        for (int i = 0; i < HEAD; i++) {
            length |= (packed[i] & 0xFF) << 8 * i;
        }
        if (length < 0 || length > packed.length * MOST) { // otherwise one damaged row could ask for all the memory there is
            throw new IllegalStateException("a packed text cannot have " + length + " bytes");
        }
        Inflater zip = new Inflater();
        try {
            zip.setInput(packed, HEAD, packed.length - HEAD);
            byte[] text = new byte[length];
            int done = 0;
            while (done < length) {
                int more = zip.inflate(text, done, length - done);
                if (more == 0) {
                    throw new IllegalStateException("a packed text ends too early");
                }
                done += more;
            }
            return text;
        } catch (DataFormatException e) {
            throw new IllegalStateException("a packed text cannot be read", e);
        } finally {
            zip.end();
        }
    }
}
