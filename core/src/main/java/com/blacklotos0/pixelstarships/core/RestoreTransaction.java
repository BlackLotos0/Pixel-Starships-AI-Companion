package com.blacklotos0.pixelstarships.core;

import java.io.File;
import java.io.IOException;

/** Replaces the whole stored state with rollback on failure or after process death. */
public final class RestoreTransaction {
    public interface Store {
        String snapshot() throws Exception;
        void apply(String state) throws Exception;
    }

    private final File journal;
    private final Store store;

    public RestoreTransaction(File journal, Store store) { this.journal = journal; this.store = store; }

    public void replace(String newState) throws Exception {
        recover();
        AtomicTextFile.write(journal, store.snapshot());
        try {
            store.apply(newState);
            commit();
        } catch (Exception failure) {
            try { recover(); }
            catch (Exception rollbackFailure) { failure.addSuppressed(rollbackFailure); }
            throw failure;
        }
    }

    /** Returns true when an unfinished restore was rolled back. */
    public boolean recover() throws Exception {
        if (!journal.exists()) return false;
        store.apply(AtomicTextFile.read(journal));
        commit();
        return true;
    }

    private void commit() throws IOException {
        if (!journal.delete()) throw new IOException("Cannot delete restore journal");
    }
}
