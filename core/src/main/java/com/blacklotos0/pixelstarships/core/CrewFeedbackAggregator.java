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
        public final long timestampMillis;

        public BattleRecord(String rulesKey, String profile, String crew, boolean won, int rating) {
            this(rulesKey, profile, crew, won, rating, 0L);
        }

        public BattleRecord(String rulesKey, String profile, String crew, boolean won,
                            int rating, long timestampMillis) {
            this.rulesKey = rulesKey == null ? "" : rulesKey;
            this.profile = profile == null ? "" : profile;
            this.crew = crew == null ? "" : crew;
            this.won = won;
            this.rating = Math.max(1, Math.min(5, rating));
            this.timestampMillis = Math.max(0L, timestampMillis);
        }
    }

    public static Map<String, CrewFeedback> aggregate(List<BattleRecord> records,
                                                       String activeRulesKey,
                                                       String activeProfile) {
        return aggregate(records, activeRulesKey, activeProfile, Long.MIN_VALUE, 0L);
    }

    public static Map<String, CrewFeedback> aggregate(List<BattleRecord> records,
                                                       String activeRulesKey,
                                                       String activeProfile,
                                                       long learningResetTimestamp) {
        return aggregate(records, activeRulesKey, activeProfile, learningResetTimestamp, 0L);
    }

    public static Map<String, CrewFeedback> aggregate(List<BattleRecord> records,
                                                       String activeRulesKey,
                                                       String activeProfile,
                                                       long learningResetTimestamp, long nowMillis) {
        if (records == null || records.isEmpty()) return Collections.emptyMap();
        Map<String, double[]> totals = new HashMap<>();
        String rules = activeRulesKey == null ? "" : activeRulesKey;
        String profile = activeProfile == null ? "" : activeProfile;
        for (BattleRecord record : records) {
            if (record == null || isBeforeLearningReset(record.timestampMillis, learningResetTimestamp)
                    || !rules.equals(record.rulesKey)
                    || !BattleHistoryProfileMatcher.belongsToProfile(record.profile, profile)
                    || record.crew.trim().isEmpty()) continue;
            String key;
            try { key = crewKey(record.crew); }
            catch (IllegalArgumentException invalidCrew) { continue; }
            double[] values = totals.computeIfAbsent(key, ignored -> new double[5]);
            values[0]++;
            if (record.won) values[1]++;
            values[2] += record.rating;
            double weight = CrewLearningModel.decayWeight(record.timestampMillis, nowMillis);
            values[3] += weight;
            if (record.won) values[4] += weight;
        }
        Map<String, CrewFeedback> result = new HashMap<>();
        for (Map.Entry<String, double[]> entry : totals.entrySet()) {
            double[] values = entry.getValue();
            result.put(entry.getKey(), new CrewFeedback((int) values[0], (int) values[1], values[2] / values[0], values[3], values[4]));
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * Aggregates outcomes for each named participant. These are outcomes of battles
     * in which the member participated, not a causal estimate of that member's impact.
     */
    public static Map<String, CrewMemberFeedback> aggregateByMember(List<BattleRecord> records,
                                                                    String activeRulesKey,
                                                                    String activeProfile) {
        return aggregateByMember(records, activeRulesKey, activeProfile, Long.MIN_VALUE, 0L);
    }

    public static Map<String, CrewMemberFeedback> aggregateByMember(List<BattleRecord> records,
                                                                    String activeRulesKey,
                                                                    String activeProfile,
                                                                    long learningResetTimestamp) {
        return aggregateByMember(records, activeRulesKey, activeProfile, learningResetTimestamp, 0L);
    }

    public static Map<String, CrewMemberFeedback> aggregateByMember(List<BattleRecord> records,
                                                                    String activeRulesKey,
                                                                    String activeProfile,
                                                                    long learningResetTimestamp, long nowMillis) {
        if (records == null || records.isEmpty()) return Collections.emptyMap();
        Map<String, double[]> totals = new HashMap<>();
        String rules = activeRulesKey == null ? "" : activeRulesKey;
        String profile = activeProfile == null ? "" : activeProfile;
        for (BattleRecord record : records) {
            if (record == null || isBeforeLearningReset(record.timestampMillis, learningResetTimestamp)
                    || !rules.equals(record.rulesKey)
                    || !BattleHistoryProfileMatcher.belongsToProfile(record.profile, profile)) continue;
            String[] names = splitMembers(record.crew);
            if (names == null) continue;
            for (String name : names) {
                double[] values = totals.computeIfAbsent(name, ignored -> new double[5]);
                values[0]++;
                if (record.won) values[1]++;
                values[2] += record.rating;
                double weight = CrewLearningModel.decayWeight(record.timestampMillis, nowMillis);
                values[3] += weight;
                if (record.won) values[4] += weight;
            }
        }
        Map<String, CrewMemberFeedback> result = new HashMap<>();
        for (Map.Entry<String, double[]> entry : totals.entrySet()) {
            double[] values = entry.getValue();
            result.put(entry.getKey(), new CrewMemberFeedback((int) values[0], (int) values[1],
                    values[2] / values[0]));
        }
        return Collections.unmodifiableMap(result);
    }

    private static boolean isBeforeLearningReset(long timestampMillis, long resetTimestamp) {
        if (resetTimestamp == Long.MIN_VALUE) return false;
        if (timestampMillis == 0L) return resetTimestamp > 0L;
        return timestampMillis <= resetTimestamp;
    }

    private static String[] splitMembers(String crew) {
        if (crew == null || crew.trim().isEmpty()) return null;
        String[] names = crew.trim().split("\\s*\\+\\s*", 2);
        if (names.length != 2 || names[0].trim().isEmpty() || names[1].trim().isEmpty()) return null;
        String first = names[0].trim();
        String second = names[1].trim();
        if (first.equalsIgnoreCase(second)) return null;
        return new String[]{first, second};
    }

    public static String crewKey(String playedCrew) {
        String[] names = playedCrew.trim().split("\\s*\\+\\s*", 2);
        if (names.length != 2 || names[0].trim().isEmpty() || names[1].trim().isEmpty()) {
            throw new IllegalArgumentException("Crew must be written as Name + Name.");
        }
        return BattleSimulator.crewKey(names[0], names[1]);
    }
}
