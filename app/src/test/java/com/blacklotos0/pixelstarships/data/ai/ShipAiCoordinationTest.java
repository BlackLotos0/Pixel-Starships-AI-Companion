package com.blacklotos0.pixelstarships.data.ai;
import com.blacklotos0.pixelstarships.core.CrossRoomAiAudit;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class ShipAiCoordinationTest {
    private static JSONObject room(String name,int power)throws JSONException{return new JSONObject().put("name",name).put("level",1).put("power",power);}
    private static JSONObject energy(String name,int power,String role)throws JSONException{return new JSONObject().put("name",name).put("levels",new JSONArray().put(1)).put("role",role).put("power",power);}
    private static JSONArray script(String name,String action)throws JSONException{return new JSONArray().put(new JSONObject().put("room_name",name).put("room_level",1).put("condition_code","C001").put("action_code",action));}
    @Test public void comparesTwoRoomsAndRejectsUnbound()throws Exception{
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(room("G",0)).put(room("A",0)).put(room("B",0)));
        JSONObject energy=new JSONObject().put("records",new JSONArray().put(energy("G",3,"generator")).put(energy("A",2,"consumer")).put(energy("B",2,"consumer")));
        Map<String,JSONArray> sources=new LinkedHashMap<>();sources.put("A max",script("A","A035"));sources.put("A zero",script("A","A036"));
        sources.put("B max",script("B","A035"));sources.put("B zero",script("B","A036"));sources.put("stale",script("X","A035"));
        Map<String,JSONObject> c=Collections.singletonMap("None",new JSONObject().put("id","C001").put("name_en","None"));
        Map<String,JSONObject> a=new LinkedHashMap<>();a.put("max",new JSONObject().put("id","A035").put("name_en","Set Maximum Power"));a.put("zero",new JSONObject().put("id","A036").put("name_en","Set Zero Power"));
        CrossRoomAiAudit.Phase phase=new CrossRoomAiAudit.Phase(10,null,null,null,Collections.emptyMap());
        ShipAiCoordination.Report report=ShipAiCoordination.compare(ship,energy,sources,c,a,null,phase,true);
        assertEquals(4,report.evaluated);assertEquals(0,report.top.get(0).over);assertEquals(10,report.top.get(3).over);
        assertTrue(report.warnings.stream().anyMatch(w->w.contains("stale")));
    }
}
