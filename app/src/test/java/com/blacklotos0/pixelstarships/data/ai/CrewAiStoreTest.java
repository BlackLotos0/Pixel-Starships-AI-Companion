package com.blacklotos0.pixelstarships.data.ai;
import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;

public class CrewAiStoreTest {
    private final Map<String,String> memory=new HashMap<>();
    private CrewAiStore store(){return new CrewAiStore(new CrewAiStore.Backend(){
        public String read(String p){return memory.get(p);}
        public void write(String p,String v){memory.put(p,v);}
    });}
    private JSONObject entry(String id,String name,String research)throws Exception{return new JSONObject()
        .put("id",id).put("name_en",name).put("name_ru",name+" RU").put("required_research_ru",research);}
    private JSONArray pair(String c,String a)throws Exception{return new JSONArray().put(new JSONObject().put("condition_code",c).put("action_code",a).put("room_name","Not crew"));}
    @Test public void sameDesignDistinctMembersAndProfileIsolation()throws Exception{
        CrewAiStore store=store();CrewAiStore.Member a=store.create(" Alpha ","42","Same","First"),b=store.create("Alpha","42","Same","Second");
        assertNotEquals(a.instanceId,b.instanceId);assertEquals(a.designId,b.designId);assertEquals(2,store().list("alpha").size());assertTrue(store.list("beta").isEmpty());
        store.rename("alpha",a.instanceId,"Renamed");assertEquals("Renamed",store.list("alpha").get(0).alias);
        assertThrows(IllegalArgumentException.class,()->store.remove("beta",a.instanceId));
        store.remove("alpha",a.instanceId);assertEquals(b.instanceId,store.list("alpha").get(0).instanceId);
    }
    @Test public void exactRowsValidatedOrderedAndIndependent()throws Exception{
        CrewAiStore store=store();CrewAiStore.Member a=store.create("p","42","Same","One"),b=store.create("p","42","Same","Two");
        Map<String,JSONObject> c=new LinkedHashMap<>(),acts=new LinkedHashMap<>();
        c.put("C1",entry("C1","A",""));c.put("C2",entry("C2","B",""));
        acts.put("A1",entry("A1","Act",""));
        JSONArray input=pair("C2","A1");input.put(pair("C1","A1").getJSONObject(0));
        store.replaceRows("p",a.instanceId,input,c,acts,null);
        JSONArray persisted=store().list("p").get(0).rows();assertEquals("C2",persisted.getJSONObject(0).getString("condition_code"));
        assertEquals("C1",persisted.getJSONObject(1).getString("condition_code"));assertFalse(persisted.getJSONObject(0).has("room_name"));
        assertEquals(0,store.list("p").get(1).rows().length());
        assertThrows(IllegalArgumentException.class,()->store.replaceRows("p",a.instanceId,pair("missing","A1"),c,acts,null));
        assertEquals(2,store.list("p").get(0).rows().length());
        persisted.remove(0);assertEquals(2,store.list("p").get(0).rows().length());
        store.replaceRows("p",a.instanceId,new JSONArray(),c,acts,null);assertEquals(0,store.list("p").get(0).rows().length());
    }
    @Test public void profileResearchAndCorruptDataNeverOverwritten()throws Exception{
        CrewAiStore store=store();CrewAiStore.Member a=store.create("p","1","Crew","One");
        Map<String,JSONObject> c=Collections.singletonMap("C1",entry("C1","A","Research"));
        Map<String,JSONObject> acts=Collections.singletonMap("A1",entry("A1","Act",""));
        assertThrows(IllegalArgumentException.class,()->store.replaceRows("p",a.instanceId,pair("C1","A1"),c,acts,Collections.emptySet()));
        assertEquals(0,store.list("p").get(0).rows().length());
        store.replaceRows("p",a.instanceId,pair("C1","A1"),c,acts,Collections.singleton("Research"));
        assertThrows(IllegalArgumentException.class,()->store.create("p","2","Other","one"));
        memory.put("p","{\"version\":999,\"members\":[]}");
        assertThrows(IllegalArgumentException.class,()->store.create("p","2","Other","Two"));
        assertTrue(memory.get("p").contains("999"));
    }
}
