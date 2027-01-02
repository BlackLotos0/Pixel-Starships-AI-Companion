package com.blacklotos0.pixelstarships.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Keep local training storage bounded; an unsuccessful write never deletes the old file. */
public final class TrainingOutboxPolicy {
    public static final int MAX_LOCAL_BYTES = 20 * 1024 * 1024;
    public static final int MAX_RECORDS_PER_SYNC = 3;
    private TrainingOutboxPolicy() { }

    public static String read(File file, int limit) throws IOException {
        if (file.length() > limit) throw new IOException("Local file exceeds size limit");
        try (FileInputStream input = new FileInputStream(file); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[4096];
            int count;
            while ((count = input.read(chunk)) != -1) {
                if (count > limit - output.size()) throw new IOException("Local file exceeds size limit");
                output.write(chunk, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
    public static void write(File file, String text, int limit) throws IOException {
        if (text.getBytes(StandardCharsets.UTF_8).length > limit) throw new IOException("Local file exceeds size limit");
        AtomicTextFile.write(file, text);
    }
}
