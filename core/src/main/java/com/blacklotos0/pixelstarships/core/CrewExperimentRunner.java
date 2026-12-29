package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Runs independent crew experiments without pooling outcomes across different contexts. */
public final class CrewExperimentRunner {
    private static final int MAX_EXPERIMENTS = 50;
    private final BattleSimulator simulator;

    public CrewExperimentRunner() { this(new BattleSimulator()); }

    CrewExperimentRunner(BattleSimulator simulator) {
        if (simulator == null) throw new IllegalArgumentException("Simulator is required.");
        this.simulator = simulator;
    }

    public List<ExperimentResult> run(List<Experiment> experiments) {
        if (experiments == null || experiments.isEmpty()) {
            throw new IllegalArgumentException("At least one experiment is required.");
        }
        if (experiments.size() > MAX_EXPERIMENTS) {
            throw new IllegalArgumentException("Run at most " + MAX_EXPERIMENTS + " experiments at a time.");
        }
        List<ExperimentResult> results = new ArrayList<>();
        for (Experiment experiment : experiments) {
            if (experiment == null) throw new IllegalArgumentException("Experiment cannot be null.");
            BattleContext context = experiment.getContext();
            List<SimulationResult> crewResults = simulator.compareCrew(
                    experiment.getCandidates(), context.getYourAttack(), context.getYourDefense(),
                    context.getEnemyAttack(), context.getEnemyDefense());
            results.add(new ExperimentResult(context, crewResults));
        }
        return Collections.unmodifiableList(results);
    }

    public static final class Experiment {
        private final BattleContext context;
        private final List<CrewCandidate> candidates;

        public Experiment(BattleContext context, List<CrewCandidate> candidates) {
            if (context == null) throw new IllegalArgumentException("Battle context is required.");
            if (candidates == null || candidates.isEmpty()) {
                throw new IllegalArgumentException("At least one crew candidate is required.");
            }
            if (candidates.size() > 12) {
                throw new IllegalArgumentException("Compare at most 12 crew candidates per experiment.");
            }
            this.context = context;
            this.candidates = Collections.unmodifiableList(new ArrayList<>(candidates));
            for (CrewCandidate candidate : this.candidates) {
                if (candidate == null) throw new IllegalArgumentException("Crew candidate cannot be null.");
            }
        }

        public BattleContext getContext() { return context; }
        public List<CrewCandidate> getCandidates() { return candidates; }
    }

    public static final class ExperimentResult {
        private final BattleContext context;
        private final List<SimulationResult> crewResults;

        private ExperimentResult(BattleContext context, List<SimulationResult> crewResults) {
            this.context = context;
            this.crewResults = Collections.unmodifiableList(new ArrayList<>(crewResults));
        }

        public BattleContext getContext() { return context; }
        public List<SimulationResult> getCrewResults() { return crewResults; }
        public double getModelBaselineProbability() { return context.getModelWinProbability(); }
    }
}
