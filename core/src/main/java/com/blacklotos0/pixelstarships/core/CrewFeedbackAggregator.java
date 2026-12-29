package com.blacklotos0.pixelstarships.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pure aggregation of saved battle outcomes for a ruleset and ship profile. */
public final class CrewFeedbackAggregator {
    private CrewFeedbackAggregator() { }

    public static final class BattleRecord {
        public final String rulesKey;
        public final String profile;
        public final String crew;
        public final boolean won;
        public final int rating;

        public BattleRecord(String rulesKey, String profile, String crew, boolean won, int rating) {
            this.rulesKey = rulesKey == null ? "" : rulesKey;
            this.profile = profile == null ? "" : profile;
            this.crew = crew == null ? "" : crew;
            this.won = won;
            this.rating = Math.max(1, Math.min(5, rating));
        }
    }

    public static Map<String, CrewFeedback> aggregate(List<BattleRecord> records,
                                                       String activeRulesKey,
                                                       String activeProfile) {
        if (records == null || records.isEmpty()) return Collections.emptyMap();
        Map<String, int[]> totals = new HashMap<>();
        String rules = activeRulesKey == null ? "" : activeRulesKey;
        String profile = activeProfile == null ? "" : activeProfile;
        for (BattleRecord record : records) {
            if (record == null || !rules.equals(record.rulesKey)
                    || !BattleHistoryProfileMatcher.belongsToProfile(record.profile, profile)
                    || record.crew.trim().isEmpty()) continue;
            String key;
            try { key = crewKey(record.crew); }
            catch (IllegalArgumentException invalidCrew) { continue; }
            int[] values = totals.computeIfAbsent(key, ignored -> new int[3]);
            values[0]++;
            if (record.won) values[1]++;
            values[2] += record.rating;
        }
        Map<String, CrewFeedback> result = new HashMap<>();
        for (Map.Entry<String, int[]> entry : totals.entrySet()) {
            int[] values = entry.getValue();
            result.put(entry.getKey(), new CrewFeedback(values[0], values[1], values[2] / (double) values[0]));
        }
        return Collections.unmodifiableMap(result);
    }

    public static String crewKey(String playedCrew) {
        String[] names = playedCrew.trim().split("\\\\s*\\\\+\\\\s*", 2);
        if (names.length != 2 || names[0].trim().isEmpty() || names[1].trim().isEmpty()) {
            throw new IllegalArgumentException("Crew must be written as Name + Name.");
        }
        return BattleSimulator.crewKey(names[0], names[1]);
    }
}
