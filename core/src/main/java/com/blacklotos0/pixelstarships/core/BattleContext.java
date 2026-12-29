package com.blacklotos0.pixelstarships.core;

/** Immutable, versioned snapshot of the model inputs and output used for one crew comparison. */
public final class BattleContext {
    public static final int SCHEMA_VERSION = 1;
    private final int yourAttack;
    private final int yourDefense;
    private final int enemyAttack;
    private final int enemyDefense;
    private final double modelWinProbability;

    public BattleContext(int yourAttack, int yourDefense, int enemyAttack, int enemyDefense,
                         double modelWinProbability) {
        validateRating("your attack", yourAttack);
        validateRating("your defense", yourDefense);
        validateRating("enemy attack", enemyAttack);
        validateRating("enemy defense", enemyDefense);
        if (Double.isNaN(modelWinProbability) || Double.isInfinite(modelWinProbability)
                || modelWinProbability < 0.0 || modelWinProbability > 1.0) {
            throw new IllegalArgumentException("Model win probability must be between 0 and 1.");
        }
        this.yourAttack = yourAttack;
        this.yourDefense = yourDefense;
        this.enemyAttack = enemyAttack;
        this.enemyDefense = enemyDefense;
        this.modelWinProbability = modelWinProbability;
    }

    private static void validateRating(String label, int value) {
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException(label + " must be between 0 and 100.");
        }
    }

    public int getYourAttack() { return yourAttack; }
    public int getYourDefense() { return yourDefense; }
    public int getEnemyAttack() { return enemyAttack; }
    public int getEnemyDefense() { return enemyDefense; }
    public double getModelWinProbability() { return modelWinProbability; }
}
