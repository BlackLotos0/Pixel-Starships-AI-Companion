package com.blacklotos0.pixelstarships;
import com.blacklotos0.pixelstarships.core.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrewTransferPlanTest {
    private BattleShipModel.Room room(String id,int x,int width,int power,int priority,Integer generation,double[] repair,Double bonus,boolean weapon){
        BattleShipModel.Weapon cycle=weapon?new BattleShipModel.Weapon(20,3,0.0,0,1.0,"fictional",10,0.0,null,false):null;
        return new BattleShipModel.Room(id,id,"Other",1,x,0,width,1,power,priority,generation,5,10,generation==null?power:-1,0,0.0,"dummy",cycle,Collections.emptyList(),null,
            new BattleShipModel.RepairConfig(repair,0.1),null,null,bonus);
    }
    private BattleShipModel ship(String id,BattleShipModel.Room... rooms){
        return new BattleShipModel(id,id,Arrays.asList(rooms),new BattleShipModel.BattleFlags(false,false,false,false,false),100.0,new BattleShipModel.ShieldState(0.0));
    }
    private ShipBattleEngine.Result run(BattleShipModel a,int duration,CrewTransferPlan... plans){
        // Full source generation with known max HP and no weapon damage.
        BattleShipModel b=ship("B",room("dummy",0,1,0,1,1,new double[0],0.0,false));
        EnergyManager.BoardingObservation clear=new EnergyManager.BoardingObservation(EnergyManager.BoardingThreat.CLEAR,"");
        return new ShipBattleEngine().simulateWithCrewTransfers(a,b,duration,100,EnergyManager.Mode.STRICT,false,false,
            EnergyManager.Strategy.PRIORITY,EnergyManager.Strategy.PRIORITY,ShipBattleEngine.MissileEvasion.UNKNOWN,clear,clear,Arrays.asList(plans),Collections.emptyList());
    }
    @Test public void departureAndArrivalChangeRealRepairAndReloadProgress(){
        BattleShipModel.Room gen=new BattleShipModel.Room("gen","Reactor","Other",1,0,1,1,1,0,1,4,10,10,-1,0,0.0,"",null,Collections.emptyList());
        BattleShipModel a=ship("A",gen,room("source",0,2,2,1,null,new double[]{2},50.0,true),room("dest",2,2,2,2,null,new double[0],0.0,true));
        ShipBattleEngine.Result r=run(a,5,new CrewTransferPlan("member","source","dest",1,2,2,50.0,50.0));
        assertEquals(1,r.attackerMetrics.crewDeparted);assertEquals(1,r.attackerMetrics.crewArrived);
        ShipBattleEngine.RoomMetrics from=r.attackerMetrics.rooms.get(1),to=r.attackerMetrics.rooms.get(2);
        assertEquals(0,from.repairStatSum,1e-8);assertEquals(2,to.repairStatSum,1e-8);
        assertEquals(.2,from.repairedHp,1e-8);assertEquals(.4,to.repairedHp,1e-8);
        assertEquals(4.5,from.remainingReloadTicks,1e-8);assertEquals(4.0,to.remainingReloadTicks,1e-8);
    }
    @Test public void waitsUntilPhysicalSpaceFreedThenArrives(){
        BattleShipModel a=ship("A",room("source",0,1,0,1,null,new double[]{1},0.0,false),
            room("full",1,2,0,1,null,new double[]{2,3},0.0,false),room("third",3,1,0,1,null,new double[0],0.0,false));
        ShipBattleEngine.Result r=run(a,6,new CrewTransferPlan("one","source","full",0,1,1,0.0,0.0),
            new CrewTransferPlan("two","full","third",3,1,2,0.0,0.0));
        assertEquals(2,r.attackerMetrics.crewDeparted);assertEquals(1,r.attackerMetrics.crewWaiting);assertEquals(2,r.attackerMetrics.crewArrived);
        assertTrue(r.events.stream().anyMatch(e->e.tick==3&&e.type==ShipBattleEngine.EventType.CREW_ARRIVED&&e.targetRoomId.equals("full")));
        assertEquals(4,r.attackerMetrics.rooms.get(1).repairStatSum,1e-8);
    }
    @Test public void originalLayoutKeySurvivesAssignmentBindingAndObjectOrdering()throws Exception {
        org.json.JSONObject original=new org.json.JSONObject("{\"name\":\"Ship\",\"updated_at\":1,\"rooms\":[{\"name\":\"Lab\",\"level\":2,\"x\":0,\"y\":0}]}");
        org.json.JSONObject reordered=new org.json.JSONObject("{\"rooms\":[{\"y\":0,\"x\":0,\"level\":2,\"name\":\"Lab\"}],\"updated_at\":2,\"name\":\"Ship\"}");
        String key=CrewTransferSnapshot.signature(original);
        assertEquals(key,CrewTransferSnapshot.signature(reordered));
        com.blacklotos0.pixelstarships.data.ai.BattleAiAssignments.Plan bound=
            com.blacklotos0.pixelstarships.data.ai.BattleAiAssignments.prepare(original,null,null,true);
        assertTrue(bound.snapshot.has("layout_id"));
        assertNotEquals(key,CrewTransferSnapshot.signature(bound.snapshot));
        assertEquals(key,CrewTransferSnapshot.signature(original));
        reordered.getJSONArray("rooms").getJSONObject(0).put("x",1);
        assertNotEquals(key,CrewTransferSnapshot.signature(reordered));
        original.getJSONArray("rooms").getJSONObject(0).put("crew",new org.json.JSONArray().put("member"));
        assertNotEquals(key,CrewTransferSnapshot.signature(original));
    }
    @Test public void duplicateAndUnknownSnapshotRejected(){
        BattleShipModel a=ship("A",room("source",0,1,0,1,null,new double[]{1},0.0,false),room("dest",1,1,0,1,null,new double[0],0.0,false));
        CrewTransferPlan plan=new CrewTransferPlan("m","source","dest",0,1,1,null,null);
        assertThrows(IllegalArgumentException.class,()->run(a,5,plan,plan));
    }
}
