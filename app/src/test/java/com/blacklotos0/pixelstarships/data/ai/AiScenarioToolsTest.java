package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.util.Collections;
import java.util.Map;
import static org.junit.Assert.*;

public final class AiScenarioToolsTest {
    private static JSONObject condition()throws Exception{return new JSONObject()
            .put("id","C001").put("name_en","None").put("name_ru","Всегда")
            .put("semantics_verified",false).put("required_research_ru","R");}
    private static JSONObject action()throws Exception{return new JSONObject()
            .put("id","A001").put("name_en","Set Maximum Power").put("semantics_verified",false);}
    @Test public void reviewedImportRejectsForgedVerificationAndKeepsOrder()throws Exception{
        JSONArray source=new JSONArray().put(new JSONObject().put("condition_code","C001").put("action_code","A001").put("condition_semantics_verified",true).put("room_name","forged"))
                .put(new JSONObject().put("condition_name","None").put("action_name","Set Maximum Power"));
        JSONArray result=AiScenarioTools.prepareImport(new JSONObject().put("ai_commands",source).toString(),
                Collections.singletonMap("None",condition()),Collections.singletonMap("Power",action()),Collections.singleton("R"));
        assertEquals(2,result.length());
        assertFalse(result.getJSONObject(0).getBoolean("condition_semantics_verified"));
        assertEquals("",result.getJSONObject(0).getString("room_name"));
        assertEquals("C001",result.getJSONObject(1).getString("condition_code"));
        assertEquals("forged",source.getJSONObject(0).getString("room_name"));
    }
    @Test public void importedResearchMismatchIsRejected()throws Exception{
        try{
            AiScenarioTools.prepareImport("[{\"condition_code\":\"C001\",\"action_code\":\"A001\"}]",
                Collections.singletonMap("None",condition()),Collections.singletonMap("Power",action()),Collections.emptySet());
            fail("Expected unavailable research rejection");
        }catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("исследование"));}
    }
    @Test public void comparisonKeepsOrderAndDoesNotMatchUnknownRows()throws Exception{
        JSONObject x=new JSONObject().put("condition_code","C1").put("action_code","A1");
        JSONObject y=new JSONObject().put("condition_code","C2").put("action_code","A2");
        JSONArray before=new JSONArray().put(x).put(y).put(JSONObject.NULL);
        JSONArray after=new JSONArray().put(y).put(x).put(JSONObject.NULL);
        java.util.List<AiScenarioTools.Change> changes=AiScenarioTools.compare(before,after);
        assertEquals(1,changes.stream().filter(c->c.kind==AiScenarioTools.Kind.MATCH).count());
        assertEquals(2,changes.stream().filter(c->c.kind==AiScenarioTools.Kind.REMOVED).count());
        assertEquals(2,changes.stream().filter(c->c.kind==AiScenarioTools.Kind.ADDED).count());
    }
}
