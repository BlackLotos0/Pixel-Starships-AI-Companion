package com.blacklotos0.pixelstarships.core;

import java.util.*;

/** Explicit, bounded multi-room request model; not game physics or actual allocation. */
public final class CrossRoomAiAudit {
    public static final int MAX_TICKS=500, MAX_GROUPS=256, MAX_INSTANCES=1024;
    public enum Role { GENERATOR, CONSUMER, UNKNOWN }
    public enum Pressure { OVER_CAPACITY, PARTIAL_PRESSURE, UNKNOWN, WITHIN_CAPACITY }
    public static String key(String name,int level) {
        if(name==null||name.trim().isEmpty()||level<1)throw new IllegalArgumentException("Exact room name and level required");
        return name.trim().toLowerCase(Locale.ROOT)+"|"+level;
    }
    public static final class Row {
        public final String conditionCode,conditionName,actionCode,actionName;
        public final AiSchedulePreview.Validity validity;
        public Row(String cc,String cn,String ac,String an,AiSchedulePreview.Validity validity) {
            this.conditionCode=Objects.requireNonNull(cc);this.conditionName=Objects.requireNonNull(cn);
            this.actionCode=Objects.requireNonNull(ac);this.actionName=Objects.requireNonNull(an);
            this.validity=Objects.requireNonNull(validity);
        }
    }
    public static final class RoomGroup {
        public final String name,key;
        public final int level,instances;
        public final Role role;
        /** Maximum catalog capacity, never actual allocated power. */
        public final Integer maxPower,initialRequest;
        public final List<Row> rows;
        public RoomGroup(String name,int level,int instances,Role role,Integer maxPower,Integer initialRequest,List<Row> rows) {
            this.key=key(name,level);this.name=name.trim();this.level=level;
            if(instances<1||instances>MAX_INSTANCES)throw new IllegalArgumentException("Invalid instance count");
            this.instances=instances;this.role=Objects.requireNonNull(role);
            if(maxPower!=null&&(maxPower<0||maxPower>1000))throw new IllegalArgumentException("Invalid maximum power");
            if(initialRequest!=null&&(role!=Role.CONSUMER||initialRequest<0||initialRequest>1000||
                    (maxPower!=null&&initialRequest>maxPower)))throw new IllegalArgumentException("Invalid explicit initial request");
            if(rows==null||rows.size()>AiSchedulePreview.MAX_ROWS)throw new IllegalArgumentException("At most 50 rows per exact room group");
            for(Row row:rows)Objects.requireNonNull(row);
            this.maxPower=maxPower;this.initialRequest=initialRequest;
            this.rows=Collections.unmodifiableList(new ArrayList<>(rows));
        }
    }
    public static final class Phase {
        public final int ticks;
        public final Boolean ownShield,enemyShield,specialPower;
        public final Map<String,AiObjectiveEstimator.State> perGroupStates;
        /** Shared flags are explicitly supplied assumptions. Room-specific target HP defaults UNKNOWN. */
        public Phase(int ticks,Boolean ownShield,Boolean enemyShield,Boolean specialPower,
                     Map<String,AiObjectiveEstimator.State> perGroupStates) {
            if(ticks<1||ticks>MAX_TICKS)throw new IllegalArgumentException("Invalid phase length");
            this.ticks=ticks;this.ownShield=ownShield;this.enemyShield=enemyShield;this.specialPower=specialPower;
            this.perGroupStates=Collections.unmodifiableMap(new HashMap<>(Objects.requireNonNull(perGroupStates)));
        }
        private AiObjectiveEstimator.State state(String key) {
            AiObjectiveEstimator.State local=perGroupStates.get(key);
            return new AiObjectiveEstimator.State(ownShield,enemyShield,specialPower,
                local==null?null:local.targetDestroyed,local==null?null:local.targetHpPercent);
        }
    }
    public static final class Tick {
        public final int tick, unknownRequestInstances, specialRequests, potentialTargetFocus;
        public final long knownRequest;
        public final Pressure pressure;
        /** One request value per group; null = unresolved. Identical script × instances is the model assumption. */
        public final Map<String,Integer> requests;
        Tick(int tick,long knownRequest,int unknownRequestInstances,int specialRequests,int potentialTargetFocus,
             Pressure pressure,Map<String,Integer> requests) {
            this.tick=tick;this.knownRequest=knownRequest;this.unknownRequestInstances=unknownRequestInstances;
            this.specialRequests=specialRequests;this.potentialTargetFocus=potentialTargetFocus;this.pressure=pressure;
            this.requests=Collections.unmodifiableMap(new LinkedHashMap<>(requests));
        }
    }
    public static final class Result {
        public final long knownGeneration,maxKnownRequest;
        public final int unknownGenerationInstances,overCapacityTicks,partialPressureTicks,unknownTicks,
            simultaneousSpecialTicks,targetFocusTicks,unresolvedRequestTicks;
        public final List<Tick> timeline;
        public final List<String> warnings;
        Result(long capacity,int unknownGen,List<Tick> timeline,List<String> warnings) {
            this.knownGeneration=capacity;this.unknownGenerationInstances=unknownGen;
            long max=0;int over=0,partial=0,unknown=0,special=0,focus=0,unresolved=0;
            for(Tick t:timeline){
                max=Math.max(max,t.knownRequest);
                if(t.pressure==Pressure.OVER_CAPACITY)over++;
                if(t.pressure==Pressure.PARTIAL_PRESSURE)partial++;
                if(t.pressure==Pressure.UNKNOWN)unknown++;
                if(t.unknownRequestInstances>0)unresolved++;
                if(t.specialRequests>1)special++;
                if(t.potentialTargetFocus>1)focus++;
            }
            maxKnownRequest=max;overCapacityTicks=over;partialPressureTicks=partial;unknownTicks=unknown;
            simultaneousSpecialTicks=special;targetFocusTicks=focus;unresolvedRequestTicks=unresolved;
            this.timeline=Collections.unmodifiableList(new ArrayList<>(timeline));
            this.warnings=Collections.unmodifiableList(new ArrayList<>(warnings));
        }
    }
    /** Audit one script per exact room group; continuously advances each pointer across phases. */
    public static Result audit(List<RoomGroup> rooms,List<Phase> phases) {
        if(rooms==null||rooms.isEmpty()||rooms.size()>MAX_GROUPS||phases==null||phases.isEmpty())throw new IllegalArgumentException("Invalid audit context");
        Set<String> keys=new HashSet<>();long capacity=0;int unknownGen=0,instances=0,duration=0;
        List<String> warnings=new ArrayList<>();
        Map<String,Integer> requests=new LinkedHashMap<>();
        for(RoomGroup r:rooms){
            Objects.requireNonNull(r);
            if(!keys.add(r.key))throw new IllegalArgumentException("Duplicate group "+r.key);
            instances+=r.instances;if(instances>MAX_INSTANCES)throw new IllegalArgumentException("Too many instances");
            if(r.role==Role.GENERATOR){if(r.maxPower==null)unknownGen+=r.instances;else capacity+=(long)r.maxPower*r.instances;}
            else {
                if(r.role==Role.UNKNOWN)unknownGen+=r.instances;
                requests.put(r.key,r.initialRequest);
            }
            if(r.instances>1)warnings.add(r.name+" Lv"+r.level+": same script and initial request assumption for "+r.instances+" instances");
        }
        for(Phase p:phases){
            Objects.requireNonNull(p);duration+=p.ticks;
            if(duration>MAX_TICKS)throw new IllegalArgumentException("At most 500 total ticks");
            if(!keys.containsAll(p.perGroupStates.keySet()))throw new IllegalArgumentException("Unknown phase room binding");
        }
        List<Tick> timeline=new ArrayList<>(duration);int tick=0;
        for(Phase phase:phases) for(int step=0;step<phase.ticks;step++,tick++){
            if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
            int special=0,focus=0;
            for(RoomGroup room:rooms){
                if(room.rows.isEmpty())continue;
                Row row=room.rows.get(tick%room.rows.size());
                AiSchedulePreview.Truth truth=AiObjectiveEstimator.evaluate(row.conditionCode,row.conditionName,phase.state(room.key));
                if(truth==AiSchedulePreview.Truth.FALSE||row.validity==AiSchedulePreview.Validity.INVALID)continue;
                boolean execute=truth==AiSchedulePreview.Truth.TRUE&&row.validity==AiSchedulePreview.Validity.VALID;
                String action=row.actionCode+"|"+row.actionName;
                if(execute&&action.equals("A005|Use Special Power"))special+=room.instances;
                if(execute&&action.equals("A093|Target Enemy Shield Room"))focus+=room.instances;
                if(room.role==Role.GENERATOR)continue;
                Integer before=requests.get(room.key);
                if(action.equals("A004|Keep Current Power"))continue;
                // Scope of these known labels is non-power in this structural model, not a compatibility assertion.
                if(action.equals("A001|Set No Target")||action.equals("A005|Use Special Power")||
                   action.equals("A006|Do Not Use Special Power")||action.equals("A093|Target Enemy Shield Room"))continue;
                Integer after=room.role==Role.CONSUMER?powerAfter(action,before,room.maxPower):null;
                requests.put(room.key,execute?after:(Objects.equals(before,after)?before:null));
            }
            long known=0;int unknownReq=0;
            for(RoomGroup room:rooms){
                if(room.role==Role.GENERATOR)continue;
                Integer request=requests.get(room.key);
                if(request==null)unknownReq+=room.instances;else known+=(long)request*room.instances;
            }
            Pressure pressure=known>capacity?(unknownGen>0?Pressure.PARTIAL_PRESSURE:Pressure.OVER_CAPACITY):
                    (unknownGen>0||unknownReq>0?Pressure.UNKNOWN:Pressure.WITHIN_CAPACITY);
            timeline.add(new Tick(tick,known,unknownReq,special,focus,pressure,requests));
        }
        warnings.add("Capacity only; no actual energy allocation, priority, cooldown or game-engine predictions.");
        warnings.add("Simultaneous special-power and shield-target requests are observations, not proven conflicts or shared resource consumption.");
        return new Result(capacity,unknownGen,timeline,warnings);
    }
    private static Integer powerAfter(String action,Integer before,Integer max){
        if(action.equals("A036|Set Zero Power"))return 0;
        if(max==null)return null;
        if(action.equals("A035|Set Maximum Power"))return max;
        int fixed;
        switch(action){
            case "A037|Set Power To 1":fixed=1;break;
            case "A038|Set Power To 2":fixed=2;break;
            case "A039|Set Power To 3":fixed=3;break;
            case "A040|Set Power To 4":fixed=4;break;
            case "A041|Set Power To 5":fixed=5;break;
            case "A042|Set Power To 6":fixed=6;break;
            default:return null;
        }
        return fixed<=max?fixed:null;
    }
    private CrossRoomAiAudit(){}
}
