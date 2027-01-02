package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class BattleSimulator {
    private static final int MAX_CANDIDATES = 12;
    private static final int TRIAL_BATCH = 250;
    private static final int MAX_TRIALS = 2000;
    private static final double TARGET_HALF_WIDTH = 0.02;
    private static final int MAX_TURNS = 30;

    public List<SimulationResult> compareCrew(
            List<CrewCandidate> candidates,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense
    ) {
        return compareCrew(candidates, attack, defense, enemyAttack, enemyDefense, new HashMap<>());
    }

    public List<SimulationResult> compareCrew(
            List<CrewCandidate> candidates, int attack, int defense, int enemyAttack, int enemyDefense,
            Map<String, CrewFeedback> feedbackByCrew
    ) {
        return compareCrew(candidates, attack, defense, enemyAttack, enemyDefense, feedbackByCrew,
                CrewLearningModel.train(Collections.<CrewLearningModel.Record>emptyList(), "", "", 0L));
    }

    public List<SimulationResult> compareCrew(
            List<CrewCandidate> candidates,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense,
            Map<String, CrewFeedback> feedbackByCrew,
            CrewLearningModel learningModel
    ) {
        validateRating("attack", attack);
        validateRating("defense", defense);
        validateRating("enemy attack", enemyAttack);
        validateRating("enemy defense", enemyDefense);
        if (feedbackByCrew == null) feedbackByCrew = Collections.emptyMap();
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalArgumentException("Add at least one crew candidate.");
        }
        if (candidates.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("Compare at most " + MAX_CANDIDATES + " candidates at a time.");
        }

        List<SimulationResult> results = new ArrayList<>();
        long scenarioSeed = scenarioSeed(attack, defense, enemyAttack, enemyDefense);
        Map<Integer,TrialResult> baseByRatingSum = new HashMap<>();
        for (int first = 0; first < candidates.size(); first++) {
            for (int second = first + 1; second < candidates.size(); second++) {
                CrewCandidate left = candidates.get(first);
                CrewCandidate right = candidates.get(second);
                String label = left.getName() + " + " + right.getName();
                String key = crewKey(left.getName(), right.getName());
                CrewFeedback feedback = feedbackByCrew.get(key);
                checkInterrupted();
                // The base model depends only on the sum of the two integer
                // ratings and the shared scenario seed. Personal feedback and
                // per-participant learning still run separately for each pair.
                int ratingSum=left.getRating()+right.getRating();
                TrialResult trialResult=baseByRatingSum.computeIfAbsent(ratingSum,
                        k->runTrials(k/2.0,attack,defense,enemyAttack,enemyDefense,scenarioSeed));
                double p0 = trialResult.winRate;
                double p1 = learningModel == null ? p0 : learningModel.adjust(p0, left.getName(), right.getName());
                CrewFeedback pairFeedback = feedback == null ? new CrewFeedback(0, 0, 3.0, 0.0, 0.0) : feedback;
                double adjustedRate = pairFeedback.posteriorWinRate(p1);
                results.add(new SimulationResult(label, adjustedRate, p0, p1, trialResult.trials,
                        pairFeedback.getBattles(), pairFeedback.posteriorLower95(p1), pairFeedback.posteriorUpper95(p1),
                        trialResult.lowerBound, trialResult.upperBound,
                        pairFeedback.getBattles() == 0 ? Double.NaN : pairFeedback.getRecommendationQuality()));
            }
        }
        if (results.isEmpty()) {
            CrewCandidate only = candidates.get(0);
            String label = only.getName();
            results.add(simulateSolo(only, attack, defense, enemyAttack, enemyDefense, scenarioSeed));
        }
        results.sort(Comparator.comparingDouble(SimulationResult::getEstimatedWinRate).reversed());
        return results;
    }

    /** Simulates only explicitly requested pairs; it never creates cross-pairs. */
    public List<SimulationResult> compareCrewPairs(
            List<CrewPair> pairs, int attack, int defense, int enemyAttack, int enemyDefense
    ) {
        validateRating("attack", attack);
        validateRating("defense", defense);
        validateRating("enemy attack", enemyAttack);
        validateRating("enemy defense", enemyDefense);
        if (pairs == null || pairs.isEmpty()) throw new IllegalArgumentException("At least one crew pair is required.");
        if (pairs.size() > 50) throw new IllegalArgumentException("Compare at most 50 explicit crew pairs.");
        long seed = scenarioSeed(attack, defense, enemyAttack, enemyDefense);
        List<SimulationResult> results = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        Map<Integer,TrialResult> baseByRatingSum=new HashMap<>();
        for (CrewPair pair : pairs) {
            checkInterrupted();
            if (pair == null) throw new IllegalArgumentException("Crew pair cannot be null.");
            String key = crewKey(pair.first.getName(), pair.second.getName());
            if (!seen.add(key)) continue;
            int ratingSum=pair.first.getRating()+pair.second.getRating();
            TrialResult trial=baseByRatingSum.computeIfAbsent(ratingSum,
                    k->runTrials(k/2.0,attack,defense,enemyAttack,enemyDefense,seed));
            CrewFeedback prior = new CrewFeedback(0, 0, 3.0, 0.0, 0.0);
            results.add(new SimulationResult(pair.first.getName() + " + " + pair.second.getName(),
                    trial.winRate, trial.winRate, trial.winRate, trial.trials, 0,
                    prior.posteriorLower95(trial.winRate), prior.posteriorUpper95(trial.winRate),
                    trial.lowerBound, trial.upperBound, Double.NaN));
        }
        results.sort(Comparator.comparingDouble(SimulationResult::getEstimatedWinRate).reversed());
        return results;
    }

    public static final class CrewPair {
        private final CrewCandidate first;
        private final CrewCandidate second;
        public CrewPair(CrewCandidate first, CrewCandidate second) {
            if (first == null || second == null) throw new IllegalArgumentException("Both crew members are required.");
            if (first.getName().equalsIgnoreCase(second.getName())) throw new IllegalArgumentException("Crew pair must contain two different members.");
            this.first = first; this.second = second;
        }
        public CrewCandidate getFirst() { return first; }
        public CrewCandidate getSecond() { return second; }
    }

    public static String crewKey(String firstName, String secondName) {
        String first = firstName.trim().toLowerCase(java.util.Locale.ROOT);
        String second = secondName.trim().toLowerCase(java.util.Locale.ROOT);
        return first.compareTo(second) <= 0 ? first + "+" + second : second + "+" + first;
    }


    private TrialResult simulatePair(
            CrewCandidate first,
            CrewCandidate second,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense,
            long scenarioSeed
    ) {
        double crewRating = (first.getRating() + second.getRating()) / 2.0;
        return runTrials(crewRating, attack, defense, enemyAttack, enemyDefense, scenarioSeed);
    }

    private SimulationResult simulateSolo(
            CrewCandidate candidate,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense,
            long scenarioSeed
    ) {
        TrialResult trials = runTrials(candidate.getRating(), attack, defense, enemyAttack, enemyDefense, scenarioSeed);
        CrewFeedback prior = new CrewFeedback(0, 0, 3.0, 0.0, 0.0);
        return new SimulationResult(candidate.getName(), trials.winRate, trials.winRate, trials.winRate, trials.trials, 0,
                prior.posteriorLower95(trials.winRate), prior.posteriorUpper95(trials.winRate),
                trials.lowerBound, trials.upperBound, Double.NaN);
    }

    private static long scenarioSeed(int attack, int defense, int enemyAttack, int enemyDefense) {
        long seed = 0x9E3779B97F4A7C15L;
        seed = 31L * seed + attack;
        seed = 31L * seed + defense;
        seed = 31L * seed + enemyAttack;
        return 31L * seed + enemyDefense;
    }

    private static void checkInterrupted() {
        if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
    }
    private TrialResult runTrials(
            double crewRating, int attack, int defense, int enemyAttack, int enemyDefense, long seed
    ) {
        Random random = new Random(seed);
        int wins = 0;
        for (int trial = 1; trial <= MAX_TRIALS; trial++) {
            if ((trial & 31)==1) checkInterrupted();
            double yourHull = 100.0, enemyHull = 100.0;
            for (int turn = 0; turn < MAX_TURNS && yourHull > 0 && enemyHull > 0; turn++) {
                double yourDamage = Math.max(1.0, attack * (0.55 + random.nextDouble() * 0.9)
                        * (1.0 - enemyDefense / 200.0) + crewRating * 0.12);
                double enemyDamage = Math.max(1.0, enemyAttack * (0.55 + random.nextDouble() * 0.9)
                        * (1.0 - defense / 200.0));
                enemyHull -= yourDamage; yourHull -= enemyDamage;
            }
            if (enemyHull <= 0 && (yourHull > 0 || (yourHull <= 0 && yourHull > enemyHull))) wins++;
            if (trial % TRIAL_BATCH == 0) {
                double lower = wilsonLowerBound(wins, trial), upper = wilsonUpperBound(wins, trial);
                if ((upper - lower) * 0.5 <= TARGET_HALF_WIDTH || trial >= MAX_TRIALS)
                    return new TrialResult(wins, wins / (double) trial, trial, lower, upper);
            }
        }
        return new TrialResult(wins, wins / (double) MAX_TRIALS, MAX_TRIALS,
                wilsonLowerBound(wins, MAX_TRIALS), wilsonUpperBound(wins, MAX_TRIALS));
    }

    /** Wilson score interval for Monte Carlo sampling uncertainty (95% confidence). */
    private static double wilsonBound(int wins, int trials, boolean upper) {
        if (trials <= 0) return upper ? 1.0 : 0.0;
        final double z = 1.959963984540054;
        double p = wins / (double) trials;
        double z2 = z * z;
        double denominator = 1.0 + z2 / trials;
        double center = (p + z2 / (2.0 * trials)) / denominator;
        double margin = z * Math.sqrt((p * (1.0 - p) / trials) + z2 / (4.0 * trials * trials)) / denominator;
        return Math.max(0.0, Math.min(1.0, center + (upper ? margin : -margin)));
    }

    public static double wilsonLowerBound(int wins, int trials) {
        return wilsonBound(wins, trials, false);
    }

    public static double wilsonUpperBound(int wins, int trials) {
        return wilsonBound(wins, trials, true);
    }

    private static final class TrialResult {
        final int wins;
        final double winRate;
        final int trials;
        final double lowerBound;
        final double upperBound;
        TrialResult(int wins, double winRate, int trials, double lowerBound, double upperBound) {
            this.wins = wins; this.winRate = winRate; this.trials = trials;
            this.lowerBound = lowerBound; this.upperBound = upperBound;
        }
    }

    private static void validateRating(String label, int value) {
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException(label + " must be between 0 and 100.");
        }
    }
}
