package com.blacklotos0.pixelstarships.core;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

/** Local crash reports without exception messages, plus a counter of crashes during startup. */
public final class CrashLog {
    private static final int MAX_REPORTS = 5;
    private static final int MAX_FRAMES = 40;
    private static final int MAX_CAUSES = 5;
    private static final int SAFE_MODE_THRESHOLD = 2;
    private final File directory;

    public CrashLog(File directory) { this.directory = directory; }

    public static String format(Throwable error) {
        StringBuilder report = new StringBuilder();
        Throwable current = error;
        for (int depth = 0; current != null && depth < MAX_CAUSES; depth++, current = current.getCause()) {
            report.append(depth == 0 ? "" : "Caused by: ").append(current.getClass().getName()).append('\n');
            StackTraceElement[] frames = current.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, MAX_FRAMES); i++) report.append("  at ").append(frames[i]).append('\n');
        }
        return report.toString();
    }

    public void record(Throwable error, long now, boolean duringStartup) throws IOException {
        if (duringStartup) AtomicTextFile.write(counter(), Integer.toString(startupCrashes() + 1));
        AtomicTextFile.write(new File(directory, "crash-" + now + ".txt"), format(error));
        File[] reports = reports();
        for (int i = 0; i < reports.length - MAX_REPORTS; i++) reports[i].delete();
    }

    public int startupCrashes() {
        try { return Integer.parseInt(AtomicTextFile.read(counter()).trim()); }
        catch (IOException | NumberFormatException missingOrDamaged) { return 0; }
    }

    public boolean needsSafeMode() { return startupCrashes() >= SAFE_MODE_THRESHOLD; }
    public void markStartupSucceeded() { counter().delete(); }

    public String latestReport() {
        File[] reports = reports();
        if (reports.length == 0) return "";
        try { return AtomicTextFile.read(reports[reports.length - 1]); }
        catch (IOException unreadable) { return ""; }
    }

    private File counter() { return new File(directory, "startup-crashes"); }

    private File[] reports() {
        File[] files = directory.listFiles((dir, name) -> name.startsWith("crash-") && name.endsWith(".txt"));
        if (files == null) return new File[0];
        Arrays.sort(files);
        return files;
    }
}
