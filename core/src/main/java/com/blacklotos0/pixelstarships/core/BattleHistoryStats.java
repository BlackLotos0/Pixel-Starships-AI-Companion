package com.blacklotos0.pixelstarships.core;

import java.util.List;
import java.util.Locale;

/** Counts outcomes only for the exact ship profile and ordered AI script. */
public final class BattleHistoryStats {
    public Summary summarize(List<Record> records, String activeProfile, String scriptKey) {
        if (activeProfile == null || activeProfile.trim().isEmpty()) {
            throw new IllegalArgumentException("An active profile is required.");
        }
        if (scriptKey == null) throw new IllegalArgumentException("A script key is required.");

        int wins = 0;
        int losses = 0;
        int unscopedLegacyRecords = 0;
        String expectedProfile = normalizeProfile(activeProfile);
        for (Record record : records == null ? java.util.Collections.<Record>emptyList() : records) {
            if (record == null || !scriptKey.equals(record.getScriptKey())) continue;
            if (record.getProfile().isEmpty()) {
                unscopedLegacyRecords++;
                continue;
            }
            if (!expectedProfile.equals(normalizeProfile(record.getProfile()))) continue;
            if (record.isWon()) wins++;
            else losses++;
        }
        return new Summary(wins, losses, unscopedLegacyRecords);
    }

    private static String normalizeProfile(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    public static final class Record {
        private final String profile;
        private final String scriptKey;
        private final boolean won;

        public Record(String profile, String scriptKey, boolean won) {
            this.profile = profile == null ? "" : profile.trim();
            this.scriptKey = scriptKey == null ? "" : scriptKey;
            this.won = won;
        }
        public String getProfile() { return profile; }
        public String getScriptKey() { return scriptKey; }
        public boolean isWon() { return won; }
    }

    public static final class Summary {
        private final int wins;
        private final int losses;
        private final int unscopedLegacyRecords;

        Summary(int wins, int losses, int unscopedLegacyRecords) {
            this.wins = wins;
            this.losses = losses;
            this.unscopedLegacyRecords = unscopedLegacyRecords;
        }
        public int getWins() { return wins; }
        public int getLosses() { return losses; }
        public int getUnscopedLegacyRecords() { return unscopedLegacyRecords; }
        public int getScopedTotal() { return wins + losses; }
    }
}
