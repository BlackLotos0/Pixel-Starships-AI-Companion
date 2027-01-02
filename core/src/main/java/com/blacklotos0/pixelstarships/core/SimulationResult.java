package com.blacklotos0.pixelstarships.core;

public final class SimulationResult {
    private final String crew;
    private final double estimatedWinRate;
    private final double modelWinRate;
    private final double participantAdjustedWinRate;
    private final int trials;
    private final int personalBattles;
    private final double posteriorLowerBound;
    private final double posteriorUpperBound;
    private final double monteCarloLowerBound;
    private final double monteCarloUpperBound;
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
        this(crew, estimatedWinRate, modelWinRate, participantAdjustedWinRate, trials, personalBattles,
                lowerBound, upperBound, Double.NaN, Double.NaN, recommendationQuality);
    }
    public SimulationResult(String crew, double estimatedWinRate, double modelWinRate,
                            double participantAdjustedWinRate, int trials, int personalBattles,
                            double posteriorLowerBound, double posteriorUpperBound,
                            double monteCarloLowerBound, double monteCarloUpperBound,
                            double recommendationQuality) {
        this.crew=crew; this.estimatedWinRate=estimatedWinRate; this.modelWinRate=modelWinRate;
        this.participantAdjustedWinRate=participantAdjustedWinRate; this.trials=trials;
        this.personalBattles=personalBattles; this.posteriorLowerBound=posteriorLowerBound;
        this.posteriorUpperBound=posteriorUpperBound; this.monteCarloLowerBound=monteCarloLowerBound;
        this.monteCarloUpperBound=monteCarloUpperBound; this.recommendationQuality=recommendationQuality;
    }
    public String getCrew() { return crew; }
    public double getEstimatedWinRate() { return estimatedWinRate; }
    public double getModelWinRate() { return modelWinRate; }
    public double getParticipantAdjustedWinRate() { return participantAdjustedWinRate; }
    public int getTrials() { return trials; }
    public int getPersonalBattles() { return personalBattles; }
    /** Legacy aliases: these are the Bayesian posterior bounds, not Monte Carlo bounds. */
    public double getSimulationLowerBound() { return posteriorLowerBound; }
    public double getSimulationUpperBound() { return posteriorUpperBound; }
    public double getPosteriorLowerBound() { return posteriorLowerBound; }
    public double getPosteriorUpperBound() { return posteriorUpperBound; }
    /** Wilson 95% bounds for raw Monte Carlo p0, before participant/history adjustments. */
    public double getMonteCarloLowerBound() { return monteCarloLowerBound; }
    public double getMonteCarloUpperBound() { return monteCarloUpperBound; }
    public double getRecommendationQuality() { return recommendationQuality; }
    /** Legacy alias for the Bayesian posterior interval half-width. */
    public double getIntervalHalfWidth() { return getPosteriorIntervalHalfWidth(); }
    public double getPosteriorIntervalHalfWidth() {
        return Math.max(0.0, (posteriorUpperBound-posteriorLowerBound)*50.0);
    }
    public double getMonteCarloIntervalHalfWidth() {
        return Double.isNaN(monteCarloLowerBound) || Double.isNaN(monteCarloUpperBound)
                ? Double.NaN : Math.max(0.0, (monteCarloUpperBound-monteCarloLowerBound)*50.0);
    }
}
