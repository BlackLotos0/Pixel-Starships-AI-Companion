package com.blacklotos0.pixelstarships.data.ai;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class RoomAiSimulationSearchTest {
    @Test public void exactlyOneHundredDistinctSequencesAndSmallSpaceExhaustion(){
        List<List<Integer>> many=RoomAiSimulationSearch.generate(6,50);
        assertEquals(100,many.size());assertEquals(100,new HashSet<>(many).size());
        assertEquals(many,RoomAiSimulationSearch.generate(6,50));
        assertEquals(4,RoomAiSimulationSearch.generate(2,2).size());
        assertEquals(1,RoomAiSimulationSearch.generate(1,50).size());
        assertEquals(4,RoomAiSimulationSearch.generate(4,1).size());
    }
    private static JSONObject row(String room,String condition,String action)throws Exception{
        return new JSONObject().put("room_name",room).put("room_level",1).put("condition_code",condition).put("action_code",action);
    }
    @Test public void preservesOtherRoomsValidatesResearchAndNeverMutatesSource()throws Exception{
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(new JSONObject().put("name","A").put("level",1)).put(new JSONObject().put("name","B").put("level",1)));
        JSONArray base=new JSONArray().put(row("A","C1","A1")).put(row("B","C1","A1")).put(row("A","C2","A2"));
        JSONArray additional=new JSONArray().put(row("A","C3","A1")).put(row("B","C3","A2")).put(row("A","C4","A1"));
        Map<String,JSONObject> conditions=new LinkedHashMap<>(),actions=new LinkedHashMap<>();
        for(int i=1;i<=4;i++)conditions.put("C"+i,new JSONObject().put("id","C"+i).put("required_research_ru",i==4?"locked":"-"));
        for(int i=1;i<=2;i++)actions.put("A"+i,new JSONObject().put("id","A"+i));
        String initial=base.toString(),originalSaved=additional.toString();
        RoomAiSimulationSearch.Prepared p=RoomAiSimulationSearch.prepare(base,RoomAiSimulationSearch.scopes(ship,base).get(0),
            Collections.singletonMap("saved",additional),conditions,actions,Collections.emptySet());
        assertEquals(100,p.variants.size());assertEquals(6,p.poolSize);assertEquals(1,p.skipped);
        Set<String> keys=new HashSet<>();
        for(JSONArray v:p.variants.values()){
            assertTrue(v.length()<=50);
            assertEquals("B",v.getJSONObject(v.length()-1).getString("room_name"));
            assertEquals(base.getJSONObject(1).toString(),v.getJSONObject(v.length()-1).toString());
            assertTrue(keys.add(v.toString()));
            for(int i=0;i<v.length()-1;i++)assertNotEquals("C4",v.getJSONObject(i).getString("condition_code"));
        }
        assertEquals(initial,base.toString());assertEquals(originalSaved,additional.toString());
    }
}
