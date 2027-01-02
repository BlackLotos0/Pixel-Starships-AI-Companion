package com.blacklotos0.pixelstarships.core;

import java.util.*;

/**
 * Local, append-only research journal. Everything is explicitly entered by its
 * author; a reported result is not proof of game semantics. This model has no
 * network, persistence, optimizer, or catalogue mutation side effects.
 */
public final class ResearchLab {
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_STEPS = 50;
    public static final int MAX_TEXT = 8192;
    public static final int MAX_REVISIONS = 10000;
    public enum SourceKind { USER_OBSERVATION, SCREENSHOT, REPLAY, EXTERNAL_REPORT, SIMULATION, OTHER }
    public enum Confidence { LOW, MEDIUM, HIGH, UNKNOWN }
    public enum Result { SUPPORTS, CONTRADICTS, INCONCLUSIVE }

    public static final class Step {
        public final String condition, action, testState, expectedObservation;
        public Step(String condition, String action, String testState, String expectedObservation) {
            this.condition = required(condition, "condition");
            this.action = required(action, "action");
            this.testState = required(testState, "test state");
            this.expectedObservation = required(expectedObservation, "expected observation");
        }
    }

    public static final class Experiment {
        public final String id, profile, scriptVersion, hypothesis, context;
        public final int revision;
        public final long timestampMillis;
        public final List<Step> plan;

        public Experiment(String id, int revision, long timestampMillis, String profile,
                          String scriptVersion, String hypothesis, String context, List<Step> plan) {
            this.id = required(id, "experiment ID");
            this.revision = positiveRevision(revision);
            this.timestampMillis = positiveTimestamp(timestampMillis);
            this.profile = required(profile, "profile");
            this.scriptVersion = required(scriptVersion, "exact script version");
            this.hypothesis = required(hypothesis, "hypothesis");
            this.context = required(context, "experimental context");
            if (plan == null || plan.isEmpty() || plan.size() > MAX_STEPS)
                throw new IllegalArgumentException("Plan must contain 1–" + MAX_STEPS + " steps");
            List<Step> copy = new ArrayList<>(plan);
            for (Step step : copy) Objects.requireNonNull(step, "step");
            this.plan = Collections.unmodifiableList(copy);
        }
    }

    public static final class Observation {
        public final String id, experimentId, observedResult, sourceReference;
        public final int revision, experimentRevision;
        public final long timestampMillis;
        public final SourceKind source;
        public final Confidence confidence;
        public final Result result;

        /** Source and interpretation are expressly supplied, not inferred. */
        public Observation(String id, int revision, long timestampMillis, String experimentId,
                           int experimentRevision, String observedResult, SourceKind source,
                           String sourceReference, Confidence confidence, Result result) {
            this.id = required(id, "observation ID");
            this.revision = positiveRevision(revision);
            this.timestampMillis = positiveTimestamp(timestampMillis);
            this.experimentId = required(experimentId, "experiment ID");
            this.experimentRevision = positiveRevision(experimentRevision);
            this.observedResult = required(observedResult, "observed result");
            this.source = Objects.requireNonNull(source, "source");
            this.sourceReference = required(sourceReference, "source reference");
            this.confidence = Objects.requireNonNull(confidence, "confidence");
            this.result = Objects.requireNonNull(result, "explicit interpretation");
        }
        public boolean isDirectObservation() {
            return source == SourceKind.USER_OBSERVATION || source == SourceKind.SCREENSHOT || source == SourceKind.REPLAY;
        }
    }

    public static final class Summary {
        public final int evidenceCount, directCount, directSupports, directContradicts, directInconclusive;
        public final int simulationCount, externalCount, otherCount, supersededCount;
        public final boolean conflictingDirectObservations, conflictingReportedInterpretations;
        private Summary(int evidenceCount, int directCount, int directSupports, int directContradicts,
                        int directInconclusive, int simulationCount, int externalCount,
                        int otherCount, int supersededCount, boolean conflict) {
            this.evidenceCount = evidenceCount; this.directCount = directCount;
            this.directSupports = directSupports; this.directContradicts = directContradicts;
            this.directInconclusive = directInconclusive; this.simulationCount = simulationCount;
            this.externalCount = externalCount; this.otherCount = otherCount; this.supersededCount = supersededCount;
            conflictingDirectObservations = directSupports > 0 && directContradicts > 0;
            conflictingReportedInterpretations = conflict;
        }
    }

    /** Immutable snapshots. Serialize the full revision lists, never only the latest version. */
    public static final class Journal {
        public final List<Experiment> experiments;
        public final List<Observation> observations;
        private final Map<String, Experiment> latestPlans;
        private final Map<String, Map<Integer, Experiment>> planVersions;
        private final Map<String, Observation> latestObservations;

        public Journal() { this(Collections.emptyList(), Collections.emptyList()); }
        public Journal(List<Experiment> experiments, List<Observation> observations) {
            Objects.requireNonNull(experiments, "experiments");
            Objects.requireNonNull(observations, "observations");
            if ((long)experiments.size() + observations.size() > MAX_REVISIONS)
                throw new IllegalArgumentException("Journal revision limit exceeded");
            this.experiments = Collections.unmodifiableList(new ArrayList<>(experiments));
            this.observations = Collections.unmodifiableList(new ArrayList<>(observations));
            latestPlans = new LinkedHashMap<>();
            planVersions = new HashMap<>();
            latestObservations = new LinkedHashMap<>();
            for (Experiment e : this.experiments) {
                Objects.requireNonNull(e, "experiment");
                Experiment previous = latestPlans.get(e.id);
                checkRevision(previous == null ? 0 : previous.revision,
                        previous == null ? 0L : previous.timestampMillis, e.revision, e.timestampMillis);
                if (previous != null && (!previous.profile.equals(e.profile) || !previous.scriptVersion.equals(e.scriptVersion)))
                    throw new IllegalArgumentException("Experiment revision cannot switch profile/script; create a separate experiment");
                latestPlans.put(e.id, e);
                planVersions.computeIfAbsent(e.id, ignored -> new HashMap<>()).put(e.revision, e);
            }
            for (Observation o : this.observations) {
                Objects.requireNonNull(o, "observation");
                Experiment target = experiment(o.experimentId, o.experimentRevision);
                if (target == null || o.timestampMillis <= target.timestampMillis)
                    throw new IllegalArgumentException("Observation must reference an earlier exact plan revision");
                Observation previous = latestObservations.get(o.id);
                checkRevision(previous == null ? 0 : previous.revision,
                        previous == null ? 0L : previous.timestampMillis, o.revision, o.timestampMillis);
                if (previous != null && (!previous.experimentId.equals(o.experimentId)
                        || previous.experimentRevision != o.experimentRevision))
                    throw new IllegalArgumentException("Observation revision cannot move evidence to another plan");
                latestObservations.put(o.id, o);
            }
        }

        public Experiment latestExperiment(String id) { return latestPlans.get(id); }
        public Experiment experiment(String id, int revision) {
            Map<Integer, Experiment> versions = planVersions.get(id);
            return versions == null ? null : versions.get(revision);
        }
        public Observation latestObservation(String id) { return latestObservations.get(id); }

        public Journal appendExperiment(Experiment experiment) {
            List<Experiment> next = new ArrayList<>(experiments); next.add(experiment);
            return new Journal(next, observations);
        }

        public Journal appendObservation(Observation observation) {
            List<Observation> next = new ArrayList<>(observations); next.add(observation);
            return new Journal(experiments, next);
        }

        /** Latest observation revisions only, restricted to the specified immutable plan revision. */
        public Summary summarize(String experimentId, int experimentRevision) {
            if (experiment(experimentId, experimentRevision) == null)
                throw new IllegalArgumentException("Unknown experiment revision");
            int count = 0, direct = 0, supports = 0, contradicts = 0, inconclusive = 0;
            int simulation = 0, external = 0, other = 0, superseded = 0;
            boolean anySupport = false, anyContradict = false;
            for (Observation o : observations) if (o.experimentId.equals(experimentId)
                    && o.experimentRevision == experimentRevision && latestObservations.get(o.id) != o) superseded++;
            for (Observation o : latestObservations.values()) {
                if (!o.experimentId.equals(experimentId) || o.experimentRevision != experimentRevision) continue;
                count++;
                anySupport |= o.result == Result.SUPPORTS;
                anyContradict |= o.result == Result.CONTRADICTS;
                if (o.isDirectObservation()) {
                    direct++;
                    if (o.result == Result.SUPPORTS) supports++;
                    else if (o.result == Result.CONTRADICTS) contradicts++;
                    else inconclusive++;
                } else if (o.source == SourceKind.SIMULATION) simulation++;
                else if (o.source == SourceKind.EXTERNAL_REPORT) external++;
                else other++;
            }
            return new Summary(count, direct, supports, contradicts, inconclusive, simulation,
                    external, other, superseded, anySupport && anyContradict);
        }
    }

    public static String newId() { return UUID.randomUUID().toString(); }
    private ResearchLab() {}
    private static int positiveRevision(int revision) {
        if (revision < 1) throw new IllegalArgumentException("Revision must be positive");
        return revision;
    }
    private static long positiveTimestamp(long timestamp) {
        if (timestamp <= 0L) throw new IllegalArgumentException("Timestamp must be positive");
        return timestamp;
    }
    private static String required(String value, String label) {
        if (value == null || value.trim().isEmpty() || value.length() > MAX_TEXT)
            throw new IllegalArgumentException("Required bounded " + label);
        return value;
    }
    private static void checkRevision(int previousRevision, long previousTimestamp, int revision, long timestamp) {
        if ((long)revision != (long)previousRevision + 1 || timestamp <= previousTimestamp)
            throw new IllegalArgumentException("Revisions must be contiguous and strictly timestamp ordered");
    }
}
