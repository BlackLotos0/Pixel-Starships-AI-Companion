package com.blacklotos0.pixelstarships.core;

/** Outcomes from battles in which one crew member participated; not causal attribution. */
public final class CrewMemberFeedback {
    private final int battles;
    private final int wins;
    private final double averageRating;

    public CrewMemberFeedback(int battles, int wins, double averageRating) {
        if (battles < 0 || wins < 0 || wins > battles) {
            throw new IllegalArgumentException("Invalid crew member battle totals.");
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
    public double getObservedWinRate() { return battles == 0 ? 0.0 : wins / (double) battles; }
    public double getAverageRating() { return averageRating; }
}
