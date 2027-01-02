package com.blacklotos0.pixelstarships.core;

import java.util.*;

/** PSS1 energy policy. Unknown game formulas are never promoted to measured values. */
public final class EnergyManager {
    /** Current available energy limit confirmed by the player, not a custom ship setting. */
    public static final int CURRENT_GAME_CAP=50;
    public enum Mode {
        /** Historical capped fixtures; not used by the Android battle form. */
        LEGACY_NOMINAL,
        /** Owner-observed proportional generation and nearest rounding; exact .5 tie and partial reload unknown. */
        STRICT,
        /** Explicit what-if: round half up and reload progress proportional to power. */
        LINEAR_HYPOTHESIS
    }
    /** Owner's proportional output / nearest-integer observation. Half-tie behaviour is unconfirmed. */
    public static final class GenerationRange {
        public final int min,max;
        GenerationRange(int min,int max){this.min=min;this.max=max;}
    }
    public static GenerationRange generationRange(int nominal,double hp,double maxHp,boolean destroyed){
        if(nominal<0)throw new IllegalArgumentException("Negative nominal power");
        if(destroyed||hp==0||nominal==0)return new GenerationRange(0,0);
        if(!Double.isFinite(hp)||!Double.isFinite(maxHp)||hp<0||maxHp<=0||hp>maxHp)return null;
        double exact=nominal*(hp/maxHp);int floor=(int)Math.floor(exact);
        double fraction=exact-floor;
        if(Math.abs(fraction-.5)<1e-9)return new GenerationRange(floor,floor+1);
        int rounded=fraction>.5?floor+1:floor;
        return new GenerationRange(rounded,rounded);
    }
    public static Integer generation(int nominal,double hp,double maxHp,boolean destroyed,Mode mode){
        if(nominal<0)throw new IllegalArgumentException("Negative nominal power");
        if(destroyed||hp==0||nominal==0)return 0;
        if(mode==Mode.LEGACY_NOMINAL)return nominal;
        GenerationRange range=generationRange(nominal,hp,maxHp,destroyed);
        if(range==null)return null;
        if(range.min==range.max||mode==Mode.LINEAR_HYPOTHESIS)return range.max;
        return null;
    }
    /** Full-power remaining ticks. Null = unmeasured partial-power reload rate. */
    public static double crewReloadMultiplier(double sum){
        if(!Double.isFinite(sum)||sum<0||sum>100000)throw new IllegalArgumentException("Invalid explicit stationary crew stat sum");
        return 1+sum/100;
    }
    public static Double advanceReload(double remaining,int allocated,int maximum,Mode mode){
        return advanceReload(remaining,allocated,maximum,mode,null);
    }
    public static Double advanceReload(double remaining,int allocated,int maximum,Mode mode,Double crewStatSum){
        if(!Double.isFinite(remaining)||remaining<0||allocated<0)return null;
        if(remaining==0||allocated==0)return remaining;
        // Null: no crew bonus modeled, not proof of an actual empty room.
        double multiplier=crewStatSum==null?1:crewReloadMultiplier(crewStatSum);
        if(mode==Mode.LEGACY_NOMINAL)return Math.max(0,remaining-multiplier);
        if(maximum<1||allocated>maximum)return null;
        if(allocated==maximum)return Math.max(0,remaining-multiplier);
        if(mode==Mode.STRICT)return null;
        double next=remaining-(double)allocated/maximum*multiplier;
        return next<1e-9?0.0:next;
    }

    /** Spawned units use their own role AI, not the generating room's target. */
    public enum AndroidRole { UNKNOWN, MEDIC, REPAIR_ROOM, BOARDER, ANTI_BOARDER }
    public enum AndroidIntent { UNKNOWN, HEAL_INJURED_CREW, REPAIR_DAMAGED_ROOM, BOARD_ENEMY_BY_OWN_CONDITIONS, DEFEND_OBSERVED_FRIENDLY_ROOM }
    public static AndroidIntent androidIntent(AndroidRole role){
        if(role==null)return AndroidIntent.UNKNOWN;
        switch(role){
            case MEDIC:return AndroidIntent.HEAL_INJURED_CREW;
            case REPAIR_ROOM:return AndroidIntent.REPAIR_DAMAGED_ROOM;
            case BOARDER:return AndroidIntent.BOARD_ENEMY_BY_OWN_CONDITIONS;
            case ANTI_BOARDER:return AndroidIntent.DEFEND_OBSERVED_FRIENDLY_ROOM;
            default:return AndroidIntent.UNKNOWN;
        }
    }
    /** Sum of explicit present friendly crew Repair stats; no inferred stat-to-time conversion. */
    public static double summedRepair(double[] stats){
        if(stats==null||stats.length>100)throw new IllegalArgumentException("Invalid Repair list");
        double sum=0;for(double stat:stats){
            if(!Double.isFinite(stat)||stat<0||stat>1000000)throw new IllegalArgumentException("Invalid Repair stat");
            sum+=stat;
        }
        return sum;
    }
    /** Known-rate repair: crew fights instead if opponent present; external damage is independent. */
    public static Double repairTick(double hp,double maxHp,double sum,Double hpPerTickPerStat,Boolean enemyPresent){
        if(!Double.isFinite(hp)||!Double.isFinite(maxHp)||hp<0||maxHp<=0||hp>maxHp||
            !Double.isFinite(sum)||sum<0)return null;
        if(hp==maxHp||sum==0||Boolean.TRUE.equals(enemyPresent))return hp;
        if(enemyPresent==null||hpPerTickPerStat==null||!Double.isFinite(hpPerTickPerStat)||hpPerTickPerStat<0)return null;
        return Math.min(maxHp,hp+sum*hpPerTickPerStat);
    }
    /** Explicit capacity and timer. No generated parameters or invented movement. */
    public static final class AndroidStep {
        public final Double remaining;
        public final int occupied;
        public final boolean spawned,waitingForSpace;
        AndroidStep(Double remaining,int occupied,boolean spawned,boolean waiting){
            this.remaining=remaining;this.occupied=occupied;this.spawned=spawned;waitingForSpace=waiting;
        }
    }
    public static AndroidStep androidTick(int capacity,int occupied,int reloadTicks,Double remaining,
                                         int allocated,int maximum,Mode mode){
        return androidTick(capacity,occupied,reloadTicks,remaining,allocated,maximum,mode,null);
    }
    public static AndroidStep androidTick(int capacity,int occupied,int reloadTicks,Double remaining,
                                         int allocated,int maximum,Mode mode,Double crewStatSum){
        if(capacity<1||occupied<0||occupied>capacity||reloadTicks<1)throw new IllegalArgumentException("Invalid Android room state");
        if(allocated==0)return new AndroidStep((double)reloadTicks,occupied,false,false);
        if(remaining==null||allocated<0)return new AndroidStep(null,occupied,false,false);
        if(remaining>0)remaining=advanceReload(remaining,allocated,maximum,mode,crewStatSum);
        if(remaining==null)return new AndroidStep(null,occupied,false,false);
        if(remaining>0)return new AndroidStep(remaining,occupied,false,false);
        if(occupied>=capacity)return new AndroidStep(0.0,occupied,false,true);
        return new AndroidStep((double)reloadTicks,occupied+1,true,false);
    }
    /** A charged shield room waits while the shared protection pool is full. */
    public static final class ShieldStep {
        public final double shieldHp,restored;
        public final Double remaining;
        ShieldStep(double hp,double restored,Double remaining){shieldHp=hp;this.restored=restored;this.remaining=remaining;}
    }
    public static ShieldStep shieldTick(double hp,double maxHp,double amount,int rechargeTicks,Double remaining,int allocated,int maximum,Mode mode){
        if(!Double.isFinite(hp)||!Double.isFinite(maxHp)||!Double.isFinite(amount)||hp<0||maxHp<=0||hp>maxHp||amount<=0||rechargeTicks<=0)
            throw new IllegalArgumentException("Exact shield parameters required");
        if(allocated==0)return new ShieldStep(hp,0,(double)rechargeTicks);
        if(remaining==null||allocated<0)return new ShieldStep(hp,0,null);
        if(remaining>0)remaining=advanceReload(remaining,allocated,maximum,mode);
        if(remaining==null||remaining>0||hp>=maxHp)return new ShieldStep(hp,0,remaining);
        double next=Math.min(maxHp,hp+amount);
        return new ShieldStep(next,next-hp,(double)rechargeTicks);
    }
    public static boolean engineFacility(String label){
        if(label==null)return false;
        String n=label.trim().toLowerCase(Locale.ROOT);
        return n.equals("engine")||n.equals("small engine")||n.equals("large engine")||n.equals("ship thrusters");
    }
    public static boolean shieldFacility(String label){
        if(label==null)return false;
        String n=label.trim().toLowerCase(Locale.ROOT);
        return n.equals("shield")||n.equals("main shield")||n.equals("large shield")||n.equals("shield generator")||n.equals("shield capacitor")||n.equals("shield battery")||n.equals("shield overcharger");
    }
    /** Bounded UI time sample; null means not determined, never an inferred zero. */
    public static final class Sample {
        public final int tick;
        public final Long generation,generationMin,generationMax,demand,plannedDemand,allocated,free,deficit,plannedDeficit;
        public Sample(int tick,Long generation,Long demand,Long allocated){this(tick,generation,demand,demand,allocated);}
        public Sample(int tick,Long generation,Long demand,Long plannedDemand,Long allocated){
            this(tick,generation,generation,generation,demand,plannedDemand,allocated);
        }
        public Sample(int tick,Long generation,Long generationMin,Long generationMax,Long demand,Long plannedDemand,Long allocated){
            this.tick=tick;this.generation=generation;this.generationMin=generationMin;this.generationMax=generationMax;this.demand=demand;this.plannedDemand=plannedDemand;this.allocated=allocated;
            free=generation!=null&&allocated!=null?Math.max(0L,generation-allocated):null;
            deficit=generation!=null&&demand!=null?Math.max(0L,demand-generation):null;
            plannedDeficit=generation!=null&&plannedDemand!=null?Math.max(0L,plannedDemand-generation):null;
        }
    }
    /** Priority research: one integer 1..50 per room; identical values are legal. */
    public static final class PriorityAudit {
        public final Map<Integer,Integer> groups;
        public final int unknown,activeRooms,sharedGroups;
        public final boolean allSame;
        private PriorityAudit(Map<Integer,Integer> groups,int unknown,int total){
            this.groups=Collections.unmodifiableMap(new TreeMap<>(groups));this.unknown=unknown;activeRooms=total;
            int shared=0;for(Integer count:groups.values())if(count>1)shared++;sharedGroups=shared;
            allSame=total>1&&unknown==0&&groups.size()==1;
        }
    }
    public static PriorityAudit auditPriorities(List<Integer> values){
        Map<Integer,Integer> groups=new TreeMap<>();int unknown=0;
        for(Integer value:values){
            if(value==null||value<1||value>50)unknown++;
            else groups.merge(value,1,Integer::sum);
        }
        return new PriorityAudit(groups,unknown,values.size());
    }
    public enum State { IDLE_SAFE, COOLING, READY, CHARGING, UNKNOWN }
    public static final class Request {
        public final String label;
        public final int power,priority;
        public final State state;
        public final boolean protectedSystem,defensiveSystem,strategicSystem;
        public Request(String label,int power,int priority,State state,boolean protectedSystem){
            this(label,power,priority,state,protectedSystem,false);
        }
        public Request(String label,int power,int priority,State state,boolean protectedSystem,boolean defensiveSystem){
            this(label,power,priority,state,protectedSystem,defensiveSystem,false);
        }
        public Request(String label,int power,int priority,State state,boolean protectedSystem,boolean defensiveSystem,boolean strategicSystem){
            this.label=Objects.requireNonNull(label);this.state=Objects.requireNonNull(state);
            if(power<0||priority<1||priority>50)throw new IllegalArgumentException("Exact request and priority required");
            this.power=power;this.priority=priority;this.defensiveSystem=defensiveSystem;this.protectedSystem=protectedSystem||defensiveSystem;this.strategicSystem=strategicSystem;
        }
    }
    /** Explicit initial boarding observation, never inferred from an enemy's assigned target. */
    public enum BoardingThreat { UNKNOWN, CLEAR, TARGET_ONLY, TELEPORT_OCCUPIED, ABOARD }
    public static final class BoardingObservation {
        public final BoardingThreat threat;
        public final String observedRoomId;
        public BoardingObservation(BoardingThreat threat,String observedRoomId){
            this.threat=Objects.requireNonNull(threat);this.observedRoomId=observedRoomId==null?"":observedRoomId;
            if(threat!=BoardingThreat.ABOARD&&!this.observedRoomId.isEmpty())throw new IllegalArgumentException("Arrival room requires boarders on ship");
        }
        public Boolean shipEnemyCrew(){
            if(threat==BoardingThreat.ABOARD)return true;
            if(threat==BoardingThreat.CLEAR||threat==BoardingThreat.TELEPORT_OCCUPIED)return false;
            return null;
        }
        public Boolean roomEnemyCrew(String id){
            if(Boolean.FALSE.equals(shipEnemyCrew()))return false;
            if(threat==BoardingThreat.ABOARD&&!observedRoomId.isEmpty()&&observedRoomId.equals(id))return true;
            return null;
        }
        public boolean confirmedThreat(){return threat==BoardingThreat.ABOARD||threat==BoardingThreat.TELEPORT_OCCUPIED;}
    }
    public static boolean androidFacility(String label){
        if(label==null)return false;String n=label.trim().toLowerCase(Locale.ROOT);
        return n.equals("android room")||n.equals("small android room")||n.equals("android studio");
    }
    public static boolean antiTeleportFacility(String label){
        if(label==null)return false;String n=label.trim().toLowerCase(Locale.ROOT).replace('-',' ');
        return n.equals("teleport repulsor")||n.contains("anti teleport");
    }
    /** Heuristic ordering for defensive positioning only, never an observed crew location. */
    public static int boardingRisk(String label,boolean generator){
        String n=label==null?"":label.toLowerCase(Locale.ROOT);
        if(generator||n.contains("reactor")||n.contains("coal factory"))return 3;
        if(primaryDefence(label))return 2;
        return 1;
    }
    /** Default owner strategy: primary defence is shield, engine, anti-craft/missile and anti-teleport. */
    public static boolean primaryDefence(String label){
        if(label==null)return false;
        String n=label.toLowerCase(Locale.ROOT).replace('-',' ').trim();
        return n.contains("shield")||n.contains("engine")||n.contains("thruster")||n.contains("cloak")||
            n.contains("anti craft")||n.contains("anti missile")||n.contains("anti teleport")||
            n.contains("teleport repulsor")||n.contains("seeker defense")||n.contains("seeker defence")||
            n.contains("point defense")||n.contains("point defence")||n.contains("flak");
    }
    /** Explicit build strategy. PRIORITY keeps the supplied room ranks; no inferred build. */
    public enum Strategy { PRIORITY, MISSILES, DRONES, DIRECT, SHIELD_BREAK }
    public static boolean strategicRoom(String label,Strategy strategy){
        if(label==null||strategy==null||primaryDefence(label))return false;
        String n=label.toLowerCase(Locale.ROOT).replace('-',' ');
        switch(strategy){
            case MISSILES:return n.contains("missile")||n.contains("rocket")||n.contains("torpedo");
            case DRONES:return n.contains("hangar")||n.contains("starport")||n.contains("drone")||n.contains("craft");
            // Maintainer-confirmed tactical pair: EMP Cannon to strip shield / disrupt reload,
            // Gamma Beam Emitter against crew; Photon Phaser is also a shield-oriented room.
            // This is a power selection rule only, not a damage or EMP-duration formula.
            case SHIELD_BREAK:return n.trim().equals("emp cannon")||n.trim().equals("gamma beam emitter")||n.trim().equals("photon phaser");
            case DIRECT:return n.contains("laser")||n.contains("cannon")||n.contains("phaser")||n.contains("railgun")||
                n.contains("coilgun")||n.contains("bolter")||n.contains("blaster")||n.contains("beam")||n.contains("disruptor");
            default:return false;
        }
    }
    public static final class Advice {
        public final Map<String,Integer> reducedRequests;
        public final long uncoveredDeficit;
        /** Rooms that needed additional potentially readiness-costing or protection-costing cuts. */
        public final Set<String> emergencyCuts;
        Advice(Map<String,Integer> result,long uncovered){this(result,uncovered,Collections.emptySet());}
        Advice(Map<String,Integer> result,long uncovered,Set<String> emergency){
            reducedRequests=Collections.unmodifiableMap(new LinkedHashMap<>(result));uncoveredDeficit=uncovered;
            emergencyCuts=Collections.unmodifiableSet(new LinkedHashSet<>(emergency));
        }
    }
    /**
     * Advisory planning, NOT an observed game allocation algorithm. Never auto-apply.
     * Cooling then ready, then charging rooms at lower priorities, one unit per room per pass.
     * Preserve >=1 during charging, exclude protected systems/unknown states and protect highest
     * priority from emergency cuts. Lexical order within a tie is only for reproducible advice.
     */
    public static Advice recommend(List<Request> requests,long deficit){
        if(deficit<0)throw new IllegalArgumentException("Negative deficit");
        List<Request> sorted=new ArrayList<>(requests);sorted.sort(Comparator.comparingInt((Request r)->r.priority).reversed().thenComparing(r->r.label));
        Map<String,Integer> power=new LinkedHashMap<>();
        int highest=51,lowest=0;
        for(Request r:sorted){
            if(power.put(r.label,r.power)!=null)throw new IllegalArgumentException("Duplicate room label");
            if(r.power>0){highest=Math.min(highest,r.priority);lowest=Math.max(lowest,r.priority);}
        }
        long rest=deficit;
        for(State state:new State[]{State.IDLE_SAFE,State.COOLING,State.READY})for(Request r:sorted){
            if(rest==0)break;
            if(r.protectedSystem||r.state!=state)continue;
            int floor=state==State.COOLING||state==State.IDLE_SAFE?0:1;
            int cut=(int)Math.min(rest,Math.max(0,power.get(r.label)-floor));
            power.put(r.label,power.get(r.label)-cut);rest-=cut;
        }
        for(int priority=50;(priority>highest||(priority==highest&&highest==lowest))&&rest>0;priority--){
            // Batch identical full passes across a priority group; runtime is bounded by
            // room count, even if a malformed/synthetic request has a very large value.
            while(rest>0){
                List<Request> eligible=new ArrayList<>();int min=Integer.MAX_VALUE;
                for(Request r:sorted)if(r.priority==priority&&!r.protectedSystem&&!r.strategicSystem&&r.state==State.CHARGING&&power.get(r.label)>1){
                    eligible.add(r);min=Math.min(min,power.get(r.label)-1);
                }
                if(eligible.isEmpty())break;
                long passes=Math.min((long)min,rest/eligible.size());
                if(passes>0){
                    for(Request r:eligible)power.put(r.label,power.get(r.label)-(int)passes);
                    rest-=passes*eligible.size();
                }else{
                    for(Request r:eligible){
                        if(rest==0)break;power.put(r.label,power.get(r.label)-1);rest--;
                    }
                }
            }
        }
        Map<String,Integer> reduced=new LinkedHashMap<>();
        for(Request r:sorted)if(power.get(r.label)<r.power)reduced.put(r.label,power.get(r.label));
        return new Advice(reduced,rest);
    }
    /**
     * Simulator AI controller, not a claim about the game's internal energy rules.
     * Fit known requests to the available budget. First preserve readiness, then cut
     * lower-priority unprotected rooms, lastly protected rooms only if unavoidable.
     * A zero-power charging cut can reset reload, and a protected cut can impair defense/craft.
     */
    public static Advice fitBudget(List<Request> requests,long deficit){
        Advice safe=recommend(requests,deficit);
        if(safe.uncoveredDeficit==0)return safe;
        List<Request> sorted=new ArrayList<>(requests);sorted.sort(Comparator.comparingInt((Request r)->r.priority).reversed().thenComparing(r->r.label));
        Map<String,Integer> power=new LinkedHashMap<>();
        for(Request r:sorted)power.put(r.label,safe.reducedRequests.getOrDefault(r.label,r.power));
        Set<String> emergency=new LinkedHashSet<>();long rest=safe.uncoveredDeficit;
        // Ordinary systems first, other protected systems next, strategic rooms, core defence last.
        // Priority 1..50 orders cuts only within each strategy class.
        for(int stage=0;stage<8&&rest>0;stage++){
            int group=stage/2,floor=stage%2==0?1:0;
            for(int priority=50;priority>=1&&rest>0;priority--){
                while(rest>0){
                    List<Request> eligible=new ArrayList<>();int min=Integer.MAX_VALUE;
                    for(Request r:sorted)if((r.defensiveSystem?3:r.strategicSystem?2:r.protectedSystem?1:0)==group&&r.priority==priority&&power.get(r.label)>floor){
                        eligible.add(r);min=Math.min(min,power.get(r.label)-floor);
                    }
                    if(eligible.isEmpty())break;
                    long passes=Math.min((long)min,rest/eligible.size());
                    if(passes>0){
                        for(Request r:eligible){power.put(r.label,power.get(r.label)-(int)passes);emergency.add(r.label);}
                        rest-=passes*eligible.size();
                    }else for(Request r:eligible){
                        if(rest==0)break;power.put(r.label,power.get(r.label)-1);emergency.add(r.label);rest--;
                    }
                }
            }
        }
        Map<String,Integer> reduced=new LinkedHashMap<>();
        for(Request r:sorted)if(power.get(r.label)<r.power)reduced.put(r.label,power.get(r.label));
        return new Advice(reduced,rest,emergency);
    }
    private EnergyManager(){}
}
