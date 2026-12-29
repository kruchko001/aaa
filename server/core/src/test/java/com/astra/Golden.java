package com.astra;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;

/** Shared files that tie the Java and the C# implementation together. Regenerate with -Dgolden.write=true. */
public final class Golden {
    public static final ObjectMapper JSON = new ObjectMapper();
    public static final boolean WRITE = Boolean.getBoolean("golden.write");

    private Golden() {}

    public static Path dir() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.isDirectory(p.resolve("golden"))) {
            p = p.getParent();
        }
        if (p == null) {
            throw new IllegalStateException("golden/ not found above the working directory");
        }
        return p.resolve("golden");
    }

    public static String fnv(String text) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < text.length(); i++) {
            h = (h ^ text.charAt(i)) * 0x100000001b3L;
        }
        return String.format("%016x", h);
    }
}
