package com.blacklotos0.pixelstarships.core;

import java.io.File;
import java.nio.file.Files;

public final class RecoverySelfTest {
    private static final class FakeStore implements RestoreTransaction.Store {
        String state = "old";
        int failures;
        @Override public String snapshot() { return state; }
        @Override public void apply(String next) {
            state = "partial";
            if (failures-- > 0) throw new IllegalStateException("injected");
            state = next;
        }
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("recovery").toFile();
        File journal = new File(root, "journal");
        FakeStore store = new FakeStore();
        RestoreTransaction transaction = new RestoreTransaction(journal, store);
        transaction.replace("new");
        check(store.state.equals("new") && !journal.exists(), "success");
        store.failures = 1;
        expectFailure(() -> transaction.replace("other"));
        check(store.state.equals("new") && !journal.exists(), "rollback");
        store.failures = 2;
        expectFailure(() -> transaction.replace("other"));
        check(journal.exists(), "journal kept");
        check(new RestoreTransaction(journal, store).recover() && store.state.equals("new"), "next start");
        CrashLog log = new CrashLog(new File(root, "crash"));
        Throwable error = new RuntimeException("secret-token", new IllegalStateException("private"));
        log.record(error, 1000, false);
        check(log.startupCrashes() == 0, "runtime crash not counted");
        log.record(error, 1001, true);
        check(!log.needsSafeMode(), "one startup crash");
        log.record(error, 1002, true);
        check(log.needsSafeMode(), "safe mode");
        check(!log.latestReport().contains("secret") && !log.latestReport().contains("private"), "no messages");
        check(log.latestReport().contains("Caused by: java.lang.IllegalStateException"), "cause");
        for (int i = 0; i < 10; i++) log.record(error, 2000 + i, false);
        check(new File(root, "crash").list((d, n) -> n.startsWith("crash-")).length == 5, "rotation");
        log.markStartupSucceeded();
        check(!log.needsSafeMode(), "reset");
        System.out.println("RecoverySelfTest passed");
    }
    private interface Action { void run() throws Exception; }
    private static void expectFailure(Action action) {
        try { action.run(); } catch (Exception expected) { return; }
        throw new AssertionError("expected failure");
    }
    private static void check(boolean condition, String name) { if (!condition) throw new AssertionError(name); }
}
