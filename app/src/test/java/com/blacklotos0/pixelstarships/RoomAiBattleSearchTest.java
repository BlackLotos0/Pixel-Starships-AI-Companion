package com.blacklotos0.pixelstarships;
import com.blacklotos0.pixelstarships.core.*;
import com.blacklotos0.pixelstarships.data.ai.*;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class RoomAiBattleSearchTest {
    private JSONObject room(String name,int x)throws Exception{
        return new JSONObject().put("name",name).put("level",1).put("x",x).put("y",0).put("width",1).put("height",1).put("hp",10).put("max_hp",10).put("power",0).put("priority",1);
    }
    private JSONObject row(String name,String c,String a)throws Exception{
        return new JSONObject().put("room_name",name).put("room_level",1).put("condition_code",c).put("action_code",a);
    }
    @Test public void exactInstanceReplacesGroupWithoutRemovingOtherRoomGroup()throws Exception{
        String lid=RoomIdentity.newId(),first=RoomIdentity.newId(),second=RoomIdentity.newId();
        JSONObject ship=new JSONObject().put("layout_id",lid).put("rooms",new JSONArray().put(room("Lab",0).put("instance_id",first)).put(room("Lab",1).put("instance_id",second)));
        JSONObject binding=row("Lab","C001","A036").put("room_layout_id",lid).put("room_instance_id",first);
        JSONArray script=new JSONArray().put(row("Lab","C001","A035")).put(binding);
        BattleSnapshotMapper.Result mapped=new BattleSnapshotMapper(null).map(ship,"A",script);
        assertEquals(1,mapped.ship.rooms.get(0).aiRows.size());
        assertEquals("A036",mapped.ship.rooms.get(0).aiRows.get(0).actionCode);
        assertEquals(1,mapped.ship.rooms.get(1).aiRows.size());
        assertEquals("A035",mapped.ship.rooms.get(1).aiRows.get(0).actionCode);
        assertEquals(2,RoomAiSimulationSearch.scopes(ship,script).size());
        ship.put("rooms",new JSONArray().put(ship.getJSONArray("rooms").getJSONObject(0)));
        assertEquals(1,RoomAiSimulationSearch.scopes(ship,script).size());
        assertTrue(RoomAiSimulationSearch.scopes(ship,script).get(0).label.contains("отдельный отсек"));
    }
    @Test public void oneHundredCandidatesActuallyReachIndependentBattleRuns()throws Exception{
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(room("Lab",0)));
        JSONArray base=new JSONArray().put(row("Lab","C001","A035")).put(row("Lab","C601","A036")).put(row("Lab","C602","A035"));
        Map<String,JSONObject> conditions=new LinkedHashMap<>(),actions=new LinkedHashMap<>();
        for(String c:Arrays.asList("C001","C601","C602"))conditions.put(c,new JSONObject().put("id",c));
        for(String a:Arrays.asList("A035","A036"))actions.put(a,new JSONObject().put("id",a));
        RoomAiSimulationSearch.Prepared p=RoomAiSimulationSearch.prepare(base,RoomAiSimulationSearch.scopes(ship,base).get(0),null,conditions,actions,null);
        assertEquals(100,p.variants.size());
        BattleSnapshotMapper mapper=new BattleSnapshotMapper(null);
        BattleShipModel enemy=mapper.map(ship,"B").ship;
        int runs=0;
        for(JSONArray variant:p.variants.values()){
            BattleShipModel own=mapper.map(ship,"A",variant).ship;
            assertEquals(variant.length(),own.rooms.get(0).aiRows.size());
            ShipBattleEngine.Result result=new ShipBattleEngine().simulate(own,enemy,3,50,0);
            assertEquals(3,result.ticksRun);runs++;
        }
        assertEquals(100,runs);
    }
}
