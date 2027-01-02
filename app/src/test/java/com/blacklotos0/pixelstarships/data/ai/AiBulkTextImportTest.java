package com.blacklotos0.pixelstarships.data.ai;

import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class AiBulkTextImportTest {
    private JSONObject e(String id,String en,String ru,String research)throws Exception{
        return new JSONObject().put("id",id).put("name_en",en).put("name_ru",ru).put("required_research_ru",research);
    }
    private Map<String,JSONObject> conditions()throws Exception{
        Map<String,JSONObject> m=new LinkedHashMap<>();m.put("none",e("C001","None","Нет","-"));m.put("shield",e("C002","Enemy Shields","Щиты врага","Research"));return m;
    }
    private Map<String,JSONObject> actions()throws Exception{
        Map<String,JSONObject> m=new LinkedHashMap<>();m.put("max",e("A035","Set Maximum Power","Максимальная мощность","-"));m.put("zero",e("A036","Set Zero Power","Нулевая мощность","-"));return m;
    }
    @Test public void bulkNumberedEnglishRussianCodesAndDuplicates()throws Exception{
        AiBulkTextImport.Result r=AiBulkTextImport.parse("1. None -> Set Maximum Power\n2. Нет → Нулевая мощность\nC001 A035\nC001 A035",conditions(),actions(),null);
        assertTrue(r.errors.toString(),r.complete());assertEquals(4,r.rows.length());
        assertEquals("A036",r.rows.getJSONObject(1).getString("action_code"));assertEquals("A035",r.rows.getJSONObject(3).getString("action_code"));
    }
    @Test public void tableAndTwoLineFormat()throws Exception{
        AiBulkTextImport.Result r=AiBulkTextImport.parse("| № | Condition | Action |\n|---|---|---|\n| 1 | None | Set Maximum Power |\nCondition:None\nAction:Set Zero Power",conditions(),actions(),null);
        assertTrue(r.errors.toString(),r.complete());assertEquals(2,r.rows.length());
    }
    @Test public void rejectsUnknownAmbiguousMismatchedAndMissingResearch()throws Exception{
        Map<String,JSONObject> c=conditions();c.put("ambiguous",e("C003","None","Другое","-"));
        assertFalse(AiBulkTextImport.parse("None -> Set Maximum Power",c,actions(),null).complete());
        assertTrue(AiBulkTextImport.parse("C001 A035",c,actions(),null).complete());
        assertFalse(AiBulkTextImport.parse("C001 Enemy Shields -> A035",conditions(),actions(),null).complete());
        assertFalse(AiBulkTextImport.parse("C002 A035",conditions(),actions(),Collections.emptySet()).complete());
        assertFalse(AiBulkTextImport.parse("C001 A035\nTypo -> Set Zero Power",conditions(),actions(),null).complete());
    }
    @Test public void fiftyRowsAndJsonSupported()throws Exception{
        StringBuilder b=new StringBuilder();for(int i=0;i<50;i++)b.append("C001 A035\n");
        assertEquals(50,AiBulkTextImport.parse(b.toString(),conditions(),actions(),null).rows.length());
        assertFalse(AiBulkTextImport.parse(b+"C001 A035",conditions(),actions(),null).complete());
        assertTrue(AiBulkTextImport.parse("[{\"condition_code\":\"C001\",\"action_code\":\"A035\"}]",conditions(),actions(),null).complete());
    }
}
