package com.blacklotos0.pixelstarships.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Local prospective forecast evaluation only. A confirmed battle outcome is
 * evidence about the recorded prediction and context, not about individual
 * commands, game compatibility, or why the battle was won/lost.
 */
public final class ConfirmedBattleEvidence {
    public static final String PREDICTION_ORIGIN = "pre_battle_user_snapshot";
    private ConfirmedBattleEvidence() {}

    /** Opaque, exact, versioned identities supplied by the caller. No fuzzy matching. */
    public static final class Context {
        public final String profile, scriptVersion, crewPairKey, battleContextKey, modelVersion;

        public Context(String profile, String scriptVersion, String crewPairKey,
                       String battleContextKey, String modelVersion) {
            this.profile = required(profile, "profile");
            this.scriptVersion = required(scriptVersion, "script version");
            this.crewPairKey = required(crewPairKey, "crew pair");
            this.battleContextKey = required(battleContextKey, "battle context");
            this.modelVersion = required(modelVersion, "model version");
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Context)) return false;
            Context c = (Context) other;
            return profile.equals(c.profile) && scriptVersion.equals(c.scriptVersion)
                    && crewPairKey.equals(c.crewPairKey) && battleContextKey.equals(c.battleContextKey)
                    && modelVersion.equals(c.modelVersion);
        }
        @Override public int hashCode() {
            return Objects.hash(profile, scriptVersion, crewPairKey, battleContextKey, modelVersion);
        }
    }

    public static final class Prediction {
        public final String id, origin;
        public final Context context;
        public final double probability;
        public final long timestampMillis;

        private Prediction(String id, Context context, double probability, long timestampMillis, String origin) {
            this.id = required(id, "prediction ID");
            this.context = Objects.requireNonNull(context, "context");
            if (!PREDICTION_ORIGIN.equals(origin)) throw new IllegalArgumentException("Prospective provenance required");
            if (!Double.isFinite(probability) || probability < 0.0 || probability > 1.0)
                throw new IllegalArgumentException("Probability must be finite and in [0,1]");
            if (timestampMillis <= 0) throw new IllegalArgumentException("Prediction timestamp must be positive");
            this.probability = probability;
            this.timestampMillis = timestampMillis;
            this.origin = origin;
        }

        private boolean sameAs(Prediction other) {
            return id.equals(other.id) && context.equals(other.context)
                    && Double.compare(probability, other.probability) == 0
                    && timestampMillis == other.timestampMillis && origin.equals(other.origin);
        }
    }

    public static final class Evidence {
        public final Prediction prediction;
        public final Context context;
        public final boolean won;
        public final long outcomeTimestampMillis;

        private Evidence(Prediction prediction, Context context, boolean won, long outcomeTimestampMillis) {
            this.prediction = prediction;
            this.context = context;
            this.won = won;
            this.outcomeTimestampMillis = outcomeTimestampMillis;
        }

        private boolean sameAs(Evidence other) {
            return prediction.sameAs(other.prediction) && context.equals(other.context)
                    && won == other.won && outcomeTimestampMillis == other.outcomeTimestampMillis;
        }
    }

    /** Call only when a user deliberately freezes a forecast before recording the outcome. */
    public static Prediction capture(Context context, double probability, long timestampMillis) {
        return new Prediction(UUID.randomUUID().toString(), context, probability,
                timestampMillis, PREDICTION_ORIGIN);
    }

    /** Restore the originally persisted forecast without changing ID, time or provenance. */
    public static Prediction restorePrediction(String id, Context context, double probability,
                                               long timestampMillis, String origin) {
        return new Prediction(id, context, probability, timestampMillis, origin);
    }

    /**
     * Only an explicit Boolean qualifies; missing/string/numeric outcomes are not inferred.
     * This validates the record's internal consistency, not independent evidence of a real-world event.
     */
    public static Evidence confirm(Prediction prediction, Context actualContext,
                                   Object won, long outcomeTimestampMillis) {
        if (prediction == null) throw new IllegalArgumentException("No frozen forecast");
        if (!(won instanceof Boolean)) throw new IllegalArgumentException("Explicit Boolean outcome required");
        if (!prediction.context.equals(actualContext)) throw new IllegalArgumentException("Battle context mismatch");
        if (outcomeTimestampMillis <= prediction.timestampMillis)
            throw new IllegalArgumentException("Outcome must be recorded strictly after the forecast");
        return new Evidence(prediction, actualContext, (Boolean) won, outcomeTimestampMillis);
    }

    public static final class Summary {
        public final int admitted, rejected, duplicates, conflictingIds, abstentions, correct, decisive;
        /** NaN if there are no admitted samples. */
        public final double brierScore;
        /** NaN if there are no decisive samples; p=0.5 is an abstention. */
        public final double accuracy;

        private Summary(int admitted, int rejected, int duplicates, int conflictingIds,
                        int abstentions, int correct, int decisive, double brierScore) {
            this.admitted = admitted;
            this.rejected = rejected;
            this.duplicates = duplicates;
            this.conflictingIds = conflictingIds;
            this.abstentions = abstentions;
            this.correct = correct;
            this.decisive = decisive;
            this.brierScore = brierScore;
            this.accuracy = decisive == 0 ? Double.NaN : correct / (double) decisive;
        }
    }

    /** All supplied contexts pooled, descriptive only; never a compatibility result. */
    public static Summary evaluate(Collection<Evidence> records) {
        return evaluateInternal(records, null);
    }

    /** Strict exact-context evaluation. No implicit default profile/version/crew. */
    public static Summary evaluate(Collection<Evidence> records, Context scope) {
        return evaluateInternal(records, Objects.requireNonNull(scope, "scope"));
    }

    private static Summary evaluateInternal(Collection<Evidence> records, Context scope) {
        Map<String, Group> byId = new HashMap<>();
        int rejected = 0, duplicates = 0, conflictingIds = 0;
        if (records != null) for (Evidence record : records) {
            if (record == null) { rejected++; continue; }
            String id = record.prediction.id;
            Group group = byId.get(id);
            if (group == null) byId.put(id, new Group(record));
            else {
                group.count++;
                if (!group.first.sameAs(record)) group.conflict = true;
            }
        }
        int admitted = 0, correct = 0, decisive = 0, abstentions = 0;
        double squaredError = 0;
        // Deterministic aggregation independent of HashMap traversal.
        java.util.List<String> ids = new java.util.ArrayList<>(byId.keySet());
        java.util.Collections.sort(ids);
        for (String id : ids) {
            Group group = byId.get(id);
            if (group.conflict) {
                conflictingIds++;
                rejected += group.count;
                continue;
            }
            Evidence record = group.first;
            if (scope != null && !scope.equals(record.context)) { rejected += group.count; continue; }
            duplicates += group.count - 1;
            double p = record.prediction.probability;
            double error = p - (record.won ? 1.0 : 0.0);
            squaredError += error * error;
            admitted++;
            if (p == 0.5) abstentions++;
            else {
                decisive++;
                if ((p > 0.5) == record.won) correct++;
            }
        }
        return new Summary(admitted, rejected, duplicates, conflictingIds, abstentions,
                correct, decisive, admitted == 0 ? Double.NaN : squaredError / admitted);
    }

    private static final class Group {
        final Evidence first;
        int count = 1;
        boolean conflict;
        Group(Evidence first) { this.first = first; }
    }

    private static String required(String value, String field) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(field + " required");
        return value;
    }
}
