package com.blacklotos0.pixelstarships.core;

/**
 * Evidence-scoped primitives for movement on an explicit route segment.
 * Rates are supplied by a caller in consistent distance/time/stamina units.
 * Not the game pathfinder or an execution of crew AI.
 */
public final class CrewMovementModel {
    private CrewMovementModel(){}
    public static final class Step {
        public final double distance,stamina;
        public final boolean arrived;
        private Step(double distance,double stamina,boolean arrived){this.distance=distance;this.stamina=stamina;this.arrived=arrived;}
    }
    private static void nonnegative(double... values){
        for(double v:values)if(!Double.isFinite(v)||v<0)throw new IllegalArgumentException("Explicit finite nonnegative mechanic parameters required.");
    }
    /** For a walking/running segment; if depleted midway, the remainder is walked. No recovery in motion. */
    public static Step move(double remaining,double time,double stamina,double walkingSpeed,double runningSpeed,double drainPerSecond){
        nonnegative(remaining,time,stamina,walkingSpeed,runningSpeed,drainPerSecond);
        if(remaining==0)return new Step(0,stamina,true);
        if(stamina>0&&runningSpeed>0&&drainPerSecond>0){
            double runningTime=Math.min(time,Math.min(stamina/drainPerSecond,remaining/runningSpeed));
            double ran=Math.min(remaining,runningTime*runningSpeed);
            stamina=Math.max(0,stamina-runningTime*drainPerSecond);
            double distance=ran+Math.min(remaining-ran,Math.max(0,time-runningTime)*walkingSpeed);
            return new Step(distance,stamina,distance>=remaining-1e-9);
        }
        // A zero drain rate may be an explicitly measured zero, not an unknown.
        double speed=stamina>0?runningSpeed:walkingSpeed;
        double distance=Math.min(remaining,time*speed);
        return new Step(distance,stamina,distance>=remaining-1e-9);
    }
    /** Lift travel uses the explicitly supplied level-specific lift speed, not crew movement speed. */
    public static Step lift(double remaining,double time,double stamina,double liftSpeed){
        nonnegative(remaining,time,stamina,liftSpeed);
        double distance=Math.min(remaining,time*liftSpeed);
        return new Step(distance,stamina,distance>=remaining-1e-9);
    }
    public static double rest(double stamina,double maximum,double time,double recoveryRate){
        nonnegative(stamina,maximum,time,recoveryRate);
        if(stamina>maximum)throw new IllegalArgumentException("Stamina exceeds maximum.");
        return Math.min(maximum,stamina+time*recoveryRate);
    }
    public static boolean canEnter(int width,int friendly,int hostile,boolean friendlyEntrant){
        if(width<1||friendly<0||hostile<0||friendly>width||hostile>width)throw new IllegalArgumentException("Invalid physical occupancy.");
        return (friendlyEntrant?friendly:hostile)<width;
    }
    /** Rush adds a percent of the base full cycle, discards overflow. Cooling behavior still unknown. */
    public static Double rushRemaining(double remaining,double fullCycle,double percent,boolean cooling){
        nonnegative(remaining,fullCycle,percent);
        if(fullCycle<=0||remaining>fullCycle)throw new IllegalArgumentException("Invalid reload cycle.");
        if(cooling)return null;
        return Math.max(0,remaining-fullCycle*percent/100);
    }
}
