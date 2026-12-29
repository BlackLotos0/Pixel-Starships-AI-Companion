package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Legacy synthetic Monte Carlo demo. It is not a Pixel Starships battle simulator and is no longer exposed by the Android UI. */
@Deprecated
public final class BattleSimulator {
    private static final int MAX_CANDIDATES = 12;
    private static final int TRIALS = 500;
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
            List<CrewCandidate> candidates,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense,
            Map<String, CrewFeedback> feedbackByCrew
    ) {
        validateRating("attack", attack);
        validateRating("defense", defense);
        validateRating("enemy attack", enemyAttack);
        validateRating("enemy defense", enemyDefense);
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalArgumentException("Add at least one crew candidate.");
        }
        if (candidates.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("Compare at most " + MAX_CANDIDATES + " candidates at a time.");
        }

        List<SimulationResult> results = new ArrayList<>();
        for (int first = 0; first < candidates.size(); first++) {
            for (int second = first + 1; second < candidates.size(); second++) {
                CrewCandidate left = candidates.get(first);
                CrewCandidate right = candidates.get(second);
                String label = left.getName() + " + " + right.getName();
                String key = crewKey(left.getName(), right.getName());
                CrewFeedback feedback = feedbackByCrew.get(key);
                double simulatedRate = simulatePair(left, right, attack, defense, enemyAttack, enemyDefense, label);
                double adjustedRate = applyFeedback(simulatedRate, feedback);
                results.add(new SimulationResult(
                        label,
                        adjustedRate,
                        TRIALS,
                        feedback == null ? 0 : feedback.getBattles()
                ));
            }
        }
        if (results.isEmpty()) {
            CrewCandidate only = candidates.get(0);
            String label = only.getName();
            results.add(new SimulationResult(
                    label,
                    simulateSolo(only, attack, defense, enemyAttack, enemyDefense, label),
                    TRIALS,
                    0
            ));
        }
        results.sort(Comparator.comparingDouble(SimulationResult::getEstimatedWinRate).reversed());
        return results;
    }

    public static String crewKey(String firstName, String secondName) {
        String first = firstName.trim().toLowerCase(java.util.Locale.ROOT);
        String second = secondName.trim().toLowerCase(java.util.Locale.ROOT);
        return first.compareTo(second) <= 0 ? first + "+" + second : second + "+" + first;
    }

    private static double applyFeedback(double simulatedRate, CrewFeedback feedback) {
        if (feedback == null || feedback.getBattles() == 0) {
            return simulatedRate;
        }
        double confidence = feedback.getBattles() / (double) (feedback.getBattles() + 5);
        return simulatedRate * (1.0 - confidence)
                + feedback.getObservedQuality() * confidence;
    }

    private double simulatePair(
            CrewCandidate first,
            CrewCandidate second,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense,
            String label
    ) {
        double crewRating = (first.getRating() + second.getRating()) / 2.0;
        return runTrials(crewRating, attack, defense, enemyAttack, enemyDefense, label);
    }

    private double simulateSolo(
            CrewCandidate candidate,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense,
            String label
    ) {
        return runTrials(candidate.getRating(), attack, defense, enemyAttack, enemyDefense, label);
    }

    private double runTrials(
            double crewRating,
            int attack,
            int defense,
            int enemyAttack,
            int enemyDefense,
            String label
    ) {
        long seed = 31L * label.hashCode()
                + attack * 17L
                + defense * 29L
                + enemyAttack * 37L
                + enemyDefense * 43L;
        Random random = new Random(seed);
        int wins = 0;
        for (int trial = 0; trial < TRIALS; trial++) {
            double yourHull = 100.0;
            double enemyHull = 100.0;
            for (int turn = 0; turn < MAX_TURNS && yourHull > 0 && enemyHull > 0; turn++) {
                double yourDamage = Math.max(
                        1.0,
                        attack * (0.55 + random.nextDouble() * 0.9)
                                * (1.0 - enemyDefense / 200.0)
                                + crewRating * 0.12
                );
                double enemyDamage = Math.max(
                        1.0,
                        enemyAttack * (0.55 + random.nextDouble() * 0.9)
                                * (1.0 - defense / 200.0)
                );
                enemyHull -= yourDamage;
                yourHull -= enemyDamage;
            }
            if (enemyHull <= 0 && yourHull > 0) {
                wins++;
            } else if (enemyHull <= 0 && yourHull <= 0 && yourHull > enemyHull) {
                wins++;
            }
        }
        return wins / (double) TRIALS;
    }

    private static void validateRating(String label, int value) {
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException(label + " must be between 0 and 100.");
        }
    }
}
