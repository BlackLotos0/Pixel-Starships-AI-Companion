package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Deterministic participant-level logistic model trained from saved battle outcomes. */
public final class CrewLearningModel {
    public static final double HALF_LIFE_DAYS = 30.0;
    public static final double L2_LAMBDA = 1.0;
    public static final int CALIBRATION_MIN_CONTEXT_BATTLES = 20;
    private static final int ITERATIONS = 500;
    private static final double LEARNING_RATE = 0.08;
    private final double intercept, slope;
    private final Map<String, Double> participantEffects;
    private final int contextualBattles;
    private final int calibrationCorrect;
    private final double brierScore;

    public static final class Record {
        public final String rulesKey, profile, crew;
        public final boolean won, hasContext, hasValidPrediction;
        public final long timestampMillis;
        public final double predicted;
        public final double baseProbability;
        public Record(String rulesKey, String profile, String crew, boolean won, long timestampMillis,
                      boolean hasContext, double predicted) {
            this(rulesKey, profile, crew, won, timestampMillis, hasContext, hasContext, predicted, predicted);
        }
        public Record(String rulesKey, String profile, String crew, boolean won, long timestampMillis,
                      boolean hasContext, double predicted, double baseProbability) {
            this(rulesKey, profile, crew, won, timestampMillis, hasContext, hasContext, predicted, baseProbability);
        }
        public Record(String rulesKey, String profile, String crew, boolean won, long timestampMillis,
                      boolean hasContext, boolean hasValidPrediction, double predicted, double baseProbability) {
            this.rulesKey = clean(rulesKey); this.profile = clean(profile); this.crew = clean(crew);
            this.won = won; this.timestampMillis = Math.max(0L, timestampMillis); this.hasContext = hasContext;
            this.hasValidPrediction = hasContext && hasValidPrediction;
            this.predicted = this.hasValidPrediction ? clampProbability(predicted) : 0.5;
            this.baseProbability = hasContext ? clampProbability(baseProbability) : 0.5;
        }
    }

    private static final class Sample {
        final String first, second; final boolean won, contextual, calibrationEligible; final double x, predicted, weight;
        Sample(String first, String second, boolean won, boolean contextual, boolean calibrationEligible, double x, double predicted, double weight) {
            this.first=first; this.second=second; this.won=won; this.contextual=contextual; this.calibrationEligible=calibrationEligible; this.x=x; this.predicted=predicted; this.weight=weight;
        }
    }

    private CrewLearningModel(double intercept, double slope, Map<String, Double> effects,
                              int contextualBattles, int calibrationCorrect, double brierScore) {
        this.intercept=intercept; this.slope=slope;
        this.participantEffects=Collections.unmodifiableMap(new HashMap<>(effects));
        this.contextualBattles=contextualBattles; this.calibrationCorrect=calibrationCorrect; this.brierScore=brierScore;
    }

    public static CrewLearningModel train(List<Record> records, String rulesKey, String profile, long nowMillis) {
        List<Sample> samples = new ArrayList<>(); int contextual = 0;
        String rules=clean(rulesKey), activeProfile=clean(profile);
        if (records != null) for (Record record : records) {
            if (record == null || !rules.equals(record.rulesKey)
                    || !BattleHistoryProfileMatcher.belongsToProfile(record.profile, activeProfile)) continue;
            String[] pair = splitPair(record.crew); if (pair == null) continue;
            boolean hasCtx = record.hasContext;
            boolean calibrationEligible = hasCtx && record.hasValidPrediction;
            if (calibrationEligible) contextual++;
            double x = hasCtx ? logit(record.baseProbability) : 0.0;
            samples.add(new Sample(pair[0], pair[1], record.won, hasCtx, calibrationEligible, x, record.predicted, decayWeight(record.timestampMillis, nowMillis)));
        }
        if (samples.isEmpty()) return new CrewLearningModel(0.0, 1.0, Collections.<String,Double>emptyMap(), 0, 0, Double.NaN);
        boolean trainCalibration = contextual >= CALIBRATION_MIN_CONTEXT_BATTLES;
        Map<String, Double> effects = new HashMap<>();
        for (Sample sample : samples) { effects.put(sample.first, 0.0); effects.put(sample.second, 0.0); }
        double a=0.0, b=1.0;
        double totalWeight=0.0; for (Sample sample : samples) totalWeight += sample.weight;
        totalWeight=Math.max(1e-9,totalWeight);
        for (int iteration=0; iteration<ITERATIONS; iteration++) {
            double gradA=0.0, gradB=0.0; Map<String,Double> gradS=new HashMap<>();
            for (Sample sample : samples) {
                double s1=effects.get(sample.first), s2=effects.get(sample.second);
                double z=(trainCalibration?a:0.0)+(trainCalibration?b:1.0)*sample.x+s1+s2;
                double error=(sigmoid(z)-(sample.won?1.0:0.0))*sample.weight;
                if (trainCalibration && sample.calibrationEligible) { gradA += error; gradB += error*sample.x; }
                gradS.put(sample.first, gradS.getOrDefault(sample.first, 0.0)+error);
                gradS.put(sample.second, gradS.getOrDefault(sample.second, 0.0)+error);
            }
            double scale=LEARNING_RATE/totalWeight;
            if (trainCalibration) { a -= scale*gradA; b -= scale*gradB; }
            for (Map.Entry<String,Double> entry : effects.entrySet()) {
                double gradient=gradS.get(entry.getKey()) + L2_LAMBDA*entry.getValue();
                entry.setValue(entry.getValue()-scale*gradient);
            }
        }
        int correct=0; double brier=0.0; int calibrated=0;
        if (contextual >= CALIBRATION_MIN_CONTEXT_BATTLES) for (Sample sample : samples) if (sample.calibrationEligible) {
            double prediction=clampProbability(sigmoid(a+b*sample.x+effects.get(sample.first)+effects.get(sample.second)));
            boolean predictedWin=sample.predicted >= 0.5;
            if (predictedWin == sample.won) correct++;
            double y=sample.won?1.0:0.0; brier += (sample.predicted-y)*(sample.predicted-y);
            calibrated++;
        }
        return new CrewLearningModel(a,b,effects,contextual,correct,calibrated==0?Double.NaN:brier/calibrated);
    }

    public double adjust(double modelProbability, String first, String second) {
        double x=logit(modelProbability);
        double z=intercept+slope*x+participantEffects.getOrDefault(keyName(first),0.0)+participantEffects.getOrDefault(keyName(second),0.0);
        return clampProbability(sigmoid(z));
    }
    public double getParticipantEffect(String name) { return participantEffects.getOrDefault(keyName(name),0.0); }
    public Map<String,Double> getParticipantEffects() { return participantEffects; }
    public int getContextualBattles() { return contextualBattles; }
    public boolean hasCalibrationQuality() { return contextualBattles >= CALIBRATION_MIN_CONTEXT_BATTLES; }
    public int getCalibrationCorrect() { return calibrationCorrect; }
    public double getBrierScore() { return brierScore; }
    public double getCalibrationAccuracy() { return contextualBattles == 0 ? Double.NaN : calibrationCorrect/(double)contextualBattles; }
    public double getIntercept() { return intercept; }
    public double getSlope() { return slope; }

    public static double decayWeight(long timestampMillis, long nowMillis) {
        if (timestampMillis <= 0 || nowMillis <= timestampMillis) return 1.0;
        double days=(nowMillis-timestampMillis)/86400000.0;
        return Math.pow(0.5, days/HALF_LIFE_DAYS);
    }
    private static String[] splitPair(String crew) {
        if (crew==null) return null; String[] names=crew.trim().split("\\s*\\+\\s*",2);
        if (names.length!=2 || names[0].trim().isEmpty() || names[1].trim().isEmpty() || names[0].trim().equalsIgnoreCase(names[1].trim())) return null;
        return new String[]{keyName(names[0]),keyName(names[1])};
    }
    private static double sigmoid(double x) { if (x>=0) { double e=Math.exp(-Math.min(x,40)); return 1.0/(1.0+e); } double e=Math.exp(Math.max(x,-40)); return e/(1.0+e); }
    private static double logit(double p) { p=clampProbability(p); return Math.log(p/(1.0-p)); }
    private static double clampProbability(double p) { if (!Double.isFinite(p)) return 0.5; return Math.max(1e-6,Math.min(1.0-1e-6,p)); }
    private static String clean(String value) { return value==null?"":value.trim(); }
    private static String keyName(String value) { return clean(value).toLowerCase(java.util.Locale.ROOT); }
}
