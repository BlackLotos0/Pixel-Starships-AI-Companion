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
    @Test public void duplicateCodesStayAmbiguousAfterIndexing()throws Exception{
        Map<String,JSONObject> duplicates=new java.util.LinkedHashMap<>();
        duplicates.put("first",condition());duplicates.put("second",condition());
        try{
            AiScenarioTools.prepareImport("[{\"condition_code\":\"c001\",\"action_code\":\"A001\"}]",
                duplicates,Collections.singletonMap("Power",action()),Collections.singleton("R"));
            fail("Expected ambiguous ID rejection");
        }catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("неоднозначна"));}
    }
    @Test public void poolPreservesOrderContextAndAuthoritativeMetadata()throws Exception{
        Map<String,JSONObject> conditions=new java.util.LinkedHashMap<>(),actions=new java.util.LinkedHashMap<>();
        conditions.put("one",condition());conditions.put("two",new JSONObject().put("id","C002").put("name_en","Second"));
        actions.put("one",action());actions.put("two",new JSONObject().put("id","A002").put("name_en","Other"));
        JSONObject first=new JSONObject().put("condition_code","C001").put("action_code","A001").put("room_name","Room").put("room_level",2);
        JSONObject second=new JSONObject().put("condition_code","C002").put("action_code","A002").put("room_name","Room").put("room_level",2).put("action_semantics_verified",true);
        JSONArray source=new JSONArray().put(first).put(second).put(first).put(new JSONObject());
        AiScenarioTools.OptimizerPool pool=AiScenarioTools.buildOptimizerPool(source,conditions,actions,Collections.singleton("R"),true);
        assertEquals(4,pool.rows.size());assertEquals(1,pool.skipped);assertFalse(pool.mixedContext);assertFalse(pool.clipped);
        assertEquals("C001",pool.rows.get(2).getString("condition_code"));assertEquals("A002",pool.rows.get(2).getString("action_code"));
        assertEquals("R",pool.rows.get(2).getString("condition_research"));assertFalse(pool.rows.get(2).getBoolean("action_semantics_verified"));
        assertEquals(2,pool.rows.get(2).getInt("room_level"));assertTrue(second.getBoolean("action_semantics_verified"));
        second.put("room_level",3);
        pool=AiScenarioTools.buildOptimizerPool(source,conditions,actions,Collections.singleton("R"),true);
        assertTrue(pool.mixedContext);assertEquals(2,pool.rows.size());
    }
    @Test public void poolCapAndIndependentNameLookup()throws Exception{
        Map<String,JSONObject> conditions=new java.util.LinkedHashMap<>(),actions=new java.util.LinkedHashMap<>();
        JSONArray source=new JSONArray();
        for(int i=0;i<10;i++){
            String c="C"+i,a="A"+i;
            conditions.put(c,new JSONObject().put("id",c).put("name_en","Condition "+i));
            actions.put(a,new JSONObject().put("id",a).put("name_en","Action "+i));
            source.put(new JSONObject().put("condition_name","Condition "+i).put("action_name","Action "+i));
        }
        AiScenarioTools.OptimizerPool pool=AiScenarioTools.buildOptimizerPool(source,conditions,actions,null,true);
        assertEquals(50,pool.rows.size());assertTrue(pool.clipped);assertEquals(0,pool.skipped);
        for(int i=0;i<10;i++)assertEquals("C"+i,pool.rows.get(i).getString("condition_code"));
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
