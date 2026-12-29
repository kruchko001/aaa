package com.astra.server;

import java.io.ByteArrayOutputStream;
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
    private static final int HEAD = 4;

    private Packed() {}

    static byte[] pack(byte[] text) {
        Deflater zip = new Deflater(LEVEL);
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
