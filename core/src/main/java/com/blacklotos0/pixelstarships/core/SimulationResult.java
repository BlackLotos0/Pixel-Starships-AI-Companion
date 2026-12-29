package com.blacklotos0.pixelstarships.core;

public final class SimulationResult {
    private final String crew;
    private final double estimatedWinRate;
    private final int trials;
    private final int personalBattles;
    private final double simulationLowerBound;
    private final double simulationUpperBound;

    public SimulationResult(String crew, double estimatedWinRate, int trials, int personalBattles,
                            double simulationLowerBound, double simulationUpperBound) {
        this.crew = crew;
        this.estimatedWinRate = estimatedWinRate;
        this.trials = trials;
        this.personalBattles = personalBattles;
        this.simulationLowerBound = simulationLowerBound;
        this.simulationUpperBound = simulationUpperBound;
    }

    public String getCrew() { return crew; }
    public double getEstimatedWinRate() { return estimatedWinRate; }
    public int getTrials() { return trials; }
    public int getPersonalBattles() { return personalBattles; }
    public double getSimulationLowerBound() { return simulationLowerBound; }
    public double getSimulationUpperBound() { return simulationUpperBound; }
}
