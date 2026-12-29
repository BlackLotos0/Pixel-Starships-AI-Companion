package com.blacklotos0.pixelstarships.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** UTF-8 file that is replaced in one step: readers see the old or the new content, never a part. */
public final class AtomicTextFile {
    private AtomicTextFile() { }

    public static void write(File target, String text) throws IOException {
        File parent = target.getAbsoluteFile().getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create " + parent);
        File temporary = new File(parent, target.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(text.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }
        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    public static String read(File source) throws IOException {
        return new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8);
    }
}
