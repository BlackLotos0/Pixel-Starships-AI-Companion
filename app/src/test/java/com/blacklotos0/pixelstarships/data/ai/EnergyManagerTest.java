package com.blacklotos0.pixelstarships.data.ai;

import com.blacklotos0.pixelstarships.core.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnergyManagerTest {
    private static BattleShipModel.Room room(String id,int power,int priority,Integer generator,int hp,int maxHp,int maxPower,BattleShipModel.Weapon weapon,List<BattleShipModel.AiRow> rows){
        return new BattleShipModel.Room(id,id,"Other",1,0,0,1,1,power,priority,generator,hp,maxHp,maxPower,0,0.0,weapon==null?"":"target",weapon,rows);
    }
    private static BattleShipModel ship(String id,List<BattleShipModel.Room> rooms){
        return new BattleShipModel(id,id,rooms,new BattleShipModel.BattleFlags(false,false,false,false,false),100.0,new BattleShipModel.ShieldState(0.0));
    }
    private static BattleShipModel.Room reactor(int power,int hp,int maxHp){
        return room("generator",-1,1,power,hp,maxHp,-1,null,Collections.emptyList());
    }
    private static BattleShipModel.Room load(String id,int power,int priority,int maxPower){
        return room(id,power,priority,null,10,10,maxPower,null,Collections.emptyList());
    }
    private static ShipBattleEngine.Result run(List<BattleShipModel.Room> rooms,int ticks,int retain,EnergyManager.Mode mode){
        return new ShipBattleEngine().simulate(ship("A",rooms),ship("B",Collections.singletonList(room("target",0,1,1,10,10,0,null,Collections.emptyList()))),ticks,retain,mode,false,false);
    }
    private static EnergyManager.Sample last(ShipBattleEngine.Result result){
        List<EnergyManager.Sample> samples=result.attackerMetrics.energyTimeline;return samples.get(samples.size()-1);
    }
    @Test public void currentGameCapAndExplicitUncappedSandbox(){
        List<BattleShipModel.Room> rooms=new ArrayList<>();rooms.add(reactor(60,10,10));
        for(int i=0;i<12;i++)rooms.add(load("room"+i,5,i+1,5));
        ShipBattleEngine.Result r=run(rooms,4,0,EnergyManager.Mode.STRICT);
        assertEquals(Long.valueOf(200),r.attackerMetrics.allocatedPowerTicks);
        assertEquals(Long.valueOf(50),last(r).generation);
        assertEquals(Long.valueOf(60),last(r).demand);
        assertEquals(Long.valueOf(50),last(r).allocated);
        assertEquals(4,r.attackerMetrics.deficitTicks);
        ShipBattleEngine.Result sandbox=new ShipBattleEngine().simulate(ship("A",rooms),
            ship("B",Collections.singletonList(reactor(1,10,10))),4,0,EnergyManager.Mode.LINEAR_HYPOTHESIS,true,false);
        assertEquals(Long.valueOf(240),sandbox.attackerMetrics.allocatedPowerTicks);
        assertEquals(Long.valueOf(60),last(sandbox).allocated);assertEquals(0,sandbox.attackerMetrics.deficitTicks);
        try{new ShipBattleEngine().simulate(ship("A",rooms),ship("B",Collections.singletonList(reactor(1,10,10))),4,0,EnergyManager.Mode.STRICT,true);
            fail("Strict mode cannot exceed game's cap");
        }catch(IllegalArgumentException expected){}
    }
    @Test public void reactorConstantAtFullHealthRoundingAndUnknownHalfTie(){
        assertEquals(Integer.valueOf(10),EnergyManager.generation(10,10,10,false,EnergyManager.Mode.STRICT));
        assertEquals(Integer.valueOf(5),EnergyManager.generation(10,5,10,false,EnergyManager.Mode.STRICT));
        assertEquals(Integer.valueOf(7),EnergyManager.generation(10,74,100,false,EnergyManager.Mode.STRICT));
        assertEquals(Integer.valueOf(8),EnergyManager.generation(10,76,100,false,EnergyManager.Mode.STRICT));
        assertNull(EnergyManager.generation(10,75,100,false,EnergyManager.Mode.STRICT));
        assertEquals(7,EnergyManager.generationRange(10,75,100,false).min);
        assertEquals(8,EnergyManager.generationRange(10,75,100,false).max);
        assertEquals(Integer.valueOf(8),EnergyManager.generation(10,75,100,false,EnergyManager.Mode.LINEAR_HYPOTHESIS));
        assertNull(EnergyManager.generation(10,-1,-1,false,EnergyManager.Mode.LINEAR_HYPOTHESIS));
        assertEquals(Integer.valueOf(0),EnergyManager.generation(10,0,10,true,EnergyManager.Mode.STRICT));
        List<BattleShipModel.Room> rooms=Arrays.asList(reactor(10,5,10),load("room",10,1,10));
        ShipBattleEngine.Result strict=run(rooms,3,0,EnergyManager.Mode.STRICT);
        assertEquals(Long.valueOf(5),last(strict).generation);assertEquals(Long.valueOf(5),last(strict).allocated);assertEquals(0,strict.attackerMetrics.unknownBudgetTicks);
        ShipBattleEngine.Result tie=run(Arrays.asList(reactor(10,75,100),load("load",10,1,10)),1,0,EnergyManager.Mode.STRICT);
        assertNull(last(tie).generation);assertEquals(Long.valueOf(7),last(tie).generationMin);
        assertEquals(Long.valueOf(8),last(tie).generationMax);assertNull(last(tie).allocated);
        ShipBattleEngine.Result hypothetical=run(rooms,3,0,EnergyManager.Mode.LINEAR_HYPOTHESIS);
        assertEquals(Long.valueOf(5),last(hypothetical).generation);assertEquals(Long.valueOf(5),last(hypothetical).allocated);
        assertEquals(Long.valueOf(5),last(hypothetical).deficit);assertEquals(3,hypothetical.attackerMetrics.deficitTicks);
        assertTrue(hypothetical.partial); // explicitly unverified formula
    }
    @Test public void changingReactorHealthIsReevaluatedOnNextTick(){
        BattleShipModel.Room source=reactor(10,10,10);
        BattleShipModel a=ship("A",Arrays.asList(source,load("consumer",10,1,10)));
        BattleShipModel.Weapon fictional=new BattleShipModel.Weapon(100,0,5.0,0,1.0,"fictional",0);
        BattleShipModel.Room bGen=room("b-gen",-1,1,1,10,10,-1,null,Collections.emptyList());
        BattleShipModel.Room bRoom=new BattleShipModel.Room("test","Test","Other",1,1,0,1,1,1,1,null,10,10,1,0,0.0,
            "generator",fictional,Collections.emptyList());
        BattleShipModel b=ship("B",Arrays.asList(bGen,bRoom));
        ShipBattleEngine.Result strict=new ShipBattleEngine().simulate(a,b,2,40,EnergyManager.Mode.STRICT,false,false);
        assertEquals(Long.valueOf(10),strict.attackerMetrics.energyTimeline.get(0).generation);
        assertEquals(Long.valueOf(5),last(strict).generation);assertNull(last(strict).allocated);
        ShipBattleEngine.Result linear=new ShipBattleEngine().simulate(a,b,2,0,EnergyManager.Mode.LINEAR_HYPOTHESIS,false,false);
        assertEquals(Long.valueOf(5),last(linear).generation);
        assertEquals(Long.valueOf(5),last(linear).deficit);
        assertNull(last(linear).allocated); // automatic loss selection unverified, no fake priority theft
    }
    @Test public void partialPowerDoesNotInventReloadTiming(){
        assertNull(EnergyManager.advanceReload(3,1,6,EnergyManager.Mode.STRICT));
        assertEquals(2.0,EnergyManager.advanceReload(3,6,6,EnergyManager.Mode.STRICT),0.00001);
        assertEquals(2.5,EnergyManager.advanceReload(3,3,6,EnergyManager.Mode.LINEAR_HYPOTHESIS),0.00001);
        BattleShipModel.Weapon cycle=new BattleShipModel.Weapon(3,0,0.0,0,1.0,"fictional",3,0.0,null,false);
        ShipBattleEngine.Result strict=run(Arrays.asList(reactor(6,10,10),room("cycle",1,1,null,10,10,6,cycle,Collections.emptyList())),20,0,EnergyManager.Mode.STRICT);
        assertEquals(0,strict.attackerMetrics.firedCount);assertTrue(strict.partial);
        ShipBattleEngine.Result linear=run(Arrays.asList(reactor(6,10,10),room("cycle",1,1,null,10,10,6,cycle,Collections.emptyList())),20,100,EnergyManager.Mode.LINEAR_HYPOTHESIS);
        assertEquals(1,linear.attackerMetrics.firedCount);
        ShipBattleEngine.Result full=run(Arrays.asList(reactor(6,10,10),room("cycle",6,1,null,10,10,6,cycle,Collections.emptyList())),20,0,EnergyManager.Mode.STRICT);
        assertEquals(5,full.attackerMetrics.firedCount);
    }
    @Test public void readyAtOnePowerAndCoolingDoesNotAdvanceReload(){
        BattleShipModel.Weapon cycle=new BattleShipModel.Weapon(2,2,0.0,0,1.0,"fictional",0,0.0,null,false);
        List<BattleShipModel.AiRow> rows=Arrays.asList(new BattleShipModel.AiRow(0,1,"C001","A037"),
            new BattleShipModel.AiRow(1,1,"C143","A036"),
            new BattleShipModel.AiRow(2,1,"C143","A036"),
            new BattleShipModel.AiRow(3,1,"C001","A035"));
        ShipBattleEngine.Result r=run(Arrays.asList(reactor(2,10,10),room("cycle",1,1,null,10,10,2,cycle,rows)),4,100,EnergyManager.Mode.STRICT);
        assertEquals(1,r.attackerMetrics.firedCount);
        assertTrue(r.events.stream().anyMatch(e->e.tick==0&&e.type==ShipBattleEngine.EventType.WEAPON_FIRED));
        assertEquals(Long.valueOf(3),r.attackerMetrics.allocatedPowerTicks); // 1,0,0,2
    }
    @Test public void laterHighPriorityRequestDoesNotStealPreviouslyAllocatedEnergy(){
        List<BattleShipModel.AiRow> rows=Arrays.asList(new BattleShipModel.AiRow(0,1,"C001","A036"),new BattleShipModel.AiRow(1,1,"C001","A035"));
        ShipBattleEngine.Result r=run(Arrays.asList(reactor(2,10,10),room("high",0,1,null,10,10,2,null,rows),load("low",2,50,2)),2,0,EnergyManager.Mode.STRICT);
        assertEquals(Long.valueOf(4),r.attackerMetrics.allocatedPowerTicks);
        assertEquals(Integer.valueOf(0),r.attackerMetrics.rooms.get(1).allocatedPower);
        assertEquals(Integer.valueOf(2),r.attackerMetrics.rooms.get(2).allocatedPower);
        assertEquals(1,r.attackerMetrics.deficitTicks);
    }
    @Test public void tiesRemainAmbiguousAndTelemetryBoundedIndependentlyOfLog(){
        List<BattleShipModel.Room> rooms=Arrays.asList(reactor(4,10,10),load("one",3,1,3),load("two",3,1,3));
        ShipBattleEngine.Result r=run(rooms,1000,0,EnergyManager.Mode.STRICT);
        assertTrue(r.events.isEmpty());assertNull(last(r).allocated);assertEquals(Long.valueOf(4),last(r).generation);
        assertEquals(Long.valueOf(2),last(r).deficit);assertEquals(1000,r.attackerMetrics.deficitTicks);
        assertTrue(r.attackerMetrics.energyTimeline.size()<=65);assertEquals(999,last(r).tick);
        assertNull(r.attackerMetrics.rooms.get(1).allocatedPower);
    }
    @Test public void hundredDemandFitsFiftyAutomaticallyAndRetainsOriginalAI(){
        List<BattleShipModel.Room> rooms=new ArrayList<>();rooms.add(reactor(50,10,10));
        for(int i=0;i<10;i++){
            BattleShipModel.Weapon ready=new BattleShipModel.Weapon(10,0,0.0,0,1.0,"fictional",0);
            rooms.add(room("ready"+i,5,1,null,10,10,5,ready,Collections.emptyList()));
        }
        for(int i=0;i<10;i++){
            BattleShipModel.Weapon charge=new BattleShipModel.Weapon(10,0,0.0,0,1.0,"fictional",10);
            rooms.add(room("charge"+i,5,40,null,10,10,5,charge,Collections.emptyList()));
        }
        BattleShipModel a=ship("A",rooms),b=ship("B",Collections.singletonList(room("target",0,1,1,10,10,0,null,Collections.emptyList())));
        ShipBattleEngine.Result baseline=new ShipBattleEngine().simulate(a,b,1,0,EnergyManager.Mode.STRICT,false,false);
        ShipBattleEngine.Result managed=new ShipBattleEngine().simulate(a,b,1,0,EnergyManager.Mode.STRICT,false,true);
        assertEquals(Long.valueOf(100),last(baseline).demand);
        assertEquals(Long.valueOf(50),last(baseline).deficit);
        assertEquals(Long.valueOf(100),last(managed).demand);
        assertEquals(Long.valueOf(50),last(managed).plannedDemand);
        assertEquals(Long.valueOf(50),last(managed).allocated);
        assertEquals(Long.valueOf(0),last(managed).plannedDeficit);
        assertEquals(0,managed.attackerMetrics.emergencyTicks);
        assertEquals(1,managed.attackerMetrics.deficitTicks);
        assertEquals(0,managed.attackerMetrics.plannedDeficitTicks);
        for(int i=1;i<=10;i++){
            assertEquals(Integer.valueOf(1),managed.attackerMetrics.rooms.get(i).plannedPower);
            assertEquals(5,a.rooms.get(i).requestedPower);
        }
        for(int i=11;i<=20;i++)assertEquals(Integer.valueOf(4),managed.attackerMetrics.rooms.get(i).plannedPower);
    }
    @Test public void emergencyFitsEvenIfSafeCutsDoNotCoverKnownDeficit(){
        List<EnergyManager.Request> req=Arrays.asList(
            new EnergyManager.Request("shield",5,1,EnergyManager.State.UNKNOWN,true),
            new EnergyManager.Request("hangar",5,4,EnergyManager.State.UNKNOWN,true),
            new EnergyManager.Request("low",5,50,EnergyManager.State.CHARGING,false));
        EnergyManager.Advice managed=EnergyManager.fitBudget(req,8);
        assertEquals(0,managed.uncoveredDeficit);
        assertEquals(Integer.valueOf(0),managed.reducedRequests.get("low"));
        assertEquals(Integer.valueOf(2),managed.reducedRequests.get("hangar"));
        assertFalse(managed.reducedRequests.containsKey("shield"));
        assertTrue(managed.emergencyCuts.contains("low"));
        assertTrue(managed.emergencyCuts.contains("hangar"));
        assertEquals(0,EnergyManager.fitBudget(req,15).uncoveredDeficit);
    }
    @Test public void priorityResearchAllowsSameNumberAndKeepsDirection(){
        EnergyManager.PriorityAudit same=EnergyManager.auditPriorities(Arrays.asList(1,1,1,1));
        assertTrue(same.allSame);assertEquals(1,same.sharedGroups);assertEquals(4,same.activeRooms);
        EnergyManager.PriorityAudit mixed=EnergyManager.auditPriorities(Arrays.asList(50,1,3,50,0,51));
        assertFalse(mixed.allSame);assertEquals(Arrays.asList(1,3,50),new ArrayList<>(mixed.groups.keySet()));
        assertEquals(2,mixed.unknown);assertEquals(1,mixed.sharedGroups);
        ShipBattleEngine.Result equal=run(Arrays.asList(reactor(2,10,10),load("a",2,1,2),load("b",2,1,2)),1,0,EnergyManager.Mode.STRICT);
        assertTrue(equal.attackerMetrics.priorityAudit.allSame);assertNull(last(equal).allocated);
        ShipBattleEngine.Result ordered=run(Arrays.asList(reactor(2,10,10),load("high",2,1,2),load("low",2,50,2)),1,0,EnergyManager.Mode.STRICT);
        assertEquals(Integer.valueOf(2),ordered.attackerMetrics.rooms.get(1).allocatedPower);
        assertEquals(Integer.valueOf(0),ordered.attackerMetrics.rooms.get(2).allocatedPower);
    }
    @Test public void equalPriorityUsesRoomStateAndPrimarilyProtectsCoreDefence(){
        for(String name:Arrays.asList("Shield Capacitor","Engine","Ship Thrusters","Anti Craft Laser","Teleport Repulsor","Seeker Defense System","Cloak Generator"))
            assertTrue(name,EnergyManager.primaryDefence(name));
        assertFalse(EnergyManager.primaryDefence("Defense Hangar"));
        assertFalse(EnergyManager.primaryDefence("Bolter"));
        List<EnergyManager.Request> req=Arrays.asList(
            new EnergyManager.Request("shield",5,10,EnergyManager.State.UNKNOWN,true,true),
            new EnergyManager.Request("engine",5,10,EnergyManager.State.UNKNOWN,true,true),
            new EnergyManager.Request("hangar",5,10,EnergyManager.State.UNKNOWN,true,false),
            new EnergyManager.Request("chargeA",5,10,EnergyManager.State.CHARGING,false),
            new EnergyManager.Request("chargeB",5,10,EnergyManager.State.CHARGING,false));
        EnergyManager.Advice safe=EnergyManager.fitBudget(req,6);
        assertEquals(Integer.valueOf(2),safe.reducedRequests.get("chargeA"));
        assertEquals(Integer.valueOf(2),safe.reducedRequests.get("chargeB"));
        assertTrue(safe.emergencyCuts.isEmpty());
        EnergyManager.Advice hard=EnergyManager.fitBudget(req,13);
        assertEquals(0,hard.uncoveredDeficit);
        assertEquals(Integer.valueOf(0),hard.reducedRequests.get("chargeA"));
        assertEquals(Integer.valueOf(0),hard.reducedRequests.get("chargeB"));
        assertEquals(Integer.valueOf(2),hard.reducedRequests.get("hangar"));
        assertFalse(hard.reducedRequests.containsKey("shield"));
        assertFalse(hard.reducedRequests.containsKey("engine"));
    }
    @Test public void offensiveStrategyChangesWhichRoomsStayPoweredAfterDefence(){
        assertTrue(EnergyManager.strategicRoom("Missile Launcher",EnergyManager.Strategy.MISSILES));
        assertTrue(EnergyManager.strategicRoom("Defense Hangar",EnergyManager.Strategy.DRONES));
        assertFalse(EnergyManager.strategicRoom("Anti Craft Laser",EnergyManager.Strategy.DIRECT));
        BattleShipModel left=ship("A",Arrays.asList(reactor(10,10,10),load("Shield Capacitor",5,10,5),
            load("Missile Launcher",5,10,5),load("Defense Hangar",5,10,5)));
        BattleShipModel right=ship("B",Collections.singletonList(reactor(1,10,10)));
        ShipBattleEngine engine=new ShipBattleEngine();
        ShipBattleEngine.Result missile=engine.simulate(left,right,1,0,EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.MISSILES,EnergyManager.Strategy.PRIORITY);
        ShipBattleEngine.Result drone=engine.simulate(left,right,1,0,EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.DRONES,EnergyManager.Strategy.PRIORITY);
        assertEquals(Long.valueOf(10),last(missile).allocated);assertEquals(Long.valueOf(10),last(drone).allocated);
        assertEquals(Integer.valueOf(5),missile.attackerMetrics.rooms.get(1).plannedPower);
        assertEquals(Integer.valueOf(5),drone.attackerMetrics.rooms.get(1).plannedPower);
        assertEquals(Integer.valueOf(5),missile.attackerMetrics.rooms.get(2).plannedPower);
        assertEquals(Integer.valueOf(0),missile.attackerMetrics.rooms.get(3).plannedPower);
        assertEquals(Integer.valueOf(0),drone.attackerMetrics.rooms.get(2).plannedPower);
        assertEquals(Integer.valueOf(5),drone.attackerMetrics.rooms.get(3).plannedPower);
    }
    @Test public void shieldBreakPairIsPreservedAfterPrimaryDefence(){
        for(String name:Arrays.asList("EMP Cannon","Gamma Beam Emitter","Photon Phaser"))
            assertTrue(EnergyManager.strategicRoom(name,EnergyManager.Strategy.SHIELD_BREAK));
        assertFalse(EnergyManager.strategicRoom("Ion Cannon",EnergyManager.Strategy.SHIELD_BREAK));
        BattleShipModel a=ship("A",Arrays.asList(reactor(15,10,10),load("Shield Capacitor",5,10,5),
            load("EMP Cannon",5,10,5),load("Gamma Beam Emitter",5,10,5),load("Missile Launcher",5,10,5)));
        ShipBattleEngine.Result result=new ShipBattleEngine().simulate(a,ship("B",Collections.singletonList(reactor(1,10,10))),1,0,
            EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.SHIELD_BREAK,EnergyManager.Strategy.PRIORITY);
        assertEquals(Long.valueOf(20),last(result).demand);
        assertEquals(Long.valueOf(15),last(result).plannedDemand);
        assertEquals(Integer.valueOf(5),result.attackerMetrics.rooms.get(1).plannedPower);
        assertEquals(Integer.valueOf(5),result.attackerMetrics.rooms.get(2).plannedPower);
        assertEquals(Integer.valueOf(5),result.attackerMetrics.rooms.get(3).plannedPower);
        assertEquals(Integer.valueOf(0),result.attackerMetrics.rooms.get(4).plannedPower);
    }
    @Test public void cloakIsCoreDefenceAndRetainsPowerAheadOfOffence(){
        BattleShipModel a=ship("A",Arrays.asList(reactor(10,10,10),load("Cloak Generator",5,20,5),
            load("Shield Capacitor",5,1,5),load("Missile Launcher",5,1,5)));
        ShipBattleEngine.Result result=new ShipBattleEngine().simulate(a,ship("B",Collections.singletonList(reactor(1,10,10))),1,0,
            EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.MISSILES,EnergyManager.Strategy.PRIORITY);
        assertEquals(Long.valueOf(10),last(result).plannedDemand);
        assertEquals(Integer.valueOf(5),result.attackerMetrics.rooms.get(1).plannedPower);
        assertEquals(Integer.valueOf(5),result.attackerMetrics.rooms.get(2).plannedPower);
        assertEquals(Integer.valueOf(0),result.attackerMetrics.rooms.get(3).plannedPower);
    }
    @Test public void cloakLetsExplicitDroneAttackButOrdinaryRoomOnlyReloads(){
        BattleShipModel.Weapon ready=new BattleShipModel.Weapon(3,0,1.0,0,1.0,"fictional",0);
        BattleShipModel.Weapon charging=new BattleShipModel.Weapon(3,0,1.0,0,1.0,"fictional",2);
        BattleShipModel.Room normal=new BattleShipModel.Room("ordinary","Ordinary","Weapon",1,1,0,1,1,1,1,null,10,10,1,0,0.0,"target",charging,Collections.emptyList());
        BattleShipModel.Room drone=new BattleShipModel.Room("drone","Explicit Drone","Drone",1,2,0,1,1,1,2,null,10,10,1,0,0.0,"target",ready,Collections.emptyList());
        BattleShipModel.BattleFlags cloaked=new BattleShipModel.BattleFlags(false,false,true,false,true);
        BattleShipModel a=new BattleShipModel("A","A",Arrays.asList(reactor(5,10,10),normal,drone),cloaked,100.0,new BattleShipModel.ShieldState(0.0));
        BattleShipModel b=new BattleShipModel("B","B",Collections.singletonList(room("target",0,1,1,10,10,0,null,Collections.emptyList())),cloaked,100.0,new BattleShipModel.ShieldState(0.0));
        ShipBattleEngine.Result r=new ShipBattleEngine().simulate(a,b,3,100,EnergyManager.Mode.STRICT,false,true);
        assertEquals(1,r.attackerMetrics.firedCount);assertEquals(1,r.attackerMetrics.hitCount);
        assertEquals(0.0,r.attackerMetrics.rooms.get(1).remainingReloadTicks,0.00001);
        assertEquals(9.0,r.defenderMetrics.remainingRoomHp,0.00001);
        assertTrue(r.events.stream().filter(e->e.type==ShipBattleEngine.EventType.WEAPON_FIRED).allMatch(e->e.roomId.equals("drone")));
    }
    @Test public void missileBypassesShieldAndUnknownEvasionDoesNotRepeatStaleHitChance(){
        BattleShipModel.Weapon missile=new BattleShipModel.Weapon(1,0,1.0,0,1.0,"fictional",0,1.0,1.0,false);
        BattleShipModel.Room launcher=room("Missile Launcher",1,1,null,10,10,1,missile,Collections.emptyList());
        BattleShipModel a=ship("A",Arrays.asList(reactor(5,10,10),launcher));
        BattleShipModel b=new BattleShipModel("B","B",Collections.singletonList(room("target",0,1,1,10,10,0,null,Collections.emptyList())),
            new BattleShipModel.BattleFlags(false,true,false,false,false),100.0,new BattleShipModel.ShieldState(5.0));
        ShipBattleEngine engine=new ShipBattleEngine();
        ShipBattleEngine.Result result=engine.simulate(a,b,3,100,EnergyManager.Mode.STRICT,false,true,
            EnergyManager.Strategy.MISSILES,EnergyManager.Strategy.PRIORITY,ShipBattleEngine.MissileEvasion.UNKNOWN);
        assertEquals(2,result.attackerMetrics.firedCount);assertEquals(1,result.attackerMetrics.hitCount);
        assertEquals(5.0,result.defenderMetrics.remainingShieldHp,0.0001);
        assertEquals(9.0,result.defenderMetrics.remainingRoomHp,0.0001);
        assertTrue(result.events.stream().anyMatch(e->e.message.contains("evasion loss amount")));
        ShipBattleEngine.Result hypothesis=engine.simulate(a,b,3,0,EnergyManager.Mode.STRICT,false,true,
            EnergyManager.Strategy.MISSILES,EnergyManager.Strategy.PRIORITY,ShipBattleEngine.MissileEvasion.POINTS_5);
        assertEquals(2,hypothesis.attackerMetrics.hitCount);assertEquals(5.0,hypothesis.defenderMetrics.remainingShieldHp,0.0001);
        assertNull(ShipBattleEngine.MissileEvasion.UNKNOWN.chance(.5,1));
        assertEquals(.55,ShipBattleEngine.MissileEvasion.POINTS_5.chance(.5,1),1e-9);
        assertEquals(.56,ShipBattleEngine.MissileEvasion.POINTS_6.chance(.5,1),1e-9);
        assertEquals(.525,ShipBattleEngine.MissileEvasion.RELATIVE_5.chance(.5,1),1e-9);
        assertEquals(.53,ShipBattleEngine.MissileEvasion.RELATIVE_6.chance(.5,1),1e-9);
    }
    @Test public void boardingPresenceActivatesAndroidAndExactReactiveTeleportFocus(){
        BattleShipModel.Room android=load("Android Room",0,20,3);
        BattleShipModel.Room shield=load("Shield Capacitor",5,1,5);
        BattleShipModel.Room attack=room("focus",1,5,null,10,10,1,null,
            Collections.singletonList(new BattleShipModel.AiRow(0,1,"C264","A095")));
        BattleShipModel a=ship("A",Arrays.asList(reactor(10,10,10),android,shield,attack));
        BattleShipModel b=ship("B",Arrays.asList(reactor(5,10,10),load("Teleport",0,5,2)));
        ShipBattleEngine engine=new ShipBattleEngine();
        EnergyManager.BoardingObservation arrived=new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.ABOARD,"Shield Capacitor");
        EnergyManager.BoardingObservation clear=new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.CLEAR,"");
        ShipBattleEngine.Result board=engine.simulate(a,b,1,100,EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.PRIORITY,
            EnergyManager.Strategy.PRIORITY,ShipBattleEngine.MissileEvasion.UNKNOWN,arrived,clear);
        assertEquals(Integer.valueOf(3),board.attackerMetrics.rooms.get(1).plannedPower);
        assertEquals(Long.valueOf(6),last(board).demand);assertEquals(Long.valueOf(9),last(board).plannedDemand);
        assertTrue(board.events.stream().anyMatch(e->e.type==ShipBattleEngine.EventType.AI_ROW_EXECUTED&&e.message.contains("unique enemy teleport")));
        assertEquals("Shield Capacitor",board.attackerMetrics.observedBoardingRoom);
        assertEquals("generator",board.attackerMetrics.boardingRiskRooms.get(0));
        assertEquals(Boolean.TRUE,arrived.roomEnemyCrew("Shield Capacitor"));assertNull(arrived.roomEnemyCrew("focus"));
        EnergyManager.BoardingObservation targeting=new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.TARGET_ONLY,"");
        ShipBattleEngine.Result no=engine.simulate(a,b,1,100,EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.PRIORITY,
            EnergyManager.Strategy.PRIORITY,ShipBattleEngine.MissileEvasion.UNKNOWN,targeting,clear);
        assertEquals(Integer.valueOf(0),no.attackerMetrics.rooms.get(1).plannedPower);
        assertNull(targeting.shipEnemyCrew());assertNull(targeting.roomEnemyCrew("Shield Capacitor"));
        assertTrue(no.events.stream().noneMatch(e->e.type==ShipBattleEngine.EventType.AI_ROW_EXECUTED&&e.message.contains("unique enemy teleport")));
        ShipBattleEngine.Result absent=engine.simulate(a,b,1,100,EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.PRIORITY,
            EnergyManager.Strategy.PRIORITY,ShipBattleEngine.MissileEvasion.UNKNOWN,clear,clear);
        assertTrue(absent.events.stream().anyMatch(e->e.type==ShipBattleEngine.EventType.AI_ROW_SKIPPED));
    }
    @Test public void boardingCandidatesAreCatalogueAndResearchChecked()throws Exception{
        java.util.Map<String,org.json.JSONObject> conditions=new java.util.LinkedHashMap<>(),actions=new java.util.LinkedHashMap<>();
        conditions.put("ship",new org.json.JSONObject().put("id","C264").put("name_en","Your Ship Has Enemy Crew").put("required_research_ru","Python 3.x"));
        conditions.put("room",new org.json.JSONObject().put("id","C373").put("name_en","Friendly Room Has Enemy Crew").put("required_research_ru","Python"));
        actions.put("max",new org.json.JSONObject().put("id","A035").put("name_en","Set Maximum Power").put("required_research_ru","-"));
        actions.put("teleport",new org.json.JSONObject().put("id","A095").put("name_en","Target Enemy Teleport Room").put("required_research_ru","Python"));
        actions.put("room",new org.json.JSONObject().put("id","A008").put("name_en","Target Condition Room").put("required_research_ru","-"));
        Set<String> researched=new HashSet<>(Arrays.asList("Python","Python 3.x"));
        assertEquals("A095",BoardingAiRules.candidate(BoardingAiRules.Role.WATCH_TELEPORT,conditions,actions,researched).getString("action_code"));
        assertEquals("A035",BoardingAiRules.candidate(BoardingAiRules.Role.ANDROID_SUPPORT,conditions,actions,researched).getString("action_code"));
        assertEquals("C373",BoardingAiRules.candidate(BoardingAiRules.Role.ANTI_BOARDER_CREW,conditions,actions,researched).getString("condition_code"));
        try{BoardingAiRules.candidate(BoardingAiRules.Role.WATCH_TELEPORT,conditions,actions,Collections.emptySet());fail("Locked research");}
        catch(IllegalArgumentException expected){}
    }
    @Test public void androidReadyWaitsForSpaceAndSpawnsImmediatelyWhenSpaceOpens(){
        EnergyManager.AndroidStep wait=EnergyManager.androidTick(2,2,4,0.0,1,1,EnergyManager.Mode.STRICT);
        assertFalse(wait.spawned);assertTrue(wait.waitingForSpace);assertEquals(0.0,wait.remaining,0.0001);
        EnergyManager.AndroidStep freed=EnergyManager.androidTick(2,1,4,wait.remaining,1,1,EnergyManager.Mode.STRICT);
        assertTrue(freed.spawned);assertEquals(2,freed.occupied);assertEquals(4.0,freed.remaining,0.0001);
        EnergyManager.AndroidStep charge=EnergyManager.androidTick(2,0,4,1.0,1,1,EnergyManager.Mode.STRICT);
        assertTrue(charge.spawned);assertEquals(1,charge.occupied);
        assertNull(EnergyManager.androidTick(2,0,4,2.0,1,2,EnergyManager.Mode.STRICT).remaining);
        BattleShipModel.Room facility=new BattleShipModel.Room("android","Android Room","Support",1,0,0,1,1,1,1,null,10,10,1,0,0.0,"",
            null,Collections.emptyList(),new BattleShipModel.AndroidConfig(1,0,2,1));
        ShipBattleEngine.Result result=run(Arrays.asList(reactor(1,10,10),facility),6,100,EnergyManager.Mode.STRICT);
        ShipBattleEngine.RoomMetrics r=result.attackerMetrics.rooms.get(1);
        assertEquals(1,r.androidSpawned);assertEquals(Integer.valueOf(1),r.androidOccupied);
        assertEquals(0.0,r.androidReloadRemaining,0.0001);
        assertTrue(result.events.stream().anyMatch(e->e.type==ShipBattleEngine.EventType.ANDROID_SPAWNED));
        assertTrue(result.events.stream().anyMatch(e->e.type==ShipBattleEngine.EventType.ANDROID_WAITING_SPACE));
    }
    @Test public void crewRepairSumsStatsRestoresDestroyedReactorAndUpdatesGeneration(){
        BattleShipModel.RepairConfig repair=new BattleShipModel.RepairConfig(new double[]{2,3},.2);
        assertEquals(5.0,repair.repairStatSum,.00001);
        assertNull(EnergyManager.repairTick(3,10,5,null,false));
        assertEquals(4.0,EnergyManager.repairTick(3,10,5,.2,false),.00001);
        assertEquals(3.0,EnergyManager.repairTick(3,10,5,.2,true),.00001);
        BattleShipModel.Room generator=new BattleShipModel.Room("gen","Reactor","Reactor",1,0,0,1,1,-1,1,10,0,10,-1,0,0.0,"",null,Collections.emptyList(),null,repair);
        BattleShipModel a=ship("A",Arrays.asList(generator,load("consumer",2,1,2)));
        BattleShipModel b=ship("B",Collections.singletonList(reactor(1,10,10)));
        EnergyManager.BoardingObservation clear=new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.CLEAR,"");
        ShipBattleEngine.Result r=new ShipBattleEngine().simulate(a,b,2,0,EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.PRIORITY,EnergyManager.Strategy.PRIORITY,
            ShipBattleEngine.MissileEvasion.UNKNOWN,clear,clear);
        assertEquals(2.0,r.attackerMetrics.rooms.get(0).remainingHp,.00001);
        assertEquals(2.0,r.attackerMetrics.rooms.get(0).repairedHp,.00001);
        assertEquals(Long.valueOf(1),r.attackerMetrics.energyTimeline.get(0).generation);
        assertEquals(Long.valueOf(2),last(r).generation);
        assertEquals(Long.valueOf(2),last(r).allocated);
    }
    @Test public void crewCombatPausesRepairButExternalFireStillDamagesRoom(){
        BattleShipModel.RepairConfig repair=new BattleShipModel.RepairConfig(new double[]{2,3},.2);
        BattleShipModel.Room target=new BattleShipModel.Room("target","Target","Other",1,0,0,1,1,0,1,null,8,10,0,0,0.0,"",null,Collections.emptyList(),null,repair);
        BattleShipModel a=ship("A",Arrays.asList(reactor(1,10,10),target));
        BattleShipModel.Weapon projectile=new BattleShipModel.Weapon(1,0,1.0,0,1.0,"fictional",0);
        BattleShipModel b=ship("B",Arrays.asList(reactor(1,10,10),room("test",1,1,null,10,10,1,projectile,Collections.emptyList())));
        EnergyManager.BoardingObservation board=new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.ABOARD,"target");
        EnergyManager.BoardingObservation clear=new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.CLEAR,"");
        ShipBattleEngine.Result r=new ShipBattleEngine().simulate(a,b,1,100,EnergyManager.Mode.STRICT,false,true,EnergyManager.Strategy.PRIORITY,EnergyManager.Strategy.PRIORITY,
            ShipBattleEngine.MissileEvasion.UNKNOWN,board,clear);
        assertEquals(7.0,r.attackerMetrics.rooms.get(1).remainingHp,.00001);
        assertEquals(0.0,r.attackerMetrics.rooms.get(1).repairedHp,.00001);
        assertEquals(1,r.attackerMetrics.rooms.get(1).repairCombatTicks);
    }
    @Test public void spawnedAndroidUsesOwnRoleAndKnownDamagedRoomCandidates(){
        BattleShipModel.Room facility=new BattleShipModel.Room("android","Android Room","Support",1,0,0,1,1,1,1,null,10,10,1,0,0.0,"",
            null,Collections.emptyList(),new BattleShipModel.AndroidConfig(1,0,2,0,EnergyManager.AndroidRole.REPAIR_ROOM));
        ShipBattleEngine.Result result=run(Arrays.asList(reactor(2,5,10),facility),1,10,EnergyManager.Mode.STRICT);
        assertEquals(1,result.attackerMetrics.rooms.get(1).androidSpawned);
        assertEquals(EnergyManager.AndroidIntent.REPAIR_DAMAGED_ROOM,result.attackerMetrics.rooms.get(1).androidIntent);
        assertEquals(Collections.singletonList("generator (0,0)"),result.attackerMetrics.rooms.get(1).androidTargetCandidates);
        assertEquals(EnergyManager.AndroidIntent.HEAL_INJURED_CREW,EnergyManager.androidIntent(EnergyManager.AndroidRole.MEDIC));
        assertEquals(EnergyManager.AndroidIntent.BOARD_ENEMY_BY_OWN_CONDITIONS,EnergyManager.androidIntent(EnergyManager.AndroidRole.BOARDER));
    }
    private static BattleShipModel.Room shieldRoom(String id,String name,int requested,int maxPower,BattleShipModel.ShieldConfig cfg){
        return new BattleShipModel.Room(id,name,"Defence",1,0,0,1,1,requested,1,null,10,10,maxPower,0,0.0,"",null,Collections.emptyList(),null,null,cfg);
    }
    @Test public void shieldReadyWaitsAndRegeneratesFractionalUnderCloak(){
        EnergyManager.ShieldStep ready=EnergyManager.shieldTick(10,10,.5,2,1.0,1,1,EnergyManager.Mode.STRICT);
        assertEquals(0.0,ready.remaining,1e-9);assertEquals(0.0,ready.restored,1e-9);
        EnergyManager.ShieldStep after=EnergyManager.shieldTick(9,10,.5,2,ready.remaining,1,1,EnergyManager.Mode.STRICT);
        assertEquals(9.5,after.shieldHp,1e-9);assertEquals(2.0,after.remaining,1e-9);
        BattleShipModel a=new BattleShipModel("A","A",Arrays.asList(reactor(2,10,10),shieldRoom("cap","Shield Capacitor",1,1,new BattleShipModel.ShieldConfig(.5,2,0,0.0,null))),
            new BattleShipModel.BattleFlags(false,true,true,false,false),100.0,new BattleShipModel.ShieldState(9.0,10.0));
        ShipBattleEngine.Result r=new ShipBattleEngine().simulate(a,ship("B",Collections.singletonList(reactor(1,10,10))),1,0,EnergyManager.Mode.STRICT,false,true);
        assertEquals(9.5,r.attackerMetrics.remainingShieldHp,1e-9);
        assertEquals(.5,r.attackerMetrics.rooms.get(1).restoredShieldHp,1e-9);
    }
    @Test public void poweredCapacityAndPassivePlusOneHaveDistinctEffects(){
        List<BattleShipModel.Room> rooms=Arrays.asList(reactor(10,10,10),
            shieldRoom("main","Main Shield",0,5,new BattleShipModel.ShieldConfig(0.0,0,0,5.0,true)),
            shieldRoom("large","Large Shield",3,3,new BattleShipModel.ShieldConfig(0.0,0,0,4.0,true)),
            shieldRoom("passive","Shield",0,0,new BattleShipModel.ShieldConfig(0.0,0,0,1.0,false)),
            shieldRoom("regen","Shield Capacitor",0,2,new BattleShipModel.ShieldConfig(1.0,3,0,0.0,null)));
        BattleShipModel.BattleFlags flags=new BattleShipModel.BattleFlags(false,true,false,false,false);
        BattleShipModel b=ship("B",Collections.singletonList(reactor(1,10,10)));
        ShipBattleEngine engine=new ShipBattleEngine();
        BattleShipModel full=new BattleShipModel("A","A",rooms,flags,100.0,new BattleShipModel.ShieldState(10.0,10.0));
        ShipBattleEngine.Result r=engine.simulate(full,b,1,0,EnergyManager.Mode.STRICT,false,false);
        assertEquals(5.0,r.attackerMetrics.maxShieldHp,1e-9);assertEquals(5.0,r.attackerMetrics.remainingShieldHp,1e-9);
        BattleShipModel partial=new BattleShipModel("A","A",rooms,flags,100.0,new BattleShipModel.ShieldState(3.0,10.0));
        ShipBattleEngine.Result unknown=engine.simulate(partial,b,1,0,EnergyManager.Mode.STRICT,false,false);
        assertEquals(5.0,unknown.attackerMetrics.maxShieldHp,1e-9);assertNull(unknown.attackerMetrics.remainingShieldHp);
    }
    @Test public void independentShieldThresholdsAvoidUnnecessaryDischarge(){
        BattleShipModel a=new BattleShipModel("A","A",Arrays.asList(reactor(3,10,10),
            shieldRoom("late","Shield Capacitor",1,1,new BattleShipModel.ShieldConfig(.5,2,0,0.0,null,75)),
            shieldRoom("early","Shield Overcharger",1,1,new BattleShipModel.ShieldConfig(.5,2,0,0.0,null,100))),
            new BattleShipModel.BattleFlags(false,true,false,false,false),100.0,new BattleShipModel.ShieldState(8.0,10.0));
        ShipBattleEngine.Result r=new ShipBattleEngine().simulate(a,ship("B",Collections.singletonList(reactor(1,10,10))),1,0,EnergyManager.Mode.STRICT,false,false);
        assertEquals(8.5,r.attackerMetrics.remainingShieldHp,1e-9);
        assertEquals(0.0,r.attackerMetrics.rooms.get(1).shieldReloadRemaining,1e-9);
        assertEquals(2.0,r.attackerMetrics.rooms.get(2).shieldReloadRemaining,1e-9);
    }
    @Test public void readyShieldModulesCanSpendTogetherWithoutExceedingCapacity(){
        BattleShipModel a=new BattleShipModel("A","A",Arrays.asList(reactor(3,10,10),
            shieldRoom("a","Shield Capacitor",1,1,new BattleShipModel.ShieldConfig(1.0,2,0,0.0,null)),
            shieldRoom("b","Shield Overcharger",1,1,new BattleShipModel.ShieldConfig(1.0,2,0,0.0,null))),
            new BattleShipModel.BattleFlags(false,true,false,false,false),100.0,new BattleShipModel.ShieldState(9.0,10.0));
        ShipBattleEngine.Result r=new ShipBattleEngine().simulate(a,ship("B",Collections.singletonList(reactor(1,10,10))),1,0,EnergyManager.Mode.STRICT,false,false);
        assertEquals(10.0,r.attackerMetrics.remainingShieldHp,1e-9);
        assertEquals(2.0,r.attackerMetrics.rooms.get(1).shieldReloadRemaining,1e-9);
        assertEquals(2.0,r.attackerMetrics.rooms.get(2).shieldReloadRemaining,1e-9);
        assertNull(r.attackerMetrics.rooms.get(1).restoredShieldHp);
    }
    private static BattleShipModel.Room engineRoom(String id,String name,int requested,int maxPower,BattleShipModel.EngineConfig cfg){
        return new BattleShipModel.Room(id,name,"Defence",1,0,0,1,1,requested,1,null,10,10,maxPower,0,0.0,"",null,Collections.emptyList(),null,null,null,cfg);
    }
    @Test public void engineContributionsAndRecoverySumAndFullEvasionHolds(){
        List<BattleShipModel.Room> rooms=Arrays.asList(reactor(3,10,10),
            engineRoom("e1","Engine",1,1,new BattleShipModel.EngineConfig(.3,.1,2,0)),
            engineRoom("e2","Large Engine",1,1,new BattleShipModel.EngineConfig(.2,.05,2,0)));
        BattleShipModel.BattleFlags flags=new BattleShipModel.BattleFlags(false,false,true,false,false);
        BattleShipModel a=new BattleShipModel("A","A",rooms,flags,100.0,new BattleShipModel.ShieldState(0.0),new BattleShipModel.EvasionState(.2,.5));
        BattleShipModel b=ship("B",Collections.singletonList(reactor(1,10,10)));
        ShipBattleEngine engine=new ShipBattleEngine();
        ShipBattleEngine.Result r=engine.simulate(a,b,1,0,EnergyManager.Mode.STRICT,false,false);
        assertEquals(.35,r.attackerMetrics.currentEvasion,1e-9);
        assertEquals(.5,r.attackerMetrics.maxEvasion,1e-9);
        assertEquals(.1,r.attackerMetrics.rooms.get(1).restoredEvasion,1e-9);
        assertEquals(.05,r.attackerMetrics.rooms.get(2).restoredEvasion,1e-9);
        BattleShipModel full=new BattleShipModel("A","A",rooms,flags,100.0,new BattleShipModel.ShieldState(0.0),new BattleShipModel.EvasionState(.5,.5));
        ShipBattleEngine.Result f=engine.simulate(full,b,2,0,EnergyManager.Mode.STRICT,false,false);
        assertEquals(.5,f.attackerMetrics.currentEvasion,1e-9);
        assertEquals(0.0,f.attackerMetrics.rooms.get(1).engineReloadRemaining,1e-9);
    }
    @Test public void unpoweredEngineLosesContributionAndMissileUsesExplicitEvasion(){
        List<BattleShipModel.Room> rooms=Arrays.asList(reactor(2,10,10),
            engineRoom("e1","Engine",0,1,new BattleShipModel.EngineConfig(.4,0.0,0,0)),
            engineRoom("e2","Large Engine",1,1,new BattleShipModel.EngineConfig(.2,0.0,0,0)));
        BattleShipModel.BattleFlags flags=new BattleShipModel.BattleFlags(false,false,false,false,false);
        BattleShipModel a=new BattleShipModel("A","A",rooms,flags,100.0,new BattleShipModel.ShieldState(0.0),new BattleShipModel.EvasionState(.6,.6));
        ShipBattleEngine.Result r=new ShipBattleEngine().simulate(a,ship("B",Collections.singletonList(reactor(1,10,10))),1,0,EnergyManager.Mode.STRICT,false,false);
        assertEquals(.2,r.attackerMetrics.maxEvasion,1e-9);assertEquals(.2,r.attackerMetrics.currentEvasion,1e-9);
        assertEquals(.45,ShipBattleEngine.MissileEvasion.POINTS_5.afterHit(.5),1e-9);
        assertEquals(.475,ShipBattleEngine.MissileEvasion.RELATIVE_5.afterHit(.5),1e-9);
        assertNull(ShipBattleEngine.MissileEvasion.UNKNOWN.afterHit(.5));
        BattleShipModel.Weapon missile=new BattleShipModel.Weapon(10,0,1.0,0,null,"fictional",0,1.0,null,false);
        BattleShipModel attack=ship("A",Arrays.asList(reactor(2,10,10),room("Missile Launcher",1,1,null,10,10,1,missile,Collections.emptyList())));
        BattleShipModel target=new BattleShipModel("B","B",Arrays.asList(room("target",-1,1,1,10,10,-1,null,Collections.emptyList()),
            engineRoom("engine","Engine",1,1,new BattleShipModel.EngineConfig(.5,.1,2,2))),flags,100.0,new BattleShipModel.ShieldState(0.0),new BattleShipModel.EvasionState(0.0,.5));
        ShipBattleEngine.Result recovered=new ShipBattleEngine().simulate(attack,target,2,100,EnergyManager.Mode.STRICT,false,false,
            EnergyManager.Strategy.MISSILES,EnergyManager.Strategy.PRIORITY,ShipBattleEngine.MissileEvasion.POINTS_5);
        assertEquals(1,recovered.attackerMetrics.hitCount);
        assertEquals(.1,recovered.defenderMetrics.currentEvasion,1e-9);
    }
    @Test public void advisorSavesCoolingAndReadyBeforeSpreadingChargingCuts(){
        List<EnergyManager.Request> req=Arrays.asList(
            new EnergyManager.Request("shield",3,1,EnergyManager.State.UNKNOWN,true),
            new EnergyManager.Request("hangar",4,50,EnergyManager.State.READY,true),
            new EnergyManager.Request("cool",3,3,EnergyManager.State.COOLING,false),
            new EnergyManager.Request("ready",3,4,EnergyManager.State.READY,false),
            new EnergyManager.Request("low1",4,40,EnergyManager.State.CHARGING,false),
            new EnergyManager.Request("low2",4,40,EnergyManager.State.CHARGING,false));
        EnergyManager.Advice plan=EnergyManager.recommend(req,9);
        assertEquals(Integer.valueOf(0),plan.reducedRequests.get("cool"));
        assertEquals(Integer.valueOf(1),plan.reducedRequests.get("ready"));
        assertEquals(Integer.valueOf(2),plan.reducedRequests.get("low1"));
        assertEquals(Integer.valueOf(2),plan.reducedRequests.get("low2"));
        assertFalse(plan.reducedRequests.containsKey("hangar"));assertEquals(0,plan.uncoveredDeficit);
        assertEquals(89,EnergyManager.recommend(req,100).uncoveredDeficit);
    }
}
