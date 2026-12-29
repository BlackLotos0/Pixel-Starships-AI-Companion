package com.blacklotos0.pixelstarships.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Immutable, versioned snapshot of the model inputs and forecasts used for one crew comparison. */
public final class BattleContext {
    public static final int SCHEMA_VERSION = 2;

    /** Returns whether this build can safely interpret the supplied context schema. */
    public static boolean isSupportedSchemaVersion(int version) {
        return version == SCHEMA_VERSION;
    }

    /** Version 1 is a known migration source; future or invalid versions are not. */
    public static boolean isMigratableSchemaVersion(int version) {
        return version == 1 || isSupportedSchemaVersion(version);
    }
    private final int yourAttack, yourDefense, enemyAttack, enemyDefense;
    private final double baseModelWinProbability, modelWinProbability;
    private final Map<String, Integer> crewRatings;

    public BattleContext(int yourAttack, int yourDefense, int enemyAttack, int enemyDefense,
                         double modelWinProbability) {
        this(yourAttack, yourDefense, enemyAttack, enemyDefense, modelWinProbability,
                modelWinProbability, Collections.<String,Integer>emptyMap());
    }

    public BattleContext(int yourAttack, int yourDefense, int enemyAttack, int enemyDefense,
                         double modelWinProbability, Map<String, Integer> crewRatings) {
        this(yourAttack, yourDefense, enemyAttack, enemyDefense, modelWinProbability,
                modelWinProbability, crewRatings);
    }

    public BattleContext(int yourAttack, int yourDefense, int enemyAttack, int enemyDefense,
                         double baseModelWinProbability, double modelWinProbability,
                         Map<String, Integer> crewRatings) {
        validateRating("your attack", yourAttack); validateRating("your defense", yourDefense);
        validateRating("enemy attack", enemyAttack); validateRating("enemy defense", enemyDefense);
        validateProbability("base model win probability", baseModelWinProbability);
        validateProbability("model win probability", modelWinProbability);
        this.yourAttack=yourAttack; this.yourDefense=yourDefense;
        this.enemyAttack=enemyAttack; this.enemyDefense=enemyDefense;
        this.baseModelWinProbability=baseModelWinProbability; this.modelWinProbability=modelWinProbability;
        Map<String,Integer> safeRatings=new HashMap<>();
        if (crewRatings!=null) for (Map.Entry<String,Integer> entry:crewRatings.entrySet()) {
            if (entry.getKey()!=null && entry.getValue()!=null && entry.getValue()>=0 && entry.getValue()<=100)
                safeRatings.put(entry.getKey(),entry.getValue());
        }
        this.crewRatings=Collections.unmodifiableMap(safeRatings);
    }

    private static void validateRating(String label,int value) {
        if (value<0 || value>100) throw new IllegalArgumentException(label+" must be between 0 and 100.");
    }
    private static void validateProbability(String label,double value) {
        if ((Double.isNaN(value) || Double.isInfinite(value)) || value<0.0 || value>1.0)
            throw new IllegalArgumentException(label+" must be between 0 and 1.");
    }
    public int getYourAttack(){return yourAttack;}
    public int getYourDefense(){return yourDefense;}
    public int getEnemyAttack(){return enemyAttack;}
    public int getEnemyDefense(){return enemyDefense;}
    /** Forecast after participant effects but before pair-specific Bayesian feedback. */
    public double getModelWinProbability(){return modelWinProbability;}
    /** Raw Monte Carlo estimate before participant effects. */
    public double getBaseModelWinProbability(){return baseModelWinProbability;}
    public Map<String,Integer> getCrewRatings(){return crewRatings;}
}
