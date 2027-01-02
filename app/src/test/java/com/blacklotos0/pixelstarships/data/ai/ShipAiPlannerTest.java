package com.blacklotos0.pixelstarships.data.ai;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public final class ShipAiPlannerTest {
    private static JSONObject placement(String name,int level)throws JSONException{
        return new JSONObject().put("name",name).put("level",level).put("type","test");
    }
    private static JSONObject energy(String name,int power,String role,int level)throws JSONException{
        return new JSONObject().put("name",name).put("power",power).put("role",role).put("levels",new JSONArray().put(level));
    }
    @Test public void exactLevelAndDuplicatesCountBudget()throws Exception{
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(placement("Room",2)).put(placement("Room",2))
            .put(placement("Room",3)).put(placement("Generator",1)).put(placement("Unknown",0)));
        JSONObject records=new JSONObject().put("records",new JSONArray().put(energy("Room",2,"consumer",2)).put(energy("Generator",5,"generator",1)));
        ShipAiPlanner.Context c=ShipAiPlanner.inspect(ship,records);
        assertEquals(3,c.rooms.size());assertEquals(5,c.knownGeneration);assertEquals(4,c.knownDemand);
        assertEquals(2,c.unknownEnergy);assertEquals(1,c.unknownContext);assertEquals(2,c.rooms.get(0).instances);assertNull(c.rooms.get(1).maxPower);
    }
    @Test public void conflictingEnergyNeverInventsValue()throws Exception{
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(placement("Room",2)));
        JSONObject records=new JSONObject().put("records",new JSONArray().put(energy("Room",2,"consumer",2)).put(energy("Room",3,"consumer",2)));
        ShipAiPlanner.Context c=ShipAiPlanner.inspect(ship,records);
        assertEquals(1,c.unknownEnergy);assertNull(c.rooms.get(0).maxPower);
    }
    private static void add(Map<String,JSONObject> map,String id,String name,String research)throws JSONException{
        map.put(id,new JSONObject().put("id",id).put("name_en",name).put("required_research_ru",research).put("semantics_verified",false));
    }
    @Test public void candidatePowerLimitedAndResearchValidated()throws Exception{
        Map<String,JSONObject> c=new LinkedHashMap<>(),a=new LinkedHashMap<>();
        add(c,"C001","None","");add(c,"C327","Your Ship has Active Shields","");
        add(a,"A004","Keep Current Power","");add(a,"A035","Set Maximum Power","Research");
        add(a,"A036","Set Zero Power","");add(a,"A037","Set Power To 1","");add(a,"A038","Set Power To 2","");
        add(a,"A039","Set Power To 3","");
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(placement("Room",2)));
        JSONObject records=new JSONObject().put("records",new JSONArray().put(energy("Room",2,"consumer",2)));
        ShipAiPlanner.RoomGroup group=ShipAiPlanner.inspect(ship,records).rooms.get(0);
        JSONArray proposed=ShipAiPlanner.propose(group,ShipAiPlanner.Purpose.POWER,c,a,Collections.emptySet());
        assertEquals(8,proposed.length());
        for(int i=0;i<proposed.length();i++){
            JSONObject row=proposed.getJSONObject(i);
            assertEquals("Room",row.getString("room_name"));assertEquals(2,row.getInt("room_level"));
            assertFalse(Arrays.asList("A035","A039").contains(row.getString("action_code")));
            assertFalse(row.getBoolean("action_semantics_verified"));
        }
        JSONArray unknown=ShipAiPlanner.propose(ShipAiPlanner.inspect(ship,null).rooms.get(0),ShipAiPlanner.Purpose.POWER,c,a,Collections.emptySet());
        assertEquals(4,unknown.length());
        JSONObject generator=new JSONObject().put("records",new JSONArray().put(energy("Room",2,"generator",2)));
        assertEquals(0,ShipAiPlanner.propose(ShipAiPlanner.inspect(ship,generator).rooms.get(0),ShipAiPlanner.Purpose.POWER,c,a,null).length());
    }
}
