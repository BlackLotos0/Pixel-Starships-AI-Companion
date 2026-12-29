package com.blacklotos0.pixelstarships.core;

public final class CrewFeedback {
    /** Number of simulated-equivalent prior battles assigned to the model forecast. */
    public static final double MODEL_PRIOR_WEIGHT = 8.0;
    private final int battles;
    private final int wins;
    private final double averageRating;

    public CrewFeedback(int battles, int wins, double averageRating) {
        if (battles < 0 || wins < 0 || wins > battles) {
            throw new IllegalArgumentException("Invalid crew battle totals.");
        }
        if (!Double.isFinite(averageRating) || averageRating < 1 || averageRating > 5) {
            throw new IllegalArgumentException("Average rating must be between 1 and 5.");
        }
        this.battles = battles;
        this.wins = wins;
        this.averageRating = averageRating;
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
        return (MODEL_PRIOR_WEIGHT * modelWinRate + wins)
                / (MODEL_PRIOR_WEIGHT + battles);
    }

    /** Separate normalized recommendation-quality signal, not a win probability. */
    public double getRecommendationQuality() {
        return (averageRating - 1.0) / 4.0;
    }
}
