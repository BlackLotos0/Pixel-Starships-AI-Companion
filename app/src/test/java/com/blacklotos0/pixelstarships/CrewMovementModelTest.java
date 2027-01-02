package com.blacklotos0.pixelstarships;
import com.blacklotos0.pixelstarships.core.*;
import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
public class CrewMovementModelTest {
    @Test public void staminaDepletionAndRecovery(){
        CrewMovementModel.Step s=CrewMovementModel.move(100,5,2,1,2,1);
        assertEquals(7,s.distance,1e-9);assertEquals(0,s.stamina,1e-9);assertFalse(s.arrived);
        s=CrewMovementModel.move(3,5,0,1,2,1);assertTrue(s.arrived);assertEquals(0,s.stamina,0);
        assertEquals(3,CrewMovementModel.rest(0,3,5,1),0);
        assertEquals(4,CrewMovementModel.lift(10,2,1,2).distance,0);
    }
    @Test public void separateSlotsAndRushOverflow(){
        assertTrue(CrewMovementModel.canEnter(3,2,3,true));assertFalse(CrewMovementModel.canEnter(3,2,3,false));
        assertEquals(30,CrewMovementModel.rushRemaining(80,100,50,false),0);
        assertEquals(0,CrewMovementModel.rushRemaining(10,100,50,false),0);
        assertNull(CrewMovementModel.rushRemaining(80,100,50,true));
    }
    @Test public void crewBonusAppliesAfterPowerButNeverInventsPartialPower(){
        assertEquals(1.5,EnergyManager.crewReloadMultiplier(50),0);
        assertEquals(98.5,EnergyManager.advanceReload(100,4,4,EnergyManager.Mode.STRICT,50.0),0);
        assertEquals(99.25,EnergyManager.advanceReload(100,2,4,EnergyManager.Mode.LINEAR_HYPOTHESIS,50.0),0);
        assertEquals(100,EnergyManager.advanceReload(100,0,4,EnergyManager.Mode.STRICT,50.0),0);
        assertNull(EnergyManager.advanceReload(100,2,4,EnergyManager.Mode.STRICT,50.0));
        assertEquals(8.5,EnergyManager.androidTick(3,0,10,10.0,3,3,EnergyManager.Mode.STRICT,50.0).remaining,0);
    }
    @Test public void snapshotBonusIsExplicit()throws Exception{
        JSONObject r=new JSONObject().put("name","Engine").put("width",2).put("height",2).put("crew_reload_stat_sum",50);
        BattleSnapshotMapper.Result res=new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",new JSONArray().put(r)),"A");
        assertEquals(50,res.ship.rooms.get(0).crewReloadStatSum,0);
        r.put("initial_crew",new JSONArray());res=new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",new JSONArray().put(r)),"A");
        assertNull(res.ship.rooms.get(0).crewReloadStatSum);
    }
    @Test public void battleUsesBonusButCoolingIsUnchanged(){
        BattleShipModel.Weapon cycle=new BattleShipModel.Weapon(6,3,0.0,0,1.0,"fictional",0,0.0,null,false);
        BattleShipModel.Room gen=new BattleShipModel.Room("gen","Reactor","Other",1,0,0,1,1,0,1,4,10,10,-1,0,0.0,"",null,java.util.Collections.emptyList());
        BattleShipModel.Room room=new BattleShipModel.Room("cycle","Cycle","Other",1,1,0,1,1,4,1,null,10,10,4,0,0.0,"target",cycle,java.util.Collections.emptyList(),null,null,null,null,50.0);
        BattleShipModel.Room target=new BattleShipModel.Room("target","Target","Other",1,0,0,1,1,0,1,1,10,10,0,0,0.0,"",null,java.util.Collections.emptyList());
        BattleShipModel.BattleFlags flags=new BattleShipModel.BattleFlags(false,false,false,false,false);
        BattleShipModel a=new BattleShipModel("A","A",java.util.Arrays.asList(gen,room),flags,100.0,new BattleShipModel.ShieldState(0.0));
        BattleShipModel b=new BattleShipModel("B","B",java.util.Collections.singletonList(target),flags,100.0,new BattleShipModel.ShieldState(0.0));
        ShipBattleEngine.Result result=new ShipBattleEngine().simulate(a,b,10,100,EnergyManager.Mode.STRICT,false,false);
        java.util.List<Integer> fired=new java.util.ArrayList<>();
        for(ShipBattleEngine.Event e:result.events)if(e.type==ShipBattleEngine.EventType.WEAPON_FIRED)fired.add(e.tick);
        assertEquals(java.util.Arrays.asList(0,8),fired);
    }
}
