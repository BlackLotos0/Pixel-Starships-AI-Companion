package com.blacklotos0.pixelstarships.core;

public final class SimulationResult {
    private final String crew;
    private final double estimatedWinRate;
    private final int trials;
    private final int personalBattles;

    public SimulationResult(String crew, double estimatedWinRate, int trials, int personalBattles) {
        this.crew = crew;
        this.estimatedWinRate = estimatedWinRate;
        this.trials = trials;
        this.personalBattles = personalBattles;
    }

    public String getCrew() {
        return crew;
    }

    public double getEstimatedWinRate() {
        return estimatedWinRate;
    }

    public int getTrials() {
        return trials;
    }

    public int getPersonalBattles() {
        return personalBattles;
    }
}
