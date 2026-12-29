package com.blacklotos0.pixelstarships;

import android.app.Application;

import com.blacklotos0.pixelstarships.core.CrashLog;

import java.io.File;

/** Installs the crash recorder before any activity code runs. */
public final class CompanionApplication extends Application {
    private volatile boolean startupComplete;
    private CrashLog crashLog;

    @Override
    public void onCreate() {
        super.onCreate();
        crashLog = new CrashLog(new File(getNoBackupFilesDir(), "crash"));
        Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                crashLog.record(error, System.currentTimeMillis(), !startupComplete);
            } catch (Throwable ignored) {
                // Reporting must never hide the original crash.
            } finally {
                if (system != null) system.uncaughtException(thread, error);
            }
        });
    }

    CrashLog crashLog() { return crashLog; }

    void markStartupComplete() {
        startupComplete = true;
        crashLog.markStartupSucceeded();
    }
}
