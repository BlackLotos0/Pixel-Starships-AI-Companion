package com.blacklotos0.pixelstarships.core;

public final class SimulationResult {
    private final String crew;
    private final double estimatedWinRate;
    private final double modelWinRate;
    private final double participantAdjustedWinRate;
    private final int trials;
    private final int personalBattles;
    private final double simulationLowerBound;
    private final double simulationUpperBound;
    private final double recommendationQuality;

    public SimulationResult(String crew, double estimatedWinRate, int trials, int personalBattles,
                            double simulationLowerBound, double simulationUpperBound) {
        this(crew, estimatedWinRate, estimatedWinRate, estimatedWinRate, trials, personalBattles,
                simulationLowerBound, simulationUpperBound, Double.NaN);
    }
    public SimulationResult(String crew, double estimatedWinRate, int trials, int personalBattles,
                            double simulationLowerBound, double simulationUpperBound, double recommendationQuality) {
        this(crew, estimatedWinRate, estimatedWinRate, estimatedWinRate, trials, personalBattles,
                simulationLowerBound, simulationUpperBound, recommendationQuality);
    }
    public SimulationResult(String crew, double estimatedWinRate, double modelWinRate,
                            double participantAdjustedWinRate, int trials, int personalBattles,
                            double lowerBound, double upperBound, double recommendationQuality) {
        this.crew=crew; this.estimatedWinRate=estimatedWinRate; this.modelWinRate=modelWinRate;
        this.participantAdjustedWinRate=participantAdjustedWinRate; this.trials=trials;
        this.personalBattles=personalBattles; this.simulationLowerBound=lowerBound;
        this.simulationUpperBound=upperBound; this.recommendationQuality=recommendationQuality;
    }
    public String getCrew() { return crew; }
    public double getEstimatedWinRate() { return estimatedWinRate; }
    public double getModelWinRate() { return modelWinRate; }
    public double getParticipantAdjustedWinRate() { return participantAdjustedWinRate; }
    public int getTrials() { return trials; }
    public int getPersonalBattles() { return personalBattles; }
    public double getSimulationLowerBound() { return simulationLowerBound; }
    public double getSimulationUpperBound() { return simulationUpperBound; }
    public double getRecommendationQuality() { return recommendationQuality; }
    public double getIntervalHalfWidth() { return Math.max(0.0, (simulationUpperBound-simulationLowerBound)*50.0); }
}
