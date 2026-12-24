package com.blacklotos0.pixelstarships.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class CoreSelfTest {
    public static void main(String[] args) {
        diagnosesKnownAiCommandsAndLosses();
        detectsUnavailableResearchAndUnknownIds();
        ranksCrewCandidatesDeterministically();
        learnsFromPersonalCrewFeedback();
        rejectsInvalidRatings();
        System.out.println("Core self-tests passed.");
    }

    private static void diagnosesKnownAiCommandsAndLosses() {
        StrategyAnalyzer analyzer = new StrategyAnalyzer();
        List<String> findings = analyzer.diagnose(
                "33 -> 6\n33 -> 34",
                1,
                5,
                100
        );
        require(contains(findings, "Friendly Room HP < 100%"),
                "expected known Pixel Starships condition label");
        require(contains(findings, "это условие уже встречалось"),
                "expected repeated-condition diagnostic");
        require(contains(findings, "поражений больше"), "expected battle-history diagnostic");
    }

    private static void detectsUnavailableResearchAndUnknownIds() {
        List<String> findings = new StrategyAnalyzer().diagnose("53 -> 88\n999 -> 6", 0, 0, 100);
        require(contains(findings, "требует исследование уровня 213"),
                "expected required-research diagnostic");
        require(contains(findings, "ID условия 999 отсутствует"),
                "expected unknown catalog entry to be reported as unverifiable");
    }

    private static void ranksCrewCandidatesDeterministically() {
        BattleSimulator simulator = new BattleSimulator();
        List<SimulationResult> first = simulator.compareCrew(
                Arrays.asList(new CrewCandidate("A", 30), new CrewCandidate("B", 80), new CrewCandidate("C", 60)),
                70, 60, 55, 45
        );
        List<SimulationResult> second = simulator.compareCrew(
                Arrays.asList(new CrewCandidate("A", 30), new CrewCandidate("B", 80), new CrewCandidate("C", 60)),
                70, 60, 55, 45
        );
        require(first.size() == 3, "expected every two-person crew pair");
        require(first.get(0).getEstimatedWinRate() >= first.get(1).getEstimatedWinRate(),
                "results must be ordered by estimated win rate");
        require(first.get(0).getEstimatedWinRate() == second.get(0).getEstimatedWinRate(),
                "simulations must be repeatable for the same inputs");
    }

    private static void rejectsInvalidRatings() {
        try {
            new CrewCandidate("Invalid", 101);
            throw new AssertionError("expected invalid crew rating to be rejected");
        } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("between 0 and 100"), "unexpected validation message");
        }
    }

    private static void learnsFromPersonalCrewFeedback() {
        BattleSimulator simulator = new BattleSimulator();
        List<CrewCandidate> crew = Arrays.asList(new CrewCandidate("A", 60), new CrewCandidate("B", 60));
        double modelOnly = simulator.compareCrew(crew, 60, 60, 60, 60).get(0).getEstimatedWinRate();
        CrewFeedback feedback = new CrewFeedback(20, 0, 1);
        SimulationResult learned = simulator.compareCrew(
                crew,
                60,
                60,
                60,
                60,
                Collections.singletonMap(BattleSimulator.crewKey("B", "A"), feedback)
        ).get(0);
        require(learned.getEstimatedWinRate() < modelOnly, "losses and low ratings must lower the crew estimate");
        require(learned.getPersonalBattles() == 20, "the result must expose the amount of personal evidence");
    }

    private static boolean contains(List<String> values, String fragment) {
        return values.stream().anyMatch(value -> value.contains(fragment));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
