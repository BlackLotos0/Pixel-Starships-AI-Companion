package com.blacklotos0.pixelstarships.core;

public final class CrewFeedback {
    private final int battles;
    private final int wins;
    private final double averageRating;

    public CrewFeedback(int battles, int wins, double averageRating) {
        if (battles < 0 || wins < 0 || wins > battles) {
            throw new IllegalArgumentException("Invalid crew battle totals.");
        }
        if (averageRating < 1 || averageRating > 5) {
            throw new IllegalArgumentException("Average rating must be between 1 and 5.");
        }
        this.battles = battles;
        this.wins = wins;
        this.averageRating = averageRating;
    }

    public int getBattles() {
        return battles;
    }

    public double getObservedQuality() {
        double winRate = battles == 0 ? 0 : wins / (double) battles;
        double normalizedRating = (averageRating - 1.0) / 4.0;
        return 0.75 * winRate + 0.25 * normalizedRating;
    }
}
