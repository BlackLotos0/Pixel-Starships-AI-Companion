package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Counts outcomes for an exact ship profile and ordered AI script, optionally filtered by crew pair. */
public final class BattleHistoryStats {
    public Summary summarize(List<Record> records, String activeProfile, String scriptKey,
                             List<String> selectedCrewIds) {
        if (activeProfile == null || activeProfile.trim().isEmpty()) {
            throw new IllegalArgumentException("An active profile is required.");
        }
        if (scriptKey == null) throw new IllegalArgumentException("A script key is required.");

        String expectedProfile = normalizeProfile(activeProfile);
        String selectedPair = canonicalPair(selectedCrewIds);
        boolean filterByCrew = selectedPair != null;
        int wins = 0;
        int losses = 0;
        int unscopedLegacyRecords = 0;
        int unscopedCrewRecords = 0;
        int invalidOutcomeRecords = 0;
        Set<String> crewPairs = new HashSet<>();

        List<Record> safeRecords = records == null ? Collections.emptyList() : records;
        for (Record record : safeRecords) {
            if (record == null || !scriptKey.equals(record.getScriptKey())) continue;
            if (record.getProfile().isEmpty()) {
                unscopedLegacyRecords++;
                continue;
            }
            if (!expectedProfile.equals(normalizeProfile(record.getProfile()))) continue;

            String pair = canonicalPair(record.getCrewIds());
            if (pair == null) {
                unscopedCrewRecords++;
                continue;
            }
            crewPairs.add(pair);
            if (filterByCrew && !selectedPair.equals(pair)) continue;
            if (!record.hasOutcome()) {
                invalidOutcomeRecords++;
                continue;
            }
            if (record.isWon()) wins++;
            else losses++;
        }
        return new Summary(wins, losses, unscopedLegacyRecords, unscopedCrewRecords,
                invalidOutcomeRecords, crewPairs.size(), filterByCrew);
    }

    private static String canonicalPair(List<String> ids) {
        if (ids == null || ids.size() != 2) return null;
        List<String> normalized = new ArrayList<>(2);
        for (String id : ids) {
            if (id == null || id.trim().isEmpty()) return null;
            normalized.add(id.trim());
        }
        if (normalized.get(0).equals(normalized.get(1))) return null;
        Collections.sort(normalized);
        return normalized.get(0) + "|" + normalized.get(1);
    }

    private static String normalizeProfile(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    public static final class Record {
        private final String profile;
        private final String scriptKey;
        private final List<String> crewIds;
        private final Boolean won;

        public Record(String profile, String scriptKey, List<String> crewIds, Boolean won) {
            this.profile = profile == null ? "" : profile.trim();
            this.scriptKey = scriptKey == null ? "" : scriptKey;
            this.crewIds = crewIds == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(crewIds));
            this.won = won;
        }
        public String getProfile() { return profile; }
        public String getScriptKey() { return scriptKey; }
        public List<String> getCrewIds() { return crewIds; }
        public boolean hasOutcome() { return won != null; }
        public boolean isWon() { return Boolean.TRUE.equals(won); }
    }

    public static final class Summary {
        private final int wins;
        private final int losses;
        private final int unscopedLegacyRecords;
        private final int unscopedCrewRecords;
        private final int invalidOutcomeRecords;
        private final int distinctCrewPairCount;
        private final boolean filteredByCrewPair;

        Summary(int wins, int losses, int unscopedLegacyRecords, int unscopedCrewRecords,
                int invalidOutcomeRecords, int distinctCrewPairCount, boolean filteredByCrewPair) {
            this.wins = wins;
            this.losses = losses;
            this.unscopedLegacyRecords = unscopedLegacyRecords;
            this.unscopedCrewRecords = unscopedCrewRecords;
            this.invalidOutcomeRecords = invalidOutcomeRecords;
            this.distinctCrewPairCount = distinctCrewPairCount;
            this.filteredByCrewPair = filteredByCrewPair;
        }
        public int getWins() { return wins; }
        public int getLosses() { return losses; }
        public int getUnscopedLegacyRecords() { return unscopedLegacyRecords; }
        public int getUnscopedCrewRecords() { return unscopedCrewRecords; }
        public int getInvalidOutcomeRecords() { return invalidOutcomeRecords; }
        public int getDistinctCrewPairCount() { return distinctCrewPairCount; }
        public boolean isFilteredByCrewPair() { return filteredByCrewPair; }
        public int getScopedTotal() { return wins + losses; }
    }
}
