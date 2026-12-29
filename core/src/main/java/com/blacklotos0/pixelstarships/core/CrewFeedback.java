package com.blacklotos0.pixelstarships.core;

public final class CrewFeedback {
    /** Number of simulated-equivalent prior battles assigned to the model forecast. */
    public static final double MODEL_PRIOR_WEIGHT = 8.0;
    private final int battles;
    private final int wins;
    private final double averageRating;
    private final double weightedBattles;
    private final double weightedWins;

    public CrewFeedback(int battles, int wins, double averageRating) {
        this(battles, wins, averageRating, battles, wins);
    }

    public CrewFeedback(int battles, int wins, double averageRating, double weightedBattles, double weightedWins) {
        if (battles < 0 || wins < 0 || wins > battles || (Double.isNaN(weightedBattles) || Double.isInfinite(weightedBattles))
                || (Double.isNaN(weightedWins) || Double.isInfinite(weightedWins)) || weightedBattles < 0 || weightedWins < 0
                || weightedWins > weightedBattles + 1e-9) throw new IllegalArgumentException("Invalid weighted crew battle totals.");
        if ((Double.isNaN(averageRating) || Double.isInfinite(averageRating)) || averageRating < 1 || averageRating > 5) throw new IllegalArgumentException("Average rating must be between 1 and 5.");
        this.battles = battles; this.wins = wins; this.averageRating = averageRating;
        this.weightedBattles = weightedBattles; this.weightedWins = weightedWins;
    }

    public int getBattles() { return battles; }
    public int getWins() { return wins; }
    public int getLosses() { return battles - wins; }
    public double getAverageRating() { return averageRating; }

    /** Updates only win probability; the 1–5 user rating is deliberately excluded. */
    public double posteriorWinRate(double modelWinRate) {
        if (!Double.isFinite(modelWinRate) || modelWinRate < 0 || modelWinRate > 1) {
            throw new IllegalArgumentException("Model win rate must be between 0 and 1.");
        }
        double prior = clamp(modelWinRate);
        return (MODEL_PRIOR_WEIGHT * prior + weightedWins)
                / (MODEL_PRIOR_WEIGHT + weightedBattles);
    }

    public double posteriorLower95(double modelWinRate) {
        double alpha = MODEL_PRIOR_WEIGHT * clamp(modelWinRate) + weightedWins;
        double beta = MODEL_PRIOR_WEIGHT * (1.0 - clamp(modelWinRate)) + weightedBattles - weightedWins;
        return BetaDistribution.lower95(Math.max(1e-9, alpha), Math.max(1e-9, beta));
    }

    public double posteriorUpper95(double modelWinRate) {
        double alpha = MODEL_PRIOR_WEIGHT * clamp(modelWinRate) + weightedWins;
        double beta = MODEL_PRIOR_WEIGHT * (1.0 - clamp(modelWinRate)) + weightedBattles - weightedWins;
        return BetaDistribution.upper95(Math.max(1e-9, alpha), Math.max(1e-9, beta));
    }

    public double getWeightedBattles() { return weightedBattles; }
    public double getWeightedWins() { return weightedWins; }
    private static double clamp(double p) { return Math.max(1e-6, Math.min(1.0 - 1e-6, p)); }

    /** Separate normalized recommendation-quality signal, not a win probability. */
    public double getRecommendationQuality() {
        return (averageRating - 1.0) / 4.0;
    }
}
