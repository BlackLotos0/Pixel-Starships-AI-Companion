package com.blacklotos0.pixelstarships.data.ai;

import com.blacklotos0.pixelstarships.core.BattleShipModel;
import com.blacklotos0.pixelstarships.core.ShipBattleEngine;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class BattleAiAssignmentsTest {
    @Test public void unknownShieldStateIsNotUnboxedAndKnownValuesTakePrecedence(){
        assertNull(BattleAiAssignments.shieldState(null,null,null));
        assertEquals(Boolean.FALSE,BattleAiAssignments.shieldState(null,null,false));
        assertEquals(Boolean.TRUE,BattleAiAssignments.shieldState(null,30.0,false));
        assertEquals(Boolean.FALSE,BattleAiAssignments.shieldState(0.0,30.0,true));
    }
    @Test public void unknownShieldDuringModeledImpactDoesNotThrow(){
        BattleShipModel.Room gen=modelRoom("gen","Reactor",0,1,2,Collections.emptyList());
        BattleShipModel.Room gun=new BattleShipModel.Room("room","Consumer","Other",2,1,0,1,1,1,2,null,10,10,1,
            0,0.0,"target",new BattleShipModel.Weapon(1,0,1.0,0,1.0,"system",0),Collections.emptyList());
        BattleShipModel a=new BattleShipModel("a","A",Arrays.asList(gen,gun),new BattleShipModel.BattleFlags(false,false,false,null,false),20.0);
        BattleShipModel.Room target=modelRoom("target","Reactor",0,1,1,Collections.emptyList());
        BattleShipModel b=new BattleShipModel("b","B",Collections.singletonList(target),new BattleShipModel.BattleFlags(false,null,false,false,false),20.0);
        ShipBattleEngine.Result result=new ShipBattleEngine().simulate(a,b,1,50);
        assertTrue(result.partial);
        assertTrue(result.events.stream().anyMatch(e->e.message.contains("Shield state unknown")));
    }
    private static JSONObject place(String name,int x)throws Exception{
        return new JSONObject().put("name",name).put("level",2).put("x",x).put("y",0);
    }
    private static JSONObject row(String name,String condition,String action)throws Exception{
        return new JSONObject().put("room_name",name).put("room_level",2).put("condition_code",condition).put("action_code",action);
    }
    private static JSONObject ship(JSONObject... placements)throws Exception{
        JSONArray rooms=new JSONArray();for(JSONObject p:placements)rooms.put(p);
        return new JSONObject().put("name","Ship").put("rooms",rooms);
    }
    private static List<BattleShipModel.AiRow> mapped(BattleAiAssignments.Plan plan,JSONArray assembled,int index)throws Exception{
        JSONArray rooms=plan.snapshot.getJSONArray("rooms");List<BattleShipModel.AiRow> result=new ArrayList<>();
        for(int i=0;i<assembled.length();i++){
            JSONObject r=assembled.getJSONObject(i);
            if(RoomIdentity.matches(r,rooms.getJSONObject(index),plan.snapshot.getString("layout_id"),RoomIdentity.counts(rooms)))
                result.add(new BattleShipModel.AiRow(i,2,r.getString("condition_code"),r.getString("action_code")));
        }
        return result;
    }
    @Test public void separateScriptsOnDuplicateAndDifferentRoomsWithoutMutatingSavedData()throws Exception{
        JSONObject original=ship(place("Lab",0),place("Lab",1),place("Shield",2));String before=original.toString();
        JSONArray active=new JSONArray().put(row("Lab","C001","A035")).put(row("Lab","C001","A036"));
        JSONArray alternate=new JSONArray().put(row("Lab","C001","A037")).put(row("Shield","C001","A035"));
        Map<String,JSONArray> saved=Collections.singletonMap("alternative",alternate);
        BattleAiAssignments.Plan plan=BattleAiAssignments.prepare(original,active,saved,true);
        assertEquals(1,plan.rooms.get(0).defaultIndex);assertEquals(1,plan.rooms.get(1).defaultIndex);
        JSONArray combined=plan.assemble(new int[]{1,2,1});
        assertEquals(4,combined.length());assertEquals(2,mapped(plan,combined,0).size());
        assertEquals("A035",mapped(plan,combined,0).get(0).actionCode);
        assertEquals("A036",mapped(plan,combined,0).get(1).actionCode);
        assertEquals("A037",mapped(plan,combined,1).get(0).actionCode);
        assertEquals("A035",mapped(plan,combined,2).get(0).actionCode);
        assertEquals(before,original.toString());assertFalse(active.getJSONObject(0).has("room_instance_id"));
        assertEquals(0,plan.assemble(new int[]{0,0,0}).length());
    }
    @Test public void boundRowsCannotLeakToOtherRoomOrShipAndTakePrecedence()throws Exception{
        JSONObject original=ship(place("Lab",0),place("Lab",1));String layout=RoomIdentity.newId();
        original.put("layout_id",layout);RoomIdentity.ensureUniqueIds(original.getJSONArray("rooms"));
        String id=original.getJSONArray("rooms").getJSONObject(0).getString("instance_id");
        JSONObject bound=row("Lab","C001","A036").put("room_layout_id",layout).put("room_instance_id",id);
        JSONArray active=new JSONArray().put(bound).put(row("Lab","C001","A035"));
        BattleAiAssignments.Plan own=BattleAiAssignments.prepare(original,active,null,true);
        JSONArray configured=own.assemble(new int[]{1,1});
        assertEquals("A036",mapped(own,configured,0).get(0).actionCode);
        assertEquals("A035",mapped(own,configured,1).get(0).actionCode);
        BattleAiAssignments.Plan enemy=BattleAiAssignments.prepare(ship(place("Lab",0)),new JSONArray().put(bound),null,false);
        assertEquals(1,enemy.rooms.get(0).options.size());
        assertEquals(0,enemy.rooms.get(0).defaultIndex);
    }
    private static BattleShipModel.Room modelRoom(String id,String name,int x,int priority,Integer generated,List<BattleShipModel.AiRow> rows){
        return new BattleShipModel.Room(id,name,"Other",2,x,0,1,1,0,priority,generated,10,10,2,0,0.0,"",null,rows);
    }
    @Test public void multipleRoomCyclesShareEnergyAndBothSidesRunEvenWithZeroLogRetention()throws Exception{
        JSONObject a=ship(place("Lab",0),place("Shield",1)),b=ship(place("Lab",0));
        Map<String,JSONArray> saved=new LinkedHashMap<>();
        saved.put("first",new JSONArray().put(row("Lab","C001","A035")).put(row("Lab","C001","A036")));
        saved.put("second",new JSONArray().put(row("Shield","C001","A035")).put(row("Shield","C999","A036")));
        BattleAiAssignments.Plan p=BattleAiAssignments.prepare(a,null,saved,true),q=BattleAiAssignments.prepare(b,null,saved,false);
        JSONArray ar=p.assemble(new int[]{1,1}),br=q.assemble(new int[]{1});
        BattleShipModel sa=new BattleShipModel("a","A",Arrays.asList(
            modelRoom("gen","Reactor",2,1,2,Collections.emptyList()),
            modelRoom("r1","Lab",0,1,null,mapped(p,ar,0)),
            modelRoom("r2","Shield",1,2,null,mapped(p,ar,1))));
        BattleShipModel sb=new BattleShipModel("b","B",Arrays.asList(
            modelRoom("gen","Reactor",1,1,2,Collections.emptyList()),
            modelRoom("r1","Lab",0,1,null,mapped(q,br,0))));
        ShipBattleEngine engine=new ShipBattleEngine();ShipBattleEngine.Result result=engine.simulate(sa,sb,4,50,0);
        assertTrue(result.events.isEmpty());assertEquals(4,result.attackerMetrics.rooms.get(1).executed);
        assertEquals(2,result.attackerMetrics.rooms.get(2).executed);
        assertEquals(2,result.attackerMetrics.rooms.get(2).unknown);
        assertEquals(4,result.defenderMetrics.rooms.get(1).executed);
        assertTrue(result.attackerMetrics.rooms.get(2).powerStarved>0);
        assertEquals(0,result.defenderMetrics.rooms.get(1).powerStarved);
        ShipBattleEngine.Result full=engine.simulate(sa,sb,4,50);
        assertEquals(full.attackerMetrics.rooms.get(2).powerStarved,result.attackerMetrics.rooms.get(2).powerStarved);
    }
}
