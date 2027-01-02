package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Iterator;
import java.util.Random;

/** Deterministic two-ship tick engine. It never invents missing weapon, HP or energy values. */
public final class ShipBattleEngine {
    public static final int TICKS_PER_SECOND=40;
    public enum EventType { AI_ROW_EXECUTED, AI_ROW_SKIPPED, AI_ROW_UNKNOWN, AI_ROW_UNSUPPORTED, ENERGY_ALLOCATED, ENERGY_UNCERTAIN, POWER_STARVED, WEAPON_READY, WEAPON_FIRED, PROJECTILE_HIT, PROJECTILE_MISSED, SHIELD_DAMAGE, DAMAGE_APPLIED, ROOM_DESTROYED, UNSUPPORTED_MECHANIC, BATTLE_FINISHED, ANDROID_SPAWNED, ANDROID_WAITING_SPACE, ROOM_REPAIRED, SHIELD_RECOVERED, EVASION_RECOVERED, CREW_DEPARTED, CREW_WAITING_SPACE, CREW_ARRIVED }
    /** Explicit estimates only; the owner has not confirmed the amount or percentage convention. */
    public enum MissileEvasion {
        UNKNOWN, POINTS_5, POINTS_6, RELATIVE_5, RELATIVE_6;
        public Double afterHit(double current){
            if(!Double.isFinite(current)||current<0||current>1)return null;
            if(current==0)return 0.0;
            if(this==UNKNOWN)return null;
            double drop=this==POINTS_5||this==RELATIVE_5?0.05:0.06;
            return this==POINTS_5||this==POINTS_6?Math.max(0,current-drop):current*(1-drop);
        }
        public Double chance(double initial,int hits){
            if(!Double.isFinite(initial)||initial<0||initial>1||hits<0)return null;
            if(hits==0)return initial;
            if(this==UNKNOWN)return null;
            double drop=this==POINTS_5||this==RELATIVE_5?0.05:0.06;
            if(this==POINTS_5||this==POINTS_6)return Math.min(1,initial+hits*drop);
            return Math.min(1,1-(1-initial)*Math.pow(1-drop,hits));
        }
    }
    public static final class Event {
        public final int tick; public final String shipId,roomId,targetRoomId,message; public final EventType type;
        Event(int tick,String shipId,String roomId,String targetRoomId,EventType type,String message) {
            this.tick=tick; this.shipId=shipId; this.roomId=roomId; this.targetRoomId=targetRoomId; this.type=type; this.message=message;
        }
    }
    public static final class Result {
        public final int ticksRun; public final String winnerShipId; public final boolean durationExpired;
        public final List<Event> events; public final List<String> limitations; public final boolean draw;
        public final long totalEvents;
        /** Internal modeled values and emitted event counts, not actual game outcomes. */
        public final ShipMetrics attackerMetrics,defenderMetrics;
        /** True if missing input, unsupported/unknown events or other modeled-state limitations were observed. */
        public final boolean partial;
        Result(int ticks,String winner,boolean durationExpired,boolean draw,List<Event> events,List<String> limitations,long totalEvents,
               ShipMetrics attackerMetrics,ShipMetrics defenderMetrics,boolean partial) {
            this.totalEvents=totalEvents;
            this.attackerMetrics=attackerMetrics;this.defenderMetrics=defenderMetrics;this.partial=partial;
            this.ticksRun=ticks; this.winnerShipId=winner; this.durationExpired=durationExpired; this.draw=draw;
            this.events=Collections.unmodifiableList(new ArrayList<>(events));
            this.limitations=Collections.unmodifiableList(new ArrayList<>(limitations));
        }
    }
    /** Observation-only summary; a known numeric value is the modeled state, even when partial=true. */
    public static final class ShipMetrics {
        public final String shipId;
        /** Null if the input/remaining value is unknown or nonfinite. Room HP sums exclude passive armor. */
        public final Double remainingHullHp,remainingShieldHp,remainingRoomHp,maxShieldHp,currentEvasion,maxEvasion;
        public final int modeledRoomCount,unknownRoomHpCount;
        /** Exact emitted counts attributed to event.shipId, independent of retained event limit. */
        public final long firedCount,hitCount,powerStarvedCount,unknownEventCount,weaponReadyCount,crewDeparted,crewArrived,crewWaiting;
        /** Counts modeled allocated power after the allocation phase, summed over observed ticks. */
        public final Long allocatedPowerTicks;
        public final long knownAllocatedPowerTicks;
        public final int energyKnownTicks,energyTotalTicks;
        public final boolean partial;
        public final List<RoomMetrics> rooms;
        public final List<EnergyManager.Sample> energyTimeline;
        public final long deficitTicks,plannedDeficitTicks,unknownBudgetTicks,emergencyTicks;
        public final EnergyManager.Advice energyAdvice;
        public final EnergyManager.PriorityAudit priorityAudit;
        public final List<String> boardingRiskRooms;public final String observedBoardingRoom;
        private ShipMetrics(RuntimeShip ship,MetricCounter counter,boolean incompleteBattle){
            shipId=ship.source.id;observedBoardingRoom=ship.boarding.observedRoomId;
            List<RuntimeRoom> risks=new ArrayList<>();
            if(ship.boarding.confirmedThreat())for(RuntimeRoom room:ship.rooms.values())
                if(!room.destroyed&&!isArmorRoom(room.source))risks.add(room);
            risks.sort(Comparator.comparingInt((RuntimeRoom r)->EnergyManager.boardingRisk(r.source.name,r.source.generatorOutput!=null)).reversed()
                .thenComparing(r->r.source.id));
            List<String> riskIds=new ArrayList<>();for(int i=0;i<Math.min(3,risks.size());i++)riskIds.add(risks.get(i).source.id);
            boardingRiskRooms=Collections.unmodifiableList(riskIds);
            remainingHullHp=knownHp(ship.hullHp);remainingShieldHp=knownHp(ship.shieldHp);maxShieldHp=ship.maxShieldHp;currentEvasion=ship.evasion;maxEvasion=ship.maxEvasion;
            int rooms=0,unknownRooms=0;double roomSum=0;List<RoomMetrics> perRoom=new ArrayList<>();List<Integer> priorities=new ArrayList<>();
            for(RuntimeRoom room:ship.rooms.values()){
                if(isArmorRoom(room.source))continue;
                perRoom.add(new RoomMetrics(room,counter.roomCounts.get(room.source.id),ship.energyStateKnown));
                if(!room.destroyed&&room.source.generatorOutput==null&&room.requestedPower!=0)
                    priorities.add(room.source.priority);
                rooms++;Double hp=knownHp(room.hp);
                if(hp==null)unknownRooms++;else roomSum+=hp;
            }
            this.rooms=Collections.unmodifiableList(perRoom);priorityAudit=EnergyManager.auditPriorities(priorities);
            List<EnergyManager.Sample> samples=new ArrayList<>(counter.samples);
            if(counter.lastSample!=null&&(samples.isEmpty()||samples.get(samples.size()-1).tick!=counter.lastSample.tick))
                samples.add(counter.lastSample);
            energyTimeline=Collections.unmodifiableList(samples);
            deficitTicks=counter.deficitTicks;plannedDeficitTicks=counter.plannedDeficitTicks;unknownBudgetTicks=counter.unknownBudgetTicks;emergencyTicks=counter.emergencyTicks;
            energyAdvice=ship.mode!=EnergyManager.Mode.LEGACY_NOMINAL?makeAdvice(ship,counter.lastSample):null;
            modeledRoomCount=rooms;unknownRoomHpCount=unknownRooms;
            remainingRoomHp=rooms>0&&unknownRooms==0?knownHp(roomSum):null;
            firedCount=counter.count(EventType.WEAPON_FIRED);hitCount=counter.count(EventType.PROJECTILE_HIT);
            powerStarvedCount=counter.count(EventType.POWER_STARVED);weaponReadyCount=counter.count(EventType.WEAPON_READY);
            crewDeparted=counter.count(EventType.CREW_DEPARTED);crewArrived=counter.count(EventType.CREW_ARRIVED);crewWaiting=counter.count(EventType.CREW_WAITING_SPACE);
            unknownEventCount=counter.unknownCount();
            knownAllocatedPowerTicks=counter.knownAllocatedPowerTicks;
            energyKnownTicks=counter.energyKnownTicks;energyTotalTicks=counter.energyTotalTicks;
            allocatedPowerTicks=energyKnownTicks==energyTotalTicks?knownAllocatedPowerTicks:null;
            partial=incompleteBattle||remainingHullHp==null||remainingShieldHp==null||remainingRoomHp==null||
                    allocatedPowerTicks==null;
        }
        private static Double knownHp(double value){return Double.isFinite(value)&&value>=0?value:null;}
    }
    private static int boardingAdjustedRequest(RuntimeShip ship,RuntimeRoom room){
        if(!ship.economyHypothesis||room.destroyed||room.source.generatorOutput!=null||room.source.maxPower<0||room.requestedPower<0)
            return room.requestedPower;
        boolean activate=ship.boarding.threat==EnergyManager.BoardingThreat.ABOARD&&EnergyManager.androidFacility(room.source.name)||
            ship.boarding.confirmedThreat()&&EnergyManager.antiTeleportFacility(room.source.name);
        return activate?room.source.maxPower:room.requestedPower;
    }
    private static EnergyManager.Request energyRequest(RuntimeRoom room,String key,RuntimeShip ship,int request){
        String name=room.source.name.toLowerCase(java.util.Locale.ROOT);
        boolean protectedSystem=room.source.weapon==null||name.contains("hangar")||name.contains("starport")||
            name.contains("shield")||name.contains("cloak")||name.contains("radar")||name.contains("engine");
        EnergyManager.State state=room.source.weapon==null?EnergyManager.State.UNKNOWN:
            room.cooldown>0?EnergyManager.State.COOLING:room.reload<0?EnergyManager.State.UNKNOWN:
            room.reload==0?EnergyManager.State.READY:EnergyManager.State.CHARGING;
        boolean boardingDefence=ship.boarding.threat==EnergyManager.BoardingThreat.ABOARD&&
            (EnergyManager.androidFacility(room.source.name)||name.contains("security"));
        BattleShipModel.ShieldConfig shield=room.source.shieldRecovery;
        boolean regenOnlyFull=shield!=null&&shield.capacityContribution!=null&&shield.capacityContribution==0&&
            (shield.restoredPerCycle!=null&&shield.restoredPerCycle>0||room.source.name.equalsIgnoreCase("Shield Capacitor"))&&ship.maxShieldHp!=null&&!ship.shieldStateInvalid&&ship.shieldHp>=ship.maxShieldHp;
        if(regenOnlyFull){protectedSystem=false;state=EnergyManager.State.IDLE_SAFE;}
        return new EnergyManager.Request(key,request,room.source.priority,state,protectedSystem,
            (!regenOnlyFull&&EnergyManager.primaryDefence(room.source.name))||boardingDefence,EnergyManager.strategicRoom(room.source.name,ship.strategy));
    }
    private static EnergyManager.Advice plan(RuntimeShip ship,boolean byId){
        List<EnergyManager.Request> requests=new ArrayList<>();int index=0;long generation=0,demand=0;
        for(RuntimeRoom room:ship.rooms.values()){
            if(room.destroyed||isArmorRoom(room.source))continue;
            if(room.source.generatorOutput!=null){
                Integer value=EnergyManager.generation(room.source.generatorOutput,room.hp,room.maxHp,false,ship.mode);
                if(value==null)return null;generation+=value;continue;
            }
            if(room.requestedPower<0||room.source.maxPower<0||room.requestedPower>room.source.maxPower||room.source.priority<1||room.source.priority>50)return null;
            int request=byId?boardingAdjustedRequest(ship,room):room.requestedPower;demand+=request;
            String label=byId?room.source.id:room.source.name+" Lv"+room.source.level+" ("+room.source.x+","+room.source.y+") #"+(++index);
            requests.add(energyRequest(room,label,ship,request));
        }
        generation=Math.min(generation,ship.energyCap);
        return demand>generation?(byId?EnergyManager.fitBudget(requests,demand-generation):EnergyManager.recommend(requests,demand-generation)):null;
    }
    private static EnergyManager.Advice makeAdvice(RuntimeShip ship,EnergyManager.Sample sample){
        return sample==null?null:plan(ship,false);
    }
    /** Event counts for one room across the entire modeled battle, not just retained log entries. */
    public static final class RoomMetrics {
        public final String label;
        public final int aiRows;
        public final long executed,skipped,unknown,powerStarved;
        public final Double remainingHp,remainingReloadTicks;
        public final Integer coolingTicks,androidOccupied;public final Double androidReloadRemaining;public final long androidSpawned,repairCombatTicks,unknownRepairTicks;public final Double repairStatSum,shieldReloadRemaining,restoredShieldHp,engineReloadRemaining;public final Double restoredEvasion;public final double repairedHp;
        public final EnergyManager.AndroidIntent androidIntent;public final List<String> androidTargetCandidates;
        public final Integer requestedPower,plannedPower,allocatedPower,priority;
        public final boolean emergencyCut;
        private RoomMetrics(RuntimeRoom room,long[] counts,boolean allocationKnown){
            label=room.source.name+" Lv"+room.source.level+" ("+room.source.x+","+room.source.y+")";
            aiRows=room.source.aiRows.size();remainingHp=ShipMetrics.knownHp(room.hp);
            remainingReloadTicks=room.source.weapon==null||room.reload<0?null:room.reload;
            coolingTicks=room.source.weapon==null?null:room.cooldown;
            androidOccupied=room.source.android==null?null:room.androidOccupied;androidReloadRemaining=room.androidReload;androidSpawned=room.androidSpawned;
            androidIntent=room.source.android==null?null:EnergyManager.androidIntent(room.source.android.role);
            androidTargetCandidates=Collections.unmodifiableList(new ArrayList<>(room.androidTargets));
            repairStatSum=room.repairSum;repairedHp=room.repairedHp;
            repairCombatTicks=room.repairCombatTicks;unknownRepairTicks=room.unknownRepairTicks;shieldReloadRemaining=room.shieldReload;restoredShieldHp=room.shieldRestoredUnknown?null:room.shieldRestored;engineReloadRemaining=room.engineReload;restoredEvasion=room.evasionRestoredUnknown?null:room.evasionRestored;
            priority=room.source.generatorOutput==null&&room.source.priority>=1&&room.source.priority<=50?room.source.priority:null;
            requestedPower=room.source.generatorOutput==null&&room.requestedPower>=0?room.requestedPower:null;
            plannedPower=room.source.generatorOutput==null&&room.plannedPower>=0?room.plannedPower:null;
            emergencyCut=room.emergencyCut;
            allocatedPower=room.source.generatorOutput==null&&allocationKnown?room.allocated:null;
            executed=count(counts,EventType.AI_ROW_EXECUTED);skipped=count(counts,EventType.AI_ROW_SKIPPED);
            unknown=count(counts,EventType.AI_ROW_UNKNOWN)+count(counts,EventType.AI_ROW_UNSUPPORTED);
            powerStarved=count(counts,EventType.POWER_STARVED);
        }
        private static long count(long[] counts,EventType type){return counts==null?0:counts[type.ordinal()];}
    }
    private static final class MetricCounter {
        final long[] eventCounts=new long[EventType.values().length];
        final Map<String,long[]> roomCounts=new HashMap<>();
        long knownAllocatedPowerTicks,lastEnergyUncertain;
        int energyKnownTicks,energyTotalTicks;
        long deficitTicks,plannedDeficitTicks,unknownBudgetTicks,emergencyTicks;
        final List<EnergyManager.Sample> samples=new ArrayList<>();
        EnergyManager.Sample lastSample;
        int stride=1;
        long count(EventType type){return eventCounts[type.ordinal()];}
        long unknownCount(){return count(EventType.AI_ROW_UNKNOWN)+count(EventType.AI_ROW_UNSUPPORTED)+
            count(EventType.ENERGY_UNCERTAIN)+count(EventType.UNSUPPORTED_MECHANIC);}
        /** ENERGY_UNCERTAIN may be emitted for equal-priority contention even if the engine flag stays true. */
        void sampleEnergy(RuntimeShip ship){
            energyTotalTicks++;
            long uncertain=count(EventType.ENERGY_UNCERTAIN);
            Long allocated=null;
            if(ship.energyStateKnown&&uncertain==lastEnergyUncertain){
                long sum=0;for(RuntimeRoom room:ship.rooms.values())sum+=room.allocated;
                knownAllocatedPowerTicks+=sum;allocated=sum;energyKnownTicks++;
            }
            if(ship.mode!=EnergyManager.Mode.LEGACY_NOMINAL){
                lastSample=new EnergyManager.Sample(energyTotalTicks-1,ship.knownGeneration,ship.generationMin,ship.generationMax,ship.knownDemand,ship.knownPlannedDemand,allocated);
                if(lastSample.tick%stride==0)samples.add(lastSample);
                if(lastSample.deficit==null)unknownBudgetTicks++;
                else if(lastSample.deficit>0)deficitTicks++;
                if(lastSample.plannedDeficit!=null&&lastSample.plannedDeficit>0)plannedDeficitTicks++;
                if(ship.emergencyThisTick)emergencyTicks++;
            }
            lastEnergyUncertain=uncertain;
        }
    }
    /** Append-only diagnostic log; the engine never consumes earlier events. */
    private static final class EventLog extends ArrayList<Event> {
        final int limit;
        long total;
        final String attackerId,defenderId;
        final MetricCounter attackerMetrics=new MetricCounter(),defenderMetrics=new MetricCounter();
        EventLog(int limit,String attackerId,String defenderId) {
            this.limit=limit;this.attackerId=attackerId;this.defenderId=defenderId;
        }
        @Override public boolean add(Event event) {
            total++;
            MetricCounter counter=attackerId.equals(event.shipId)?attackerMetrics:
                    defenderId.equals(event.shipId)?defenderMetrics:null;
            if(counter!=null){
                counter.eventCounts[event.type.ordinal()]++;
                switch(event.type){
                    case AI_ROW_EXECUTED: case AI_ROW_SKIPPED: case AI_ROW_UNKNOWN: case AI_ROW_UNSUPPORTED: case POWER_STARVED:
                        counter.roomCounts.computeIfAbsent(event.roomId,k->new long[counter.eventCounts.length])[event.type.ordinal()]++;
                        break;
                    default: break;
                }
            }
            if (size()<limit) super.add(event);
            return true;
        }
    }
    private static final class PendingProjectile {
        final String attackerShipId,sourceRoomId,targetRoomId; final int impactTick; final Double damage,hullDamage,shieldDamage,apDamage;
        final Double hitChance; final boolean bypassShield,explicitDroneAttack,explicitMissileAttack;
        PendingProjectile(String a,String s,String t,int impact,Double damage,Double apDamage,Double hullDamage,Double shieldDamage,
                          boolean bypassShield,Double chance,boolean explicitDroneAttack,boolean explicitMissileAttack) {
            attackerShipId=a;sourceRoomId=s;targetRoomId=t;impactTick=impact;this.damage=damage;this.apDamage=apDamage;
            this.hullDamage=hullDamage;this.shieldDamage=shieldDamage;this.bypassShield=bypassShield;hitChance=chance;this.explicitDroneAttack=explicitDroneAttack;this.explicitMissileAttack=explicitMissileAttack;
        }
    }
    private static final class RuntimeRoom {
        Double repairSum,crewBonus;int assignedCrew;
        final BattleShipModel.Room source; double hp,maxHp,reload; int allocated,cooldown,requestedPower,plannedPower,aiPointer; String targetRoomId; boolean destroyed,emergencyCut,androidWaiting,shieldRestoredUnknown,evasionRestoredUnknown;Double androidReload;int androidOccupied;long androidSpawned,repairCombatTicks,unknownRepairTicks;double repairedHp,shieldRestored,evasionRestored;Double shieldReload,engineReload;List<String> androidTargets=Collections.emptyList();
        RuntimeRoom(BattleShipModel.Room room) { source=room;repairSum=room.repair==null?null:room.repair.repairStatSum;assignedCrew=room.repair==null?-1:room.repair.friendlyCrew;crewBonus=room.crewReloadStatSum; hp=room.hitPoints==null?-1.0:room.hitPoints.doubleValue();
            maxHp=room.maxHitPoints==null?-1.0:room.maxHitPoints.doubleValue();destroyed=hp==0;
            reload=room.weapon==null?0:(room.weapon.initialReloadTicks==null?-1:room.weapon.initialReloadTicks);
            if(room.android!=null){androidReload=(double)room.android.initialRemaining;androidOccupied=room.android.occupied;}
            if(room.shieldRecovery!=null&&room.shieldRecovery.restoredPerCycle!=null&&room.shieldRecovery.restoredPerCycle>0)shieldReload=(double)room.shieldRecovery.initialRemaining;
            if(room.engineRecovery!=null&&room.engineRecovery.restoredPerCycle!=null&&room.engineRecovery.restoredPerCycle>0)engineReload=(double)room.engineRecovery.initialRemaining;
            cooldown=0; requestedPower=room.requestedPower;plannedPower=requestedPower;targetRoomId=room.targetRoomId; }
    }
    private static final class RuntimeShip {
        final BattleShipModel source; final Map<String,RuntimeRoom> rooms=new LinkedHashMap<>();
        Boolean specialPowerAvailable; boolean energyStateKnown=true,allocationHistoryUncertain,emergencyThisTick,shieldStateInvalid; double hullHp,shieldHp,initialShieldHp;Double maxShieldHp;final Double fullShieldCapacity;Double evasion,maxEvasion;final Double fullEvasion;final boolean evasionModel;
        Long knownGeneration,generationMin,generationMax,knownDemand,knownPlannedDemand;
        final EnergyManager.Mode mode;
        final int energyCap;final boolean economyHypothesis;final EnergyManager.Strategy strategy;final MissileEvasion missileEvasion;final EnergyManager.BoardingObservation boarding;int missileHits;
        RuntimeShip(BattleShipModel ship,EnergyManager.Mode mode,int energyCap,boolean economyHypothesis,EnergyManager.Strategy strategy,MissileEvasion missileEvasion,EnergyManager.BoardingObservation boarding) { source=ship;this.boarding=java.util.Objects.requireNonNull(boarding);this.strategy=java.util.Objects.requireNonNull(strategy);this.missileEvasion=java.util.Objects.requireNonNull(missileEvasion);this.mode=mode;this.energyCap=energyCap;this.economyHypothesis=economyHypothesis;specialPowerAvailable=ship.flags.specialPowerAvailable;
            hullHp=ship.hullHp==null?-1.0:ship.hullHp.doubleValue();
            shieldHp=ship.shield==null || ship.shield.currentHp==null?-1.0:ship.shield.currentHp.doubleValue();
            initialShieldHp=shieldHp;
            Double full=ship.shield==null?null:ship.shield.maxHp;
            if(full==null){
                double sum=0;boolean any=false,complete=true;
                for(BattleShipModel.Room r:ship.rooms)if(EnergyManager.shieldFacility(r.name)){
                    any=true;if(r.shieldRecovery==null||r.shieldRecovery.capacityContribution==null){complete=false;break;}
                    sum+=r.shieldRecovery.capacityContribution;
                }
                if(any&&complete)full=sum;
            }
            fullShieldCapacity=full;maxShieldHp=full;
            if(full!=null&&shieldHp>full){shieldHp=-1;shieldStateInvalid=true;}
            Double fullDodge=ship.evasion==null?null:ship.evasion.max;
            evasion=ship.evasion==null?null:ship.evasion.current;
            boolean hasConfig=false,completeEngine=true;double contribution=0;
            for(BattleShipModel.Room r:ship.rooms)if(EnergyManager.engineFacility(r.name)){
                if(r.engineRecovery!=null){hasConfig=true;if(r.engineRecovery.contribution!=null)contribution+=r.engineRecovery.contribution;else completeEngine=false;}
                else completeEngine=false;
            }
            if(hasConfig&&completeEngine&&(fullDodge==null||fullDodge>=1&&contribution>=1))fullDodge=contribution;
            fullEvasion=fullDodge;maxEvasion=fullDodge==null?null:Math.min(1,fullDodge);
            if(evasion!=null&&maxEvasion!=null&&evasion>maxEvasion)evasion=null;
            evasionModel=hasConfig||fullDodge!=null||evasion!=null;
            for (BattleShipModel.Room room:ship.rooms) rooms.put(room.id,new RuntimeRoom(room));
            if(!boarding.observedRoomId.isEmpty()&&!rooms.containsKey(boarding.observedRoomId))
                throw new IllegalArgumentException("Observed boarding room not in ship snapshot");
        }
    }

    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int energyCap) {
        return simulate(attacker,defender,durationTicks,energyCap,Integer.MAX_VALUE);
    }
    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int energyCap,int eventLimit) {
        return simulate(attacker,defender,durationTicks,energyCap,eventLimit,EnergyManager.Mode.LEGACY_NOMINAL,false,EnergyManager.Strategy.PRIORITY,EnergyManager.Strategy.PRIORITY,MissileEvasion.UNKNOWN,unknownBoarding(),unknownBoarding());
    }
    /** Current PSS1 cap; explicitly isolated sandbox may explore values beyond it. */
    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int eventLimit,EnergyManager.Mode mode) {
        return simulate(attacker,defender,durationTicks,eventLimit,mode,false,true);
    }
    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int eventLimit,EnergyManager.Mode mode,boolean uncappedHypothesis) {
        return simulate(attacker,defender,durationTicks,eventLimit,mode,uncappedHypothesis,true);
    }
    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int eventLimit,EnergyManager.Mode mode,boolean uncappedHypothesis,boolean economyHypothesis) {
        return simulate(attacker,defender,durationTicks,eventLimit,mode,uncappedHypothesis,economyHypothesis,EnergyManager.Strategy.PRIORITY,EnergyManager.Strategy.PRIORITY);
    }
    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int eventLimit,EnergyManager.Mode mode,boolean uncappedHypothesis,boolean economyHypothesis,EnergyManager.Strategy attackerStrategy,EnergyManager.Strategy defenderStrategy) {
        return simulate(attacker,defender,durationTicks,eventLimit,mode,uncappedHypothesis,economyHypothesis,attackerStrategy,defenderStrategy,MissileEvasion.UNKNOWN);
    }
    private static EnergyManager.BoardingObservation unknownBoarding(){
        return new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.UNKNOWN,"");
    }
    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int eventLimit,EnergyManager.Mode mode,boolean uncappedHypothesis,boolean economyHypothesis,EnergyManager.Strategy attackerStrategy,EnergyManager.Strategy defenderStrategy,MissileEvasion missileEvasion) {
        return simulate(attacker,defender,durationTicks,eventLimit,mode,uncappedHypothesis,economyHypothesis,attackerStrategy,defenderStrategy,missileEvasion,unknownBoarding(),unknownBoarding());
    }
    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int eventLimit,EnergyManager.Mode mode,boolean uncappedHypothesis,boolean economyHypothesis,EnergyManager.Strategy attackerStrategy,EnergyManager.Strategy defenderStrategy,MissileEvasion missileEvasion,EnergyManager.BoardingObservation attackerBoarding,EnergyManager.BoardingObservation defenderBoarding) {
        if(mode==null||mode==EnergyManager.Mode.LEGACY_NOMINAL)throw new IllegalArgumentException("Select a current energy policy");
        if(uncappedHypothesis&&mode!=EnergyManager.Mode.LINEAR_HYPOTHESIS)
            throw new IllegalArgumentException("Only explicit sandbox hypothesis can exceed current game cap");
        return simulate(attacker,defender,durationTicks,uncappedHypothesis?Integer.MAX_VALUE:EnergyManager.CURRENT_GAME_CAP,eventLimit,mode,economyHypothesis,attackerStrategy,defenderStrategy,missileEvasion,attackerBoarding,defenderBoarding);
    }
    public Result simulateWithCrewTransfers(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int eventLimit,EnergyManager.Mode mode,boolean uncappedHypothesis,boolean economyHypothesis,EnergyManager.Strategy attackerStrategy,EnergyManager.Strategy defenderStrategy,MissileEvasion missileEvasion,EnergyManager.BoardingObservation attackerBoarding,EnergyManager.BoardingObservation defenderBoarding,List<CrewTransferPlan> attackerTransfers,List<CrewTransferPlan> defenderTransfers){
        if(mode==null||mode==EnergyManager.Mode.LEGACY_NOMINAL||uncappedHypothesis&&mode!=EnergyManager.Mode.LINEAR_HYPOTHESIS)
            throw new IllegalArgumentException("Select a current valid energy policy");
        return simulate(attacker,defender,durationTicks,uncappedHypothesis?Integer.MAX_VALUE:EnergyManager.CURRENT_GAME_CAP,eventLimit,mode,economyHypothesis,attackerStrategy,defenderStrategy,missileEvasion,attackerBoarding,defenderBoarding,attackerTransfers,defenderTransfers);
    }
    private Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int energyCap,int eventLimit,EnergyManager.Mode mode,boolean economyHypothesis,EnergyManager.Strategy attackerStrategy,EnergyManager.Strategy defenderStrategy,MissileEvasion missileEvasion,EnergyManager.BoardingObservation attackerBoarding,EnergyManager.BoardingObservation defenderBoarding) {
        return simulate(attacker,defender,durationTicks,energyCap,eventLimit,mode,economyHypothesis,attackerStrategy,defenderStrategy,missileEvasion,attackerBoarding,defenderBoarding,Collections.emptyList(),Collections.emptyList());
    }
    private Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int energyCap,int eventLimit,EnergyManager.Mode mode,boolean economyHypothesis,EnergyManager.Strategy attackerStrategy,EnergyManager.Strategy defenderStrategy,MissileEvasion missileEvasion,EnergyManager.BoardingObservation attackerBoarding,EnergyManager.BoardingObservation defenderBoarding,List<CrewTransferPlan> attackerTransfers,List<CrewTransferPlan> defenderTransfers) {
        if (eventLimit<0) throw new IllegalArgumentException("Negative event limit");
        if (attacker==null || defender==null) throw new IllegalArgumentException("Both ship snapshots are required");
        if (attacker.id.equals(defender.id)) throw new IllegalArgumentException("Attacker and defender must be different ships");
        if (durationTicks<1 || durationTicks>40*60*30) throw new IllegalArgumentException("Battle duration must be between 1 tick and 30 minutes");
        if (energyCap<1) throw new IllegalArgumentException("Energy cap must be positive");
        RuntimeShip a=new RuntimeShip(attacker,mode,energyCap,economyHypothesis,attackerStrategy,missileEvasion,attackerBoarding), d=new RuntimeShip(defender,mode,energyCap,economyHypothesis,defenderStrategy,missileEvasion,defenderBoarding);
        EventLog events=new EventLog(eventLimit,attacker.id,defender.id); List<String> limitations=new ArrayList<>();
        List<TransferState> leftTransfers=transferStates(a,attackerTransfers),rightTransfers=transferStates(d,defenderTransfers);
        if(!leftTransfers.isEmpty()||!rightTransfers.isEmpty())limitations.add("Explicit timed crew transfers: route arrival estimate, stationary repair/reload contribution and slot waiting only; crew AI, combat damage to crew and route changes not modeled.");
        events.attackerMetrics.stride=events.defenderMetrics.stride=Math.max(1,(durationTicks+63)/64);
        if(mode==EnergyManager.Mode.LINEAR_HYPOTHESIS)
            limitations.add("Explicit half-up reactor tie and proportional partial-power reload hypothesis; not measured game formulas.");
        if(mode!=EnergyManager.Mode.LEGACY_NOMINAL&&energyCap>EnergyManager.CURRENT_GAME_CAP)
            limitations.add("Uncapped sandbox: exceeds current PSS1 50-power limit; not a current-game simulation.");
        if(missileEvasion!=MissileEvasion.UNKNOWN)limitations.add("Explicit missile evasion-loss hypothesis: "+missileEvasion+"; not a measured game formula.");
        if(attackerBoarding.confirmedThreat()||defenderBoarding.confirmedThreat())
            limitations.add("Explicit boarding observation: android/anti-teleport activation and detected conditions only; crew movement/combat not modeled.");
        if(economyHypothesis)limitations.add("Explicit economy coordinator hypothesis: temporary reductions to AI requests, not actual game AI or saved script changes.");
        boolean[] unknown={false};
        List<PendingProjectile> projectiles=new ArrayList<>();
        Random hitRandom=new Random((attacker.id+"|"+defender.id).hashCode());
        validateShipData(a,limitations); validateShipData(d,limitations);
        for (int tick=0;tick<durationTicks;tick++) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            resolveProjectiles(projectiles,a,d,tick,events,hitRandom);
            advanceCrewTransfers(a,leftTransfers,tick,events,unknown);advanceCrewTransfers(d,rightTransfers,tick,events,unknown);
            advanceRepairs(a,tick,events,unknown);advanceRepairs(d,tick,events,unknown);
            executeAiRows(a,d,tick,events,unknown); executeAiRows(d,a,tick,events,unknown);
            allocateEnergy(a,energyCap,tick,events,unknown); allocateEnergy(d,energyCap,tick,events,unknown);
            updateShieldCapacity(a,tick,events,unknown);updateShieldCapacity(d,tick,events,unknown);
            updateEngineCapacity(a,tick,events,unknown);updateEngineCapacity(d,tick,events,unknown);
            events.attackerMetrics.sampleEnergy(a);events.defenderMetrics.sampleEnergy(d);
            advanceAndroids(a,tick,events,unknown);advanceAndroids(d,tick,events,unknown);
            advanceShields(a,tick,events,unknown);advanceShields(d,tick,events,unknown);
            advanceEngines(a,tick,events,unknown);advanceEngines(d,tick,events,unknown);
            fireReadyWeapons(a,d,tick,events,unknown,projectiles); fireReadyWeapons(d,a,tick,events,unknown,projectiles);
            resolveProjectiles(projectiles,a,d,tick,events,hitRandom);
            updateShieldCapacity(a,tick,events,unknown);updateShieldCapacity(d,tick,events,unknown);
            updateEngineCapacity(a,tick,events,unknown);updateEngineCapacity(d,tick,events,unknown);
            if(a.hullHp>=0 && d.hullHp>=0 && (a.hullHp<=0 || d.hullHp<=0)) {
                boolean aDead=a.hullHp<=0, dDead=d.hullHp<=0;
                String winner=aDead?(dDead?null:d.source.id):(dDead?a.source.id:null);
                boolean draw=aDead && dDead;
                events.add(new Event(tick,"","","",EventType.BATTLE_FINISHED,draw?"Both hulls destroyed.":"Winner: "+winner));
                return finish(tick+1,winner,false,draw,events,limitations,unknown[0],a,d);
            }
        }
        if (unknown[0]) limitations.add("Часть боевых механик пропущена: для них отсутствуют подтверждённые значения.");
        if(a.hullHp<0||d.hullHp<0||!Double.isFinite(a.hullHp)||!Double.isFinite(d.hullHp))
            limitations.add("Условие победы не рассчитывается: отсутствуют точные значения Hull HP обоих кораблей.");
        events.add(new Event(durationTicks,"","","",EventType.BATTLE_FINISHED,"Достигнут лимит времени симуляции; победитель не определён."));
        return finish(durationTicks,null,true,false,events,limitations,unknown[0],a,d);
    }

    private static Result finish(int ticks,String winner,boolean durationExpired,boolean draw,EventLog events,
                                 List<String> limitations,boolean unknown,RuntimeShip a,RuntimeShip d){
        boolean incomplete=unknown||!limitations.isEmpty()||events.attackerMetrics.unknownCount()>0||
                events.defenderMetrics.unknownCount()>0;
        ShipMetrics left=new ShipMetrics(a,events.attackerMetrics,incomplete);
        ShipMetrics right=new ShipMetrics(d,events.defenderMetrics,incomplete);
        return new Result(ticks,winner,durationExpired,draw,events,limitations,events.total,left,right,left.partial||right.partial);
    }

    private static void validateShipData(RuntimeShip ship,List<String> limitations) {
        if (ship.source.hullHp==null) limitations.add(ship.source.name+": Hull HP неизвестно; победитель не может быть определён по Direct Hull Damage.");
        if (ship.rooms.isEmpty()) limitations.add(ship.source.name+": макет не содержит отсеков.");
        for (RuntimeRoom room:ship.rooms.values()) {
            if (!isArmorRoom(room.source)) {
                if (room.source.hitPoints==null) limitations.add(ship.source.name+" / "+room.source.name+": HP неизвестно; уничтожение отсека не рассчитывается.");
                if (room.source.adjacentArmorBlocks==null) limitations.add(ship.source.name+" / "+room.source.name+": adjacent armor geometry unknown.");
                else if (room.source.adjacentArmorBlocks>0 && room.source.armorPerBlock==null)
                    limitations.add(ship.source.name+" / "+room.source.name+": armor per block unknown for this level.");
            }
            if (room.requestedPower<0 && room.source.generatorOutput==null) limitations.add(ship.source.name+" / "+room.source.name+": роль/мощность неизвестна.");
            if (room.source.weapon!=null && room.source.weapon.damage==null && room.source.weapon.apDamage==null
                    && room.source.weapon.hullDamage==null && room.source.weapon.shieldDamage==null)
                limitations.add(ship.source.name+" / "+room.source.name+": system/hull damage неизвестен; попадание не наносит расчётный урон.");
        }
    }

    private static void resolveProjectiles(List<PendingProjectile> projectiles,RuntimeShip a,RuntimeShip b,int tick,
                                           List<Event> events,Random random) {
        Iterator<PendingProjectile> iterator=projectiles.iterator();
        while(iterator.hasNext()) {
            PendingProjectile projectile=iterator.next(); if(projectile.impactTick>tick)continue;
            RuntimeShip defender=projectile.attackerShipId.equals(a.source.id)?b:a;
            RuntimeRoom target=defender.rooms.get(projectile.targetRoomId);
            Double chance=projectile.hitChance;
            if(projectile.explicitMissileAttack){
                if(defender.evasionModel)chance=defender.evasion==null?null:1-defender.evasion;
                else if(chance!=null)chance=defender.missileEvasion.chance(chance,defender.missileHits);
            }
            if(!projectile.explicitDroneAttack&&Boolean.TRUE.equals(defender.source.flags.ownCloakActive)) {
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.PROJECTILE_MISSED,"Active ship Cloak caused the incoming projectile to miss."));
            } else if(!projectile.explicitDroneAttack&&defender.source.flags.ownCloakActive==null && !Boolean.FALSE.equals(defender.source.flags.ownHasCloak)) {
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.UNSUPPORTED_MECHANIC,"Projectile impact unresolved: defender Cloak presence/activity is unknown."));
            } else if(chance==null){
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                    EventType.UNSUPPORTED_MECHANIC,"Missile hit probability unresolved after earlier hit: evasion loss amount is not confirmed."));
            } else if(random.nextDouble()>chance) {
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.PROJECTILE_MISSED,"Projectile missed using the supplied hit chance."));
            } else {
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.PROJECTILE_HIT,"Projectile reached the ship."));
                if(projectile.explicitMissileAttack){
                    defender.missileHits++;
                    if(defender.evasionModel&&defender.evasion!=null)defender.evasion=defender.missileEvasion.afterHit(defender.evasion);
                }
                Boolean shieldActive=shieldActive(defender);
                if(!projectile.bypassShield && shieldActive==null) {
                    events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                            EventType.UNSUPPORTED_MECHANIC,"Shield state unknown; projectile damage channels unresolved."));
                } else if(!projectile.bypassShield && Boolean.TRUE.equals(shieldActive)) {
                    if(defender.shieldHp<0 || projectile.shieldDamage==null) {
                        events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                                EventType.UNSUPPORTED_MECHANIC,"Active shield requires exact current shield HP and projectile shield damage."));
                    } else {
                        defender.shieldHp=Math.max(0.0,defender.shieldHp-projectile.shieldDamage);
                        events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                                EventType.SHIELD_DAMAGE,"Shield damage "+projectile.shieldDamage+"; shield HP "+defender.shieldHp+"."));
                    }
                } else {
                if(projectile.damage!=null && target!=null && !target.destroyed && target.hp>=0) {
                    Double appliedDamage=projectile.damage;
                    if(target.source.adjacentArmorBlocks==null) {
                        appliedDamage=null;
                        events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                                EventType.UNSUPPORTED_MECHANIC,"Adjacent armor geometry is unknown; System Damage was not applied."));
                    } else if(target.source.adjacentArmorBlocks>0) {
                        if(!defender.source.flags.applyCommunityArmorFormula || target.source.armorPerBlock==null) {
                            appliedDamage=null;
                            events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                                    EventType.UNSUPPORTED_MECHANIC,"Armored target requires known per-block armor and explicit community formula opt-in."));
                        } else {
                            double armor=target.source.adjacentArmorBlocks*target.source.armorPerBlock;
                            appliedDamage=projectile.damage*100.0/(100.0+armor);
                        }
                    }
                    if(appliedDamage!=null) {
                        target.hp=Math.max(0.0,target.hp-appliedDamage);
                        String detail="System damage "+appliedDamage+"; target HP "+target.hp+".";
                        if(target.source.adjacentArmorBlocks>0) detail+=" Community armor approximation applied (A="+
                                (target.source.adjacentArmorBlocks*target.source.armorPerBlock)+").";
                        events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                                EventType.DAMAGE_APPLIED,detail));
                        if(target.hp<=0.0000001) { target.destroyed=true; events.add(new Event(tick,projectile.attackerShipId,
                                projectile.sourceRoomId,projectile.targetRoomId,EventType.ROOM_DESTROYED,"Room destroyed.")); }
                    }
                } else if(projectile.damage!=null) {
                    events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                            EventType.UNSUPPORTED_MECHANIC,"Projectile still arrived, but the locked room is destroyed or its HP is unknown."));
                }
                if(projectile.apDamage!=null && target!=null && !target.destroyed && target.hp>=0) {
                    target.hp=Math.max(0.0,target.hp-projectile.apDamage);
                    events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                            EventType.DAMAGE_APPLIED,"AP damage "+projectile.apDamage+"; target HP "+target.hp+" (armor bypass)."));
                    if(target.hp<=0.0000001) { target.destroyed=true; events.add(new Event(tick,projectile.attackerShipId,
                            projectile.sourceRoomId,projectile.targetRoomId,EventType.ROOM_DESTROYED,"Room destroyed by AP damage.")); }
                } else if(projectile.apDamage!=null) {
                    events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                            EventType.UNSUPPORTED_MECHANIC,"AP damage could not be applied because target room is destroyed or HP is unknown."));
                }
                if(projectile.hullDamage!=null && defender.hullHp>=0) {
                    defender.hullHp=Math.max(0.0,defender.hullHp-projectile.hullDamage);
                    events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                            EventType.DAMAGE_APPLIED,"Direct hull damage "+projectile.hullDamage+"; hull HP "+defender.hullHp+"."));
                }
                }
            }
            iterator.remove();
        }
    }

    private static void executeAiRows(RuntimeShip ship,RuntimeShip enemy,int tick,List<Event> events,boolean[] unknown) {
        for (RuntimeRoom room:ship.rooms.values()) {
            List<BattleShipModel.AiRow> rows=room.source.aiRows;
            if (rows.isEmpty()||(room.destroyed&&ship.mode!=EnergyManager.Mode.LEGACY_NOMINAL)) continue;
            BattleShipModel.AiRow row=rows.get(room.aiPointer%rows.size());
            room.aiPointer=(room.aiPointer+1)%rows.size();
            Boolean condition=evaluateCondition(row.conditionCode,ship,room,enemy);
            if (condition==null) {
                unknown[0]=true; events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_UNKNOWN,
                        "AI row "+(row.order+1)+": Condition "+row.conditionCode+" требует неизвестного battle state."));
                continue;
            }
            if (!condition) {
                events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_SKIPPED,
                        "AI row "+(row.order+1)+": Condition=false."));
                continue;
            }
            String outcome=executeAction(row.actionCode,room,ship,enemy);
            if (outcome==null) {
                unknown[0]=true; events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_UNSUPPORTED,
                        "AI row "+(row.order+1)+": Action "+row.actionCode+" не поддержан или не хватает точных параметров."));
            } else events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_EXECUTED,
                    "AI row "+(row.order+1)+" "+row.conditionCode+" → "+row.actionCode+": "+outcome));
        }
    }

    private static Boolean evaluateCondition(String code,RuntimeShip ship,RuntimeRoom room,RuntimeShip enemy) {
        BattleShipModel.BattleFlags flags=ship.source.flags;
        boolean current=ship.mode!=EnergyManager.Mode.LEGACY_NOMINAL;
        Boolean ownShield=current?shieldActive(ship):flags.ownShieldActive;
        Boolean enemyShield=current?shieldActive(enemy):flags.enemyShieldActive;
        Double ownShieldPercent=current?shieldPercent(ship):flags.ownShieldPercent;
        Double enemyShieldPercent=current?shieldPercent(enemy):flags.enemyShieldPercent;
        RuntimeRoom target=room.targetRoomId.isEmpty()?null:enemy.rooms.get(room.targetRoomId);
        switch(code) {
            case "C001": return true;
            case "C264": return ship.boarding.shipEnemyCrew();
            case "C263": {Boolean known=ship.boarding.shipEnemyCrew();return known==null?null:!known;}
            case "C151": return ship.boarding.roomEnemyCrew(room.source.id);
            case "C152": {Boolean known=ship.boarding.roomEnemyCrew(room.source.id);return known==null?null:!known;}
            case "C065": return ship.specialPowerAvailable==null?null:!ship.specialPowerAvailable;
            case "C066": return ship.specialPowerAvailable;
            case "C261": return flags.ownHasCloak;
            case "C262": return flags.ownHasCloak==null?null:!flags.ownHasCloak;
            case "C326": return ownShield==null?null:!ownShield;
            case "C327": return ownShield;
            case "C328": return ownShieldPercent==null?null:ownShieldPercent<=25;
            case "C329": return ownShieldPercent==null?null:ownShieldPercent>25;
            case "C330": return ownShieldPercent==null?null:ownShieldPercent<=50;
            case "C331": return ownShieldPercent==null?null:ownShieldPercent>50;
            case "C332": return ownShieldPercent==null?null:ownShieldPercent<=75;
            case "C333": return ownShieldPercent==null?null:ownShieldPercent>75;
            case "C334": return ownShieldPercent==null?null:ownShieldPercent<100;
            case "C335": return ownShieldPercent==null?null:ownShieldPercent>=100;
            case "C545": return flags.enemyHasCloak;
            case "C546": return flags.enemyHasCloak==null?null:!flags.enemyHasCloak;
            case "C601": return enemyShield==null?null:!enemyShield;
            case "C602": return enemyShield;
            case "C603": return enemyShieldPercent==null?null:enemyShieldPercent<=25;
            case "C604": return enemyShieldPercent==null?null:enemyShieldPercent>25;
            case "C605": return enemyShieldPercent==null?null:enemyShieldPercent<=50;
            case "C606": return enemyShieldPercent==null?null:enemyShieldPercent>50;
            case "C607": return enemyShieldPercent==null?null:enemyShieldPercent<=75;
            case "C608": return enemyShieldPercent==null?null:enemyShieldPercent>75;
            case "C609": return enemyShieldPercent==null?null:enemyShieldPercent<100;
            case "C610": return enemyShieldPercent==null?null:enemyShieldPercent>=100;
            case "C085": return allEnemyRoomsState(enemy,true);
            case "C086": return allEnemyRoomsState(enemy,false);
            case "C105": return target==null || target.hp<0?null:target.hp>0;
            case "C106": return targetPercent(target,25,true);
            case "C107": return targetPercent(target,25,false);
            case "C108": return targetPercent(target,50,true);
            case "C109": return targetPercent(target,50,false);
            case "C110": return targetPercent(target,75,true);
            case "C111": return targetPercent(target,75,false);
            case "C112": return targetPercent(target,100,false);
            case "C113": return targetFull(target);
            case "C088": return target==null?null:matchesCategory(target.source,"superweapon");
            case "C089": return target==null?null:!matchesCategory(target.source,"superweapon");
            case "C142": return room.source.weapon==null?null:room.cooldown<=0;
            case "C143": return room.source.weapon==null?null:room.cooldown>0;
            case "C144": return cooldownPercent(room,25,true);
            case "C145": return cooldownPercent(room,25,false);
            case "C146": return cooldownPercent(room,50,true);
            case "C147": return cooldownPercent(room,50,false);
            case "C148": return cooldownPercent(room,75,true);
            case "C149": return cooldownPercent(room,75,false);
            case "C157": return room.hp<0?null:room.destroyed || room.hp<=0;
            case "C158": return room.hp<0?null:room.hp>0;
            case "C159": return currentRoomPercent(room,25,true);
            case "C160": return currentRoomPercent(room,25,false);
            case "C161": return currentRoomPercent(room,50,true);
            case "C162": return currentRoomPercent(room,50,false);
            case "C163": return currentRoomPercent(room,75,true);
            case "C164": return currentRoomPercent(room,75,false);
            case "C165": return currentRoomPercent(room,100,false);
            case "C166": return currentRoomFull(room);
            case "C180": return room.source.weapon==null?null:(room.reload<0?null:room.reload>0);
            case "C181": return room.source.weapon==null?null:(room.reload<0?null:room.reload==0);
            default: return null;
        }
    }

    private static boolean isArmorRoom(BattleShipModel.Room room) {
        String name=(room.name+" "+room.type).toLowerCase(java.util.Locale.ROOT);
        return name.contains("armor") || name.contains("armour") || name.contains("брон");
    }

    private static Boolean allEnemyRoomsState(RuntimeShip enemy,boolean undamaged) {
        if(enemy.rooms.isEmpty())return false;
        for(RuntimeRoom room:enemy.rooms.values()) {
            if(isArmorRoom(room.source))continue;
            if(room.hp<0 || room.maxHp<=0)return null;
            if(undamaged && room.hp<room.maxHp)return false;
            if(!undamaged && room.hp>0)return false;
        }
        return true;
    }

    private static Boolean currentRoomPercent(RuntimeRoom room,double threshold,boolean lessOrEqual) {
        if(room.hp<0 || room.maxHp<=0)return null;
        double percent=room.hp*100.0/room.maxHp; return lessOrEqual?percent<=threshold:percent>threshold;
    }
    private static Boolean currentRoomFull(RuntimeRoom room) {
        if(room.hp<0 || room.maxHp<=0)return null; return room.hp>=room.maxHp;
    }
    private static Boolean targetPercent(RuntimeRoom target,double threshold,boolean lessOrEqual) {
        if(target==null || target.hp<0 || target.maxHp<=0)return null;
        double percent=target.hp*100.0/target.maxHp; return lessOrEqual?percent<=threshold:percent>threshold;
    }
    private static Boolean targetFull(RuntimeRoom target) {
        if(target==null || target.hp<0 || target.maxHp<=0)return null; return target.hp>=target.maxHp;
    }
    private static Boolean cooldownPercent(RuntimeRoom room,double threshold,boolean lessOrEqual) {
        if(room.source.weapon==null)return null;
        if(room.source.weapon.cooldownTicks==0)return lessOrEqual;
        double percent=room.cooldown*100.0/room.source.weapon.cooldownTicks;
        return lessOrEqual?percent<=threshold:percent>threshold;
    }

    private static String executeAction(String code,RuntimeRoom room,RuntimeShip ship,RuntimeShip enemy) {
        if ("A001".equals(code)) { room.targetRoomId=""; return "target cleared"; }
        if ("A004".equals(code) || "A006".equals(code)) return "power/special power unchanged";
        if ("A005".equals(code)) {
            if (ship.specialPowerAvailable==null || !ship.specialPowerAvailable) return null;
            ship.specialPowerAvailable=false; return "special power consumed; its effect is not modelled without ability-specific data";
        }
        String targetCategory=targetCategoryForAction(code);
        if (targetCategory!=null) {
            if (enemy==null) return null;
            RuntimeRoom match=null; int count=0;
            for (RuntimeRoom candidate:enemy.rooms.values()) {
                if (!candidate.destroyed && matchesCategory(candidate.source,targetCategory)) { match=candidate; count++; }
            }
            if (count!=1) return null;
            room.targetRoomId=match.source.id; return "target set to unique enemy " + targetCategory + " room " + match.source.name;
        }
        if (room.source.generatorOutput!=null || room.source.maxPower<0) return null;
        int requested;
        switch(code) {
            case "A033": if(room.requestedPower<0)return null; requested=room.requestedPower+1; break;
            case "A034": if(room.requestedPower<0)return null; requested=Math.max(0,room.requestedPower-1); break;
            case "A035": requested=room.source.maxPower; break;
            case "A036": requested=0; break;
            case "A037": requested=1; break;
            case "A038": requested=2; break;
            case "A039": requested=3; break;
            case "A040": requested=4; break;
            case "A041": requested=5; break;
            case "A042": requested=6; break;
            default: return null;
        }
        int applied=Math.min(requested,room.source.maxPower);
        int previous=room.requestedPower; room.requestedPower=applied;
        if(ship.mode==EnergyManager.Mode.LEGACY_NOMINAL&&room.source.weapon!=null && ((previous>0 && applied==0) || (previous==0 && applied>0)))
            room.reload=room.source.weapon.reloadTicks;
        return "Power "+previous+" → "+applied+(requested>applied?" (clamped to exact maxPower)":"");
    }

    private static String targetCategoryForAction(String code) {
        switch(code) {
            case "A078": return "android";
            case "A079": return "anti-craft";
            case "A080": return "anti-teleport";
            case "A081": return "booster";
            case "A082": return "cannon";
            case "A083": return "hangar";
            case "A084": return "engine";
            case "A085": return "laser";
            case "A086": return "medical";
            case "A087": return "missile";
            case "A089": return "superweapon";
            case "A090": return "radar";
            case "A091": return "reactor";
            case "A092": return "reviver";
            case "A093": return "shield";
            case "A094": return "cloak";
            case "A095": return "teleport";
            case "A096": return "security";
            default: return null;
        }
    }

    private static boolean matchesCategory(BattleShipModel.Room room,String category) {
        String name=room.name.toLowerCase(java.util.Locale.ROOT);
        switch(category) {
            case "android": return name.contains("android");
            case "anti-craft": return name.contains("anti craft") || name.contains("anti-craft");
            case "anti-teleport": return name.contains("teleport repulsor") || name.contains("anti-teleport");
            case "booster": return name.contains("booster");
            case "cannon": return name.contains("cannon");
            case "hangar": return name.contains("hangar") || name.equals("starport");
            case "engine": return name.equals("engine") || name.contains("engine") || name.contains("thruster");
            case "laser": return name.contains("laser");
            case "medical": return name.contains("med bay") || name.contains("medical room");
            case "missile": return name.contains("missile") || name.contains("torpedo") || name.contains("rocket");
            case "superweapon": return name.contains("superweapon");
            case "radar": return name.contains("radar");
            case "reactor": return name.contains("reactor") || name.contains("coal factory");
            case "reviver": return name.contains("revivification") || name.contains("reviver");
            case "shield": return name.contains("shield");
            case "cloak": return name.contains("cloak");
            case "teleport": return (name.contains("teleport") || name.contains("teleporter")) && !name.contains("repulsor");
            case "security": return name.contains("security");
            default: return false;
        }
    }

    private static String unresolvedEnergyFields(RuntimeRoom room) {
        List<String> fields=new ArrayList<>();
        if(room.requestedPower<0) fields.add("Power unknown");
        if(room.source.priority<1 || room.source.priority>50) fields.add("Priority unknown");
        if(room.source.maxPower>=0 && room.requestedPower>room.source.maxPower) fields.add("requested Power exceeds known maximum");
        return fields.isEmpty()?"energy data unresolved":String.join(", ",fields);
    }

    private static void allocateEnergy(RuntimeShip ship,int cap,int tick,List<Event> events,boolean[] unknown) {
        ship.energyStateKnown=true;
        long generation=0,lower=0,upper=0,allocatedTotal=0,demandTotal=0,plannedTotal=0;boolean incomplete=false,unknownGeneration=false,unknownDemand=false,rangeKnown=true;
        boolean advanced=ship.mode!=EnergyManager.Mode.LEGACY_NOMINAL;
        List<RuntimeRoom> consumers=new ArrayList<>();
        List<RuntimeRoom> unresolvedConsumers=new ArrayList<>();
        EnergyManager.Advice temporary=ship.economyHypothesis?plan(ship,true):null;
        ship.emergencyThisTick=temporary!=null&&!temporary.emergencyCuts.isEmpty();
        for (RuntimeRoom room:ship.rooms.values()) {
            room.plannedPower=boardingAdjustedRequest(ship,room);room.emergencyCut=false;
            if(temporary!=null){
                Integer reduced=temporary.reducedRequests.get(room.source.id);
                if(reduced!=null){room.plannedPower=reduced;room.emergencyCut=temporary.emergencyCuts.contains(room.source.id);}
            }
            if (room.destroyed) {
                if (room.allocated>0) events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.ENERGY_ALLOCATED,
                        "Destroyed room released "+room.allocated+" power."));
                room.allocated=0; continue;
            }
            if (room.source.generatorOutput!=null){
                Integer effective=EnergyManager.generation(room.source.generatorOutput,room.hp,room.maxHp,room.destroyed,ship.mode);
                if(effective==null){
                    unknownGeneration=true;incomplete=true;
                    EnergyManager.GenerationRange range=EnergyManager.generationRange(room.source.generatorOutput,room.hp,room.maxHp,room.destroyed);
                    if(range==null)rangeKnown=false;else {lower+=range.min;upper+=range.max;}
                    events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.ENERGY_UNCERTAIN,
                        range==null?"Reactor output unknown: explicit HP/maxHP required.":"Reactor rounding tie unresolved: "+range.min+" or "+range.max+" Power."));
                }else {generation+=effective;lower+=effective;upper+=effective;}
            } else {
                if(room.requestedPower<0||(room.source.maxPower>=0&&room.requestedPower>room.source.maxPower))
                    unknownDemand=true;
                else {demandTotal+=room.requestedPower;plannedTotal+=room.plannedPower;}
                if(advanced&&room.source.maxPower<0){unknownDemand=true;unknownGeneration=true;rangeKnown=false;}
                if (room.requestedPower<0 || room.source.priority<1 || room.source.priority>50
                        || (advanced&&room.source.maxPower<0)
                        || (room.source.maxPower>=0 && room.requestedPower>room.source.maxPower)) {
                    incomplete=true; unresolvedConsumers.add(room);
                } else {
                    if (room.allocated>room.plannedPower) {
                        int released=room.allocated-room.plannedPower; room.allocated=room.plannedPower;
                        events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.ENERGY_ALLOCATED,
                                "Power request reduced; released "+released+" energy."));
                    }
                    consumers.add(room);
                }
            }
            allocatedTotal+=room.allocated;
        }
        ship.knownGeneration=unknownGeneration?null:Math.min((long)cap,generation);
        ship.generationMin=rangeKnown?Math.min((long)cap,lower):null;ship.generationMax=rangeKnown?Math.min((long)cap,upper):null;
        ship.knownDemand=unknownDemand?null:demandTotal;
        ship.knownPlannedDemand=unknownDemand?null:plannedTotal;
        if(advanced&&ship.allocationHistoryUncertain&&!incomplete&&Math.min((long)cap,generation)<plannedTotal){
            incomplete=true;
            events.add(new Event(tick,ship.source.id,"","",EventType.ENERGY_UNCERTAIN,
                "Previous uncertain allocation cannot be recovered under continuing shortage."));
        }
        if (incomplete) {
            ship.energyStateKnown=false;
            if(advanced)ship.allocationHistoryUncertain=true;
            unknown[0]=true;
            for(RuntimeRoom room:unresolvedConsumers)
                events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.UNSUPPORTED_MECHANIC,
                        "Energy consumer unresolved ("+unresolvedEnergyFields(room)+"); excluded from known-only allocation."));
        }
        long available=Math.min((long)cap,generation)-allocatedTotal;
        if (available<0) {
            ship.energyStateKnown=false;
            if(advanced)ship.allocationHistoryUncertain=true;
            unknown[0]=true;
            events.add(new Event(tick,ship.source.id,"","",EventType.UNSUPPORTED_MECHANIC,
                    "Known generator output is below already allocated energy; exact power-loss selection is unverified."));
            return;
        }
        consumers.sort(Comparator.comparingInt((RuntimeRoom r)->r.source.priority).thenComparing(r->r.source.id));
        int index=0;
        while(index<consumers.size() && available>0) {
            int end=index+1, priority=consumers.get(index).source.priority;
            while(end<consumers.size() && consumers.get(end).source.priority==priority)end++;
            long demand=0; for(int i=index;i<end;i++) demand+=Math.max(0,consumers.get(i).plannedPower-consumers.get(i).allocated);
            if(demand==0) { index=end; continue; }
            if(available>=demand) {
                for(int i=index;i<end;i++) {
                    RuntimeRoom room=consumers.get(i); int add=Math.max(0,room.plannedPower-room.allocated);
                    if(add>0) { room.allocated+=add; available-=add;
                        EventType type=incomplete?EventType.ENERGY_UNCERTAIN:EventType.ENERGY_ALLOCATED;
                        String message=incomplete?"Known-only diagnostic allocation increased to "+room.allocated+" at Priority "+priority+"; actual allocation remains unresolved."
                                :"Power allocation increased to "+room.allocated+" at Priority "+priority+".";
                        events.add(new Event(tick,ship.source.id,room.source.id,"",type,message)); }
                }
            } else if(end-index==1) {
                RuntimeRoom room=consumers.get(index); room.allocated+=(int)available;
                EventType type=incomplete?EventType.ENERGY_UNCERTAIN:EventType.ENERGY_ALLOCATED;
                String message=incomplete?"Known-only diagnostic partial allocation "+room.allocated+"/"+room.plannedPower+" at Priority "+priority+"; actual allocation remains unresolved."
                        :"Partial Power allocation "+room.allocated+"/"+room.plannedPower+" at Priority "+priority+".";
                events.add(new Event(tick,ship.source.id,room.source.id,"",type,message));
                available=0;
            } else {
                unknown[0]=true;
                if(advanced){ship.energyStateKnown=false;ship.allocationHistoryUncertain=true;}
                events.add(new Event(tick,ship.source.id,"","",EventType.ENERGY_UNCERTAIN,
                        "Insufficient energy for multiple rooms at equal Priority "+priority+"; game allocation order is not predictable."));
                break;
            }
            index=end;
        }
        for(RuntimeRoom room:consumers) if(room.allocated<room.plannedPower){
            if(advanced&&!ship.energyStateKnown)
                events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.ENERGY_UNCERTAIN,
                    "Possible shortage; requested "+room.plannedPower+", actual allocation unknown."));
            else events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.POWER_STARVED,
                    "Requested "+room.plannedPower+", allocated "+room.allocated+"."));
        }
        if(advanced&&ship.energyStateKnown)ship.allocationHistoryUncertain=false;
        if(incomplete) events.add(new Event(tick,ship.source.id,"","",EventType.ENERGY_UNCERTAIN,
                "Partial known-only energy allocation completed; unresolved consumers may change actual Priority allocation. Weapon firing remains blocked."));
    }

    private static Boolean shieldActive(RuntimeShip ship){
        if(ship.shieldStateInvalid)return null;
        if(ship.shieldHp>=0)return ship.shieldHp>0;
        if(ship.source.flags.ownShieldActive!=null)return ship.source.flags.ownShieldActive;
        return ship.source.flags.ownShieldPercent==null?null:ship.source.flags.ownShieldPercent>0;
    }
    private static Double shieldPercent(RuntimeShip ship){
        if(ship.shieldStateInvalid)return null;
        if(ship.shieldHp>=0&&ship.maxShieldHp!=null)return ship.maxShieldHp==0?0.0:100.0*ship.shieldHp/ship.maxShieldHp;
        if(ship.shieldHp!=ship.initialShieldHp)return null;
        return ship.source.flags.ownShieldPercent;
    }
    /**
     * Full installed capacity is distinct from current shield HP. Destroyed/unpowered
     * capacity providers lose their contribution; regeneration-only units change no cap.
     * When a partially used pool loses capacity, exact HP handling is unconfirmed.
     */
    private static void updateShieldCapacity(RuntimeShip ship,int tick,List<Event> events,boolean[] unknown){
        if(ship.mode==EnergyManager.Mode.LEGACY_NOMINAL||ship.fullShieldCapacity==null)return;
        double inactive=0;boolean unresolved=false;boolean any=false;
        for(RuntimeRoom room:ship.rooms.values()){
            if(!EnergyManager.shieldFacility(room.source.name))continue;
            any=true;
            BattleShipModel.ShieldConfig cfg=room.source.shieldRecovery;
            if(cfg==null||cfg.capacityContribution==null){
                if(room.destroyed||room.allocated==0||!ship.energyStateKnown)unresolved=true;
                continue;
            }
            if(cfg.capacityContribution==0)continue;
            if(room.destroyed){inactive+=cfg.capacityContribution;continue;}
            if(Boolean.FALSE.equals(cfg.capacityNeedsPower))continue;
            if(!ship.energyStateKnown){unresolved=true;continue;}
            if(room.allocated==0){
                if(cfg.capacityNeedsPower==null)unresolved=true;else inactive+=cfg.capacityContribution;
            }
        }
        if(!any)return;
        Double previous=ship.maxShieldHp;
        double next=Math.max(0,ship.fullShieldCapacity-inactive);
        if(unresolved||inactive>ship.fullShieldCapacity+1e-9){
            ship.maxShieldHp=null;ship.shieldStateInvalid=true;ship.shieldHp=-1;unknown[0]=true;return;
        }
        ship.maxShieldHp=next;
        if(next==0){ship.shieldHp=0;ship.shieldStateInvalid=false;return;}
        if(previous==null||ship.shieldStateInvalid||ship.shieldHp<0)return;
        if(next<previous-1e-9){
            double lower=Math.max(0,ship.shieldHp-(previous-next));
            double upper=Math.min(ship.shieldHp,next);
            if(Math.abs(lower-upper)<1e-9){ship.shieldHp=upper;}
            else{
                ship.shieldStateInvalid=true;ship.shieldHp=-1;unknown[0]=true;
                events.add(new Event(tick,ship.source.id,"","",EventType.UNSUPPORTED_MECHANIC,"Shield capacity decreased; exact current HP after partial-pool loss unknown."));
            }
        }else if(next>previous+1e-9){
            ship.shieldStateInvalid=true;ship.shieldHp=-1;unknown[0]=true;
            events.add(new Event(tick,ship.source.id,"","",EventType.UNSUPPORTED_MECHANIC,"Shield capacity restored; instantaneous current HP change is not confirmed."));
        }
    }
    private static void advanceShields(RuntimeShip ship,int tick,List<Event> events,boolean[] unknown){
        List<RuntimeRoom> alreadyReady=new ArrayList<>(),newlyReady=new ArrayList<>();boolean unresolved=false;
        for(RuntimeRoom room:ship.rooms.values()){
            BattleShipModel.ShieldConfig cfg=room.source.shieldRecovery;
            if(cfg==null||room.destroyed)continue;
            if(cfg.restoredPerCycle!=null&&cfg.restoredPerCycle==0)continue;
            if(!ship.energyStateKnown){room.shieldReload=null;unresolved=true;continue;}
            if(room.allocated==0){room.shieldReload=cfg.reloadTicks>0?(double)cfg.reloadTicks:null;continue;}
            if(cfg.restoredPerCycle==null){unresolved=true;continue;}
            boolean readyBefore=room.shieldReload!=null&&room.shieldReload==0;
            if(room.shieldReload!=null&&room.shieldReload>0)
                room.shieldReload=EnergyManager.advanceReload(room.shieldReload,room.allocated,room.source.maxPower,ship.mode,room.crewBonus);
            if(room.shieldReload==null){unresolved=true;continue;}
            if(room.shieldReload==0)(readyBefore?alreadyReady:newlyReady).add(room);
        }
        if(alreadyReady.isEmpty()&&newlyReady.isEmpty()&&!unresolved)return;
        if(ship.shieldStateInvalid||ship.shieldHp<0||ship.maxShieldHp==null){unknown[0]=true;return;}
        // Full pool: finish charging, then hold. Previously-ready modules respond together to new damage.
        if(ship.shieldHp>=ship.maxShieldHp)return;
        if(unresolved){
            ship.shieldStateInvalid=true;ship.shieldHp=-1;unknown[0]=true;
            events.add(new Event(tick,ship.source.id,"","",EventType.UNSUPPORTED_MECHANIC,"Shield recovery unresolved: partial-power readiness or regeneration amount unknown."));
            return;
        }
        // User-chosen AI thresholds gate activation, not the ability to finish charging.
        alreadyReady.removeIf(r->100.0*ship.shieldHp/ship.maxShieldHp>r.source.shieldRecovery.activationThresholdPercent);
        if(!alreadyReady.isEmpty())applyShieldBatch(ship,alreadyReady,tick,events);
        if(ship.shieldHp>=ship.maxShieldHp||newlyReady.isEmpty())return;
        newlyReady.removeIf(r->100.0*ship.shieldHp/ship.maxShieldHp>r.source.shieldRecovery.activationThresholdPercent);
        if(newlyReady.isEmpty())return;
        double sum=0;for(RuntimeRoom room:newlyReady)sum+=room.source.shieldRecovery.restoredPerCycle;
        double gap=ship.maxShieldHp-ship.shieldHp;
        if(newlyReady.size()>1&&sum>gap+1e-9){
            // Multiple rooms first reach ready within the same modeled tick: exact sub-tick order unknown.
            ship.shieldHp=ship.maxShieldHp;unknown[0]=true;
            for(RuntimeRoom room:newlyReady){room.shieldReload=null;room.shieldRestoredUnknown=true;}
            events.add(new Event(tick,ship.source.id,"","",EventType.UNSUPPORTED_MECHANIC,
                "Shield filled by simultaneously newly-ready rooms; exact charge usage/order within tick unknown."));
        }else applyShieldBatch(ship,newlyReady,tick,events);
    }
    private static void applyShieldBatch(RuntimeShip ship,List<RuntimeRoom> batch,int tick,List<Event> events){
        double sum=0;for(RuntimeRoom room:batch)sum+=room.source.shieldRecovery.restoredPerCycle;
        double previous=ship.shieldHp;ship.shieldHp=Math.min(ship.maxShieldHp,ship.shieldHp+sum);
        double restored=ship.shieldHp-previous;
        for(RuntimeRoom room:batch){
            BattleShipModel.ShieldConfig cfg=room.source.shieldRecovery;room.shieldReload=(double)cfg.reloadTicks;
            if(batch.size()==1)room.shieldRestored+=restored;
            else if(Math.abs(restored-sum)<1e-9)room.shieldRestored+=cfg.restoredPerCycle;
            else room.shieldRestoredUnknown=true;
        }
        if(restored>0)events.add(new Event(tick,ship.source.id,"","",EventType.SHIELD_RECOVERED,
            batch.size()+" ready shield room(s) restored total "+restored+" HP; shared shield "+ship.shieldHp));
    }
    private static void updateEngineCapacity(RuntimeShip ship,int tick,List<Event> events,boolean[] unknown){
        if(ship.mode==EnergyManager.Mode.LEGACY_NOMINAL||ship.fullEvasion==null)return;
        double inactive=0;boolean unresolved=false,any=false;
        for(RuntimeRoom room:ship.rooms.values())if(EnergyManager.engineFacility(room.source.name)){
            any=true;
            BattleShipModel.EngineConfig cfg=room.source.engineRecovery;
            if(room.destroyed||ship.energyStateKnown&&room.allocated==0){
                if(cfg==null||cfg.contribution==null)unresolved=true;else inactive+=cfg.contribution;
            }else if(!ship.energyStateKnown)unresolved=true;
        }
        if(!any)return;
        if(unresolved||inactive>ship.fullEvasion+1e-9){ship.maxEvasion=null;ship.evasion=null;unknown[0]=true;return;}
        double next=Math.min(1,Math.max(0,ship.fullEvasion-inactive));Double previous=ship.maxEvasion;ship.maxEvasion=next;
        if(next==0){ship.evasion=0.0;return;}
        if(previous==null||ship.evasion==null)return;
        if(next<previous-1e-9){
            double lower=Math.max(0,ship.evasion-(previous-next)),upper=Math.min(ship.evasion,next);
            if(Math.abs(lower-upper)<1e-9)ship.evasion=upper;
            else {ship.evasion=null;unknown[0]=true;}
        }else if(next>previous+1e-9){ship.evasion=null;unknown[0]=true;}
    }
    private static void advanceEngines(RuntimeShip ship,int tick,List<Event> events,boolean[] unknown){
        List<RuntimeRoom> ready=new ArrayList<>();boolean unresolved=false;
        for(RuntimeRoom room:ship.rooms.values()){
            BattleShipModel.EngineConfig cfg=room.source.engineRecovery;
            if(cfg==null||room.destroyed)continue;
            if(cfg.restoredPerCycle!=null&&cfg.restoredPerCycle==0)continue;
            if(!ship.energyStateKnown){room.engineReload=null;unresolved=true;continue;}
            if(room.allocated==0){room.engineReload=cfg.reloadTicks>0?(double)cfg.reloadTicks:null;continue;}
            if(cfg.restoredPerCycle==null){unresolved=true;continue;}
            if(room.engineReload!=null&&room.engineReload>0)
                room.engineReload=EnergyManager.advanceReload(room.engineReload,room.allocated,room.source.maxPower,ship.mode,room.crewBonus);
            if(room.engineReload==null){unresolved=true;continue;}
            if(room.engineReload==0)ready.add(room);
        }
        if(ready.isEmpty()&&!unresolved)return;
        if(ship.evasion==null||ship.maxEvasion==null){unknown[0]=true;return;}
        if(ship.evasion>=ship.maxEvasion)return; // full evasion holds ready charge
        if(unresolved){ship.evasion=null;unknown[0]=true;return;}
        double total=0;for(RuntimeRoom r:ready)total+=r.source.engineRecovery.restoredPerCycle;
        double restored=Math.min(total,ship.maxEvasion-ship.evasion);
        ship.evasion+=restored;
        for(RuntimeRoom r:ready){
            r.engineReload=(double)r.source.engineRecovery.reloadTicks;
            if(ready.size()==1)r.evasionRestored+=restored;
            else if(Math.abs(total-restored)<1e-9)r.evasionRestored+=r.source.engineRecovery.restoredPerCycle;else r.evasionRestoredUnknown=true;
        }
        if(restored>0)events.add(new Event(tick,ship.source.id,"","",EventType.EVASION_RECOVERED,"Engines restored "+(restored*100)+" percentage points of modeled evasion."));
    }
    private static final class TransferState {
        final CrewTransferPlan plan;boolean departed,arrived,waiting,failed;
        TransferState(CrewTransferPlan plan){this.plan=plan;}
    }
    private static List<TransferState> transferStates(RuntimeShip ship,List<CrewTransferPlan> supplied){
        if(supplied==null||supplied.size()>100)throw new IllegalArgumentException("Invalid crew transfer list");
        List<TransferState> out=new ArrayList<>();java.util.Set<String> ids=new java.util.HashSet<>();
        for(CrewTransferPlan p:supplied){
            if(p==null||!ids.add(p.memberId)||!ship.rooms.containsKey(p.sourceRoomId)||!ship.rooms.containsKey(p.destinationRoomId))
                throw new IllegalArgumentException("Duplicate crew transfer or missing source/destination");
            RuntimeRoom from=ship.rooms.get(p.sourceRoomId),to=ship.rooms.get(p.destinationRoomId);
            if(from.assignedCrew<1||from.repairSum==null||to.assignedCrew<0||to.repairSum==null||from.source.width<1||to.source.width<1||
                from.assignedCrew>from.source.width||to.assignedCrew>to.source.width)throw new IllegalArgumentException("Transfer requires exact starting friendly crew and Repair in both rooms");
            out.add(new TransferState(p));
        }
        return out;
    }
    private static int physicalOccupancy(RuntimeRoom room){return room.source.android==null?room.assignedCrew:room.androidOccupied;}
    private static Double changeBonus(Double sum,Double change,boolean arrival){
        if(sum==null||change==null)return null;
        if(!arrival&&change>sum+1e-8)return null;
        double next=arrival?sum+change:Math.max(0,sum-change);
        return next>100000?null:next;
    }
    private static void advanceCrewTransfers(RuntimeShip ship,List<TransferState> transfers,int tick,List<Event> events,boolean[] unknown){
        if(transfers.isEmpty())return;
        // Departures first; arrivals claim the first available physical slot with deterministic tie ordering.
        for(TransferState s:transfers){
            CrewTransferPlan p=s.plan;if(s.failed||s.departed||tick<p.departureTick)continue;
            RuntimeRoom from=ship.rooms.get(p.sourceRoomId);
            if(from.assignedCrew<=0||physicalOccupancy(from)<=0||from.repairSum==null||from.repairSum+1e-8<p.repairStat){
                s.failed=true;unknown[0]=true;events.add(new Event(tick,ship.source.id,p.sourceRoomId,p.destinationRoomId,EventType.UNSUPPORTED_MECHANIC,"Crew departure inconsistent with explicit starting crew stats."));continue;
            }
            from.assignedCrew--;if(from.source.android!=null)from.androidOccupied--;
            from.repairSum=Math.max(0,from.repairSum-p.repairStat);
            from.crewBonus=physicalOccupancy(from)==0?Double.valueOf(0.0):changeBonus(from.crewBonus,p.sourceReloadStat,false);
            if(from.crewBonus==null)unknown[0]=true;
            s.departed=true;events.add(new Event(tick,ship.source.id,p.sourceRoomId,p.destinationRoomId,EventType.CREW_DEPARTED,"Crew left source; Repair and reload contribution removed."));
        }
        for(TransferState s:transfers){
            CrewTransferPlan p=s.plan;if(s.failed||!s.departed||s.arrived||tick<(long)p.departureTick+p.travelTicks)continue;
            RuntimeRoom to=ship.rooms.get(p.destinationRoomId);
            if(physicalOccupancy(to)>=to.source.width){
                if(!s.waiting){s.waiting=true;events.add(new Event(tick,ship.source.id,p.sourceRoomId,p.destinationRoomId,EventType.CREW_WAITING_SPACE,"Destination full; crew waits outside without bonuses."));}continue;
            }
            if(to.assignedCrew<0||to.repairSum==null){s.failed=true;unknown[0]=true;continue;}
            to.crewBonus=physicalOccupancy(to)==0?p.destinationReloadStat:changeBonus(to.crewBonus,p.destinationReloadStat,true);
            to.assignedCrew++;if(to.source.android!=null)to.androidOccupied++;
            to.repairSum+=p.repairStat;if(to.crewBonus==null)unknown[0]=true;
            s.arrived=true;events.add(new Event(tick,ship.source.id,p.sourceRoomId,p.destinationRoomId,EventType.CREW_ARRIVED,"Crew occupies destination; Repair and applicable reload contribution added."));
        }
    }
    private static void advanceRepairs(RuntimeShip ship,int tick,List<Event> events,boolean[] unknown){
        for(RuntimeRoom room:ship.rooms.values()){
            BattleShipModel.RepairConfig cfg=room.source.repair;
            if(cfg==null||room.assignedCrew<=0||room.hp==room.maxHp&&room.hp>=0)continue;
            Boolean hostile=ship.boarding.roomEnemyCrew(room.source.id);
            if(Boolean.TRUE.equals(hostile)){room.repairCombatTicks++;continue;}
            Double result=room.repairSum==null?null:EnergyManager.repairTick(room.hp,room.maxHp,room.repairSum,cfg.hpPerTickPerStat,hostile);
            if(result==null){room.unknownRepairTicks++;unknown[0]=true;continue;}
            if(result>room.hp){
                double restored=result-room.hp;room.hp=result;room.repairedHp+=restored;
                if(room.destroyed&&room.hp>0){
                    room.destroyed=false;
                    if(room.source.weapon!=null)room.reload=-1;
                    if(room.source.android!=null)room.androidReload=null;
                    if(room.source.shieldRecovery!=null)room.shieldReload=null;
                    if(room.source.engineRecovery!=null)room.engineReload=null;
                }
                events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.ROOM_REPAIRED,"Explicit crew repair restored "+restored+" HP; HP "+room.hp));
            }
        }
    }
    private static List<String> androidTargets(RuntimeShip ship,EnergyManager.AndroidRole role){
        List<String> candidates=new ArrayList<>();
        if(role==EnergyManager.AndroidRole.ANTI_BOARDER&&!ship.boarding.observedRoomId.isEmpty()){
            RuntimeRoom room=ship.rooms.get(ship.boarding.observedRoomId);
            if(room!=null)candidates.add(room.source.name+" ("+room.source.x+","+room.source.y+")");
        }else if(role==EnergyManager.AndroidRole.REPAIR_ROOM){
            for(RuntimeRoom room:ship.rooms.values())if(!isArmorRoom(room.source)&&room.hp>=0&&room.maxHp>0&&room.hp<room.maxHp){
                if(candidates.size()>=16)break;
                candidates.add(room.source.name+" ("+room.source.x+","+room.source.y+")");
            }
        }
        return candidates;
    }
    private static void advanceAndroids(RuntimeShip ship,int tick,List<Event> events,boolean[] unknown){
        for(RuntimeRoom room:ship.rooms.values()){
            BattleShipModel.AndroidConfig cfg=room.source.android;
            if(cfg==null||room.destroyed)continue;
            if(!ship.energyStateKnown){
                room.androidReload=null;unknown[0]=true;continue;
            }
            EnergyManager.AndroidStep step=EnergyManager.androidTick(cfg.capacity,room.androidOccupied,cfg.reloadTicks,
                room.androidReload,room.allocated,room.source.maxPower,ship.mode,room.crewBonus);
            room.androidReload=step.remaining;room.androidOccupied=step.occupied;
            if(step.remaining==null)unknown[0]=true;
            if(step.spawned){
                room.androidSpawned++;
                room.androidTargets=androidTargets(ship,cfg.role);
                events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.ANDROID_SPAWNED,
                    "Android created; own internal AI intent "+EnergyManager.androidIntent(cfg.role)+
                    "; known target candidates "+room.androidTargets.size()+"; movement/healing/combat timing not modeled."));
            }
            if(step.waitingForSpace&&!room.androidWaiting)events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.ANDROID_WAITING_SPACE,"Charged Android facility waits for free capacity."));
            room.androidWaiting=step.waitingForSpace;
        }
    }
    /** A model unit explicitly marked Drone or Craft, not an inferred hangar projectile. */
    private static boolean explicitDroneAttack(BattleShipModel.Room room){
        String type=room.type.trim().toLowerCase(java.util.Locale.ROOT);
        return type.equals("drone")||type.equals("craft");
    }
    /** Exact missile/rocket room names in the bundled PSS1 catalogue; no inference for torpedoes or anti-craft. */
    private static boolean explicitMissileAttack(BattleShipModel.Room room){
        switch(room.name.trim().toLowerCase(java.util.Locale.ROOT)){
            case "auxiliary missile launcher":case "cruise missile launcher":case "missile array":
            case "missile launcher":case "missile pod":case "rocket artillery launcher":return true;
            default:return false;
        }
    }
    private static void fireReadyWeapons(RuntimeShip attacker,RuntimeShip defender,int tick,List<Event> events,boolean[] unknown,List<PendingProjectile> projectiles) {
        for (RuntimeRoom room:attacker.rooms.values()) {
            if (room.destroyed || room.source.weapon==null) continue;
            boolean advanced=attacker.mode!=EnergyManager.Mode.LEGACY_NOMINAL;
            if(advanced&&room.cooldown>0){
                room.cooldown--; // Cooling does not consume reload progress, even without power.
                continue;
            }
            if (!attacker.energyStateKnown) {
                if(advanced)room.reload=-1;
                events.add(new Event(tick,attacker.source.id,room.source.id,"",EventType.UNSUPPORTED_MECHANIC,
                        "Weapon tick skipped because ship energy allocation is unknown."));
                continue;
            }
            if (room.allocated<=0) {
                if (room.reload!=room.source.weapon.reloadTicks) room.reload=room.source.weapon.reloadTicks;
                if (room.cooldown>0) room.cooldown--;
                continue;
            }
            if (room.reload<0) {
                unknown[0]=true; events.add(new Event(tick,attacker.source.id,room.source.id,"",EventType.UNSUPPORTED_MECHANIC,
                        "Initial reload state is unknown; weapon cannot be assumed ready.")); continue;
            }
            if (room.cooldown>0) { room.cooldown--; continue; }
            if (room.reload>0) {
                Double progress=EnergyManager.advanceReload(room.reload,room.allocated,room.source.maxPower,attacker.mode,room.crewBonus);
                if(progress==null){
                    room.reload=-1;unknown[0]=true;
                    events.add(new Event(tick,attacker.source.id,room.source.id,"",EventType.UNSUPPORTED_MECHANIC,
                        "Partial-power reload rate is unknown; readiness unresolved."));
                }else room.reload=progress;
                continue;
            }
            boolean droneAttack=advanced&&explicitDroneAttack(room.source);
            boolean missileAttack=advanced&&explicitMissileAttack(room.source);
            if(advanced&&!droneAttack&&Boolean.TRUE.equals(attacker.source.flags.ownCloakActive))continue;
            String targetId=room.targetRoomId;
            RuntimeRoom target=defender.rooms.get(targetId);
            if (target==null || target.destroyed) {
                unknown[0]=true; events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.UNSUPPORTED_MECHANIC,
                        "Цель отсутствует или уничтожена; автоматический fallback target не задан."));
                if(!advanced){room.reload=room.source.weapon.reloadTicks;room.cooldown=room.source.weapon.cooldownTicks;}
                continue;
            }
            events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.WEAPON_FIRED,"Орудие произвело выстрел."));
            boolean systemDamageKnown=room.source.weapon.damage!=null && target.hp>=0;
            boolean apDamageKnown=room.source.weapon.apDamage!=null && target.hp>=0;
            boolean roomDamageKnown=systemDamageKnown || apDamageKnown;
            boolean hullDamageKnown=room.source.weapon.hullDamage!=null && defender.hullHp>=0;
            if ((!roomDamageKnown && !hullDamageKnown && room.source.weapon.shieldDamage==null) || room.source.weapon.travelTicks==null
                    || (room.source.weapon.hitChance==null&&!(missileAttack&&defender.evasionModel))) {
                unknown[0]=true; events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.UNSUPPORTED_MECHANIC,
                        "Урон не применён: нужны точные damage, projectile travel ticks, hit chance и HP цели."));
            } else {
                projectiles.add(new PendingProjectile(attacker.source.id,room.source.id,targetId,
                        tick+room.source.weapon.travelTicks,systemDamageKnown?room.source.weapon.damage:null,
                        apDamageKnown?room.source.weapon.apDamage:null,hullDamageKnown?room.source.weapon.hullDamage:null,
                        room.source.weapon.shieldDamage,
                        room.source.weapon.bypassShield||missileAttack,room.source.weapon.hitChance,droneAttack,missileAttack));
            }
            room.reload=room.source.weapon.reloadTicks; room.cooldown=room.source.weapon.cooldownTicks;
        }
    }
}
