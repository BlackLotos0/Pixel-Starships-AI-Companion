package com.blacklotos0.pixelstarships.data.ai;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class RoomIdentityTest {
    private static JSONObject room(int x)throws JSONException{return new JSONObject().put("name","Same").put("level",2).put("x",x).put("y",0);}
    private static JSONObject bound(String layout,String id)throws JSONException{return new JSONObject().put("room_name","Same").put("room_level",2)
        .put("room_layout_id",layout).put("room_instance_id",id).put("condition_code","C001").put("action_code","A035");}
    @Test public void stableAfterMoveNoDuplicateInheritance()throws Exception{
        JSONObject a=room(0),b=room(2);JSONArray rooms=new JSONArray().put(a).put(b);RoomIdentity.ensureUniqueIds(rooms);
        String first=a.getString("instance_id"),second=b.getString("instance_id"),layout=RoomIdentity.newId();
        assertNotEquals(first,second);a.put("x",5);RoomIdentity.ensureUniqueIds(rooms);assertEquals(first,a.getString("instance_id"));
        JSONObject row=bound(layout,first);
        assertTrue(RoomIdentity.matches(row,a,layout,RoomIdentity.counts(rooms)));
        assertFalse(RoomIdentity.matches(row,b,layout,RoomIdentity.counts(rooms)));
        assertFalse(RoomIdentity.matches(row,a,RoomIdentity.newId(),RoomIdentity.counts(rooms)));
        b.put("instance_id",first);assertFalse(RoomIdentity.matches(row,a,layout,RoomIdentity.counts(rooms)));
        RoomIdentity.ensureUniqueIds(rooms);assertNotEquals(first,a.getString("instance_id"));assertNotEquals(first,b.getString("instance_id"));
    }
    @Test public void optimizerDoesNotMergeSameNameInstancesOrImportForgedBinding()throws Exception{
        String layout=RoomIdentity.newId();
        JSONObject a=bound(layout,RoomIdentity.newId()),b=bound(layout,RoomIdentity.newId());
        Map<String,JSONObject> c=Collections.singletonMap("None",new JSONObject().put("id","C001").put("name_en","None"));
        Map<String,JSONObject> act=Collections.singletonMap("Max",new JSONObject().put("id","A035").put("name_en","Set Maximum Power"));
        JSONArray rows=new JSONArray().put(a).put(b);
        AiScenarioTools.OptimizerPool pool=AiScenarioTools.buildOptimizerPool(rows,c,act,null,true);
        assertEquals(2,pool.rows.size());assertTrue(pool.mixedContext);
        assertEquals(a.getString("room_instance_id"),pool.rows.get(0).getString("room_instance_id"));
        JSONArray imported=AiScenarioTools.prepareImport(rows.toString(),c,act,null);
        assertFalse(imported.getJSONObject(0).has("room_instance_id"));
        assertNotEquals(BattleEvidenceStore.scriptVersion(new JSONArray().put(a)),BattleEvidenceStore.scriptVersion(new JSONArray().put(b)));
    }
    @Test public void plannerUsesExactInstancesAndJointComparison()throws Exception{
        JSONArray rooms=new JSONArray().put(room(0).put("power",0)).put(room(2).put("power",0));
        RoomIdentity.ensureUniqueIds(rooms);String layout=RoomIdentity.newId();
        JSONObject ship=new JSONObject().put("layout_id",layout).put("rooms",rooms);
        JSONObject energy=new JSONObject().put("records",new JSONArray().put(new JSONObject().put("name","Same").put("role","consumer").put("power",2).put("levels",new JSONArray().put(2))));
        ShipAiPlanner.Context context=ShipAiPlanner.inspect(ship,energy);
        assertEquals(1,context.rooms.size());assertEquals(2,context.individualRooms.size());
        Map<String,JSONObject> c=Collections.singletonMap("None",new JSONObject().put("id","C001").put("name_en","None"));
        Map<String,JSONObject> act=Collections.singletonMap("Max",new JSONObject().put("id","A035").put("name_en","Set Maximum Power"));
        Map<String,JSONArray> sources=new LinkedHashMap<>();
        for(ShipAiPlanner.RoomGroup r:context.individualRooms){
            JSONArray proposed=ShipAiPlanner.propose(r,ShipAiPlanner.Purpose.POWER,c,act,null);
            assertEquals(1,proposed.length());assertEquals(r.instanceId,proposed.getJSONObject(0).getString("room_instance_id"));
            sources.put("room "+r.x,proposed);
        }
        ShipAiCoordination.Report report=ShipAiCoordination.compare(ship,energy,sources,c,act,null,
            new com.blacklotos0.pixelstarships.core.CrossRoomAiAudit.Phase(5,null,null,null,Collections.emptyMap()),true);
        assertEquals(1,report.evaluated);assertEquals(2,report.top.get(0).assignments.size());assertEquals(4,report.top.get(0).peak);
    }
}
