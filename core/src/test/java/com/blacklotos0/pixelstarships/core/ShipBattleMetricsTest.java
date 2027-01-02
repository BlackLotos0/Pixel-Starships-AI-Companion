package com.blacklotos0.pixelstarships.core;

import java.util.*;

public final class ShipBattleMetricsTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static BattleShipModel.Room room(String id,String name,String type,int requested,int priority,
            Integer generated,Integer hp,int maxPower,String target,BattleShipModel.Weapon weapon) {
        return new BattleShipModel.Room(id,name,type,1,0,0,1,1,requested,priority,generated,hp,hp,maxPower,
                0,0.0,target,weapon,Collections.emptyList());
    }
    private static BattleShipModel ship(String id,List<BattleShipModel.Room> rooms,Double hull,Double shield){
        return new BattleShipModel(id,id,rooms,new BattleShipModel.BattleFlags(false,shield==null?null:shield>0,
                false,false,false),hull,new BattleShipModel.ShieldState(shield));
    }
    private static void compare(ShipBattleEngine.ShipMetrics a,ShipBattleEngine.ShipMetrics b){
        check(a.shipId.equals(b.shipId)&&Objects.equals(a.remainingHullHp,b.remainingHullHp)&&
                Objects.equals(a.remainingShieldHp,b.remainingShieldHp)&&Objects.equals(a.remainingRoomHp,b.remainingRoomHp)&&
                a.firedCount==b.firedCount&&a.hitCount==b.hitCount&&a.weaponReadyCount==b.weaponReadyCount&&
                a.powerStarvedCount==b.powerStarvedCount&&a.unknownEventCount==b.unknownEventCount&&
                Objects.equals(a.allocatedPowerTicks,b.allocatedPowerTicks)&&a.knownAllocatedPowerTicks==b.knownAllocatedPowerTicks&&
                a.energyKnownTicks==b.energyKnownTicks&&a.energyTotalTicks==b.energyTotalTicks&&a.partial==b.partial,
                "metrics must not depend on event retention");
    }
    public static void main(String[] args){
        BattleShipModel.Room reactor=room("gen","Reactor","Reactor",-1,1,2,10,-1,"",null);
        BattleShipModel.Room gun=room("gun","Bolter","Weapon",1,1,null,10,1,"target",
                new BattleShipModel.Weapon(1,0,3.0,0,1.0,"system",0,2.0,null,false));
        BattleShipModel.Room target=room("target","Reactor","Reactor",-1,1,1,10,-1,"",null);
        BattleShipModel a=ship("A",Arrays.asList(reactor,gun),20.0,0.0), b=ship("B",Arrays.asList(target),20.0,0.0);
        ShipBattleEngine engine=new ShipBattleEngine();
        ShipBattleEngine.Result full=engine.simulate(a,b,1,50),empty=engine.simulate(a,b,1,50,0);
        check(empty.events.isEmpty()&&empty.totalEvents==full.events.size(),"zero retention preserves total count");
        compare(full.attackerMetrics,empty.attackerMetrics);compare(full.defenderMetrics,empty.defenderMetrics);
        check(!full.partial&&full.attackerMetrics.firedCount==1&&full.attackerMetrics.hitCount==1&&
                full.defenderMetrics.remainingHullHp==18.0&&full.defenderMetrics.remainingRoomHp==7.0&&
                full.defenderMetrics.remainingShieldHp==0.0,"explicit modeled fixture");
        check(full.attackerMetrics.allocatedPowerTicks==1L&&full.attackerMetrics.energyKnownTicks==1&&
                full.defenderMetrics.allocatedPowerTicks==0L,"exact modeled power-tick sum");
        check(full.attackerMetrics.weaponReadyCount==0,"count emitted WEAPON_READY only, not inferred readiness");
        check(full.durationExpired&&full.winnerShipId==null&&full.limitations.isEmpty(),"known hull duration expiry not described as missing data");
        BattleShipModel.Room unknown=room("target","Reactor","Reactor",-1,1,1,null,-1,"",null);
        ShipBattleEngine.Result partial=engine.simulate(a,ship("B",Arrays.asList(unknown),null,null),1,50,0);
        check(partial.partial&&partial.defenderMetrics.remainingHullHp==null&&partial.defenderMetrics.remainingShieldHp==null&&
                partial.defenderMetrics.remainingRoomHp==null&&partial.defenderMetrics.unknownRoomHpCount==1&&
                partial.attackerMetrics.unknownEventCount>0,"missing HP and unknown event remain explicit");
        BattleShipModel.Room extra=room("extra","Consumer","Other",2,1,null,5,2,"",null);
        ShipBattleEngine.Result ambiguous=engine.simulate(ship("A",Arrays.asList(reactor,gun,extra),20.0,0.0),b,1,50,0);
        check(ambiguous.partial&&ambiguous.attackerMetrics.allocatedPowerTicks==null&&
                ambiguous.attackerMetrics.energyKnownTicks==0&&ambiguous.attackerMetrics.energyTotalTicks==1&&
                ambiguous.attackerMetrics.unknownEventCount>0,"equal priority ambiguity cannot be a known energy sum");
        ShipBattleEngine.Result starved=engine.simulate(ship("A",Arrays.asList(reactor,
                room("extra","Consumer","Other",3,1,null,5,3,"",null)),20.0,0.0),b,1,50,0);
        check(starved.attackerMetrics.powerStarvedCount==1&&starved.attackerMetrics.allocatedPowerTicks==2L,
                "starved events and known partial request allocation counted even with cap 0");
        ShipBattleEngine.Result win=engine.simulate(a,ship("B",Arrays.asList(target),1.0,0.0),5,50,0);
        check(win.ticksRun==1&&win.winnerShipId.equals("A")&&!win.durationExpired&&
                win.defenderMetrics.remainingHullHp==0.0&&win.attackerMetrics.energyTotalTicks==1,"early finish metrics");
        System.out.println("ShipBattleMetricsTest: all modeled aggregate checks passed");
    }
}
