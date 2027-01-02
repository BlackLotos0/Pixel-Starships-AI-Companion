package com.blacklotos0.pixelstarships;

import org.json.*;
import org.junit.Test;
import java.util.*;
import com.blacklotos0.pixelstarships.data.ai.CrewAiStore;
import static org.junit.Assert.*;

public class CrewRoomPlacementTest {
    private final Map<String,String> memory=new HashMap<>();
    private final CrewAiStore roster=new CrewAiStore(new CrewAiStore.Backend(){
        public String read(String p){return memory.get(p);}
        public void write(String p,String doc){memory.put(p,doc);}
    });
    private JSONObject room(String name,int x,JSONArray crew)throws Exception{
        JSONObject room=new JSONObject().put("name",name).put("x",x).put("height",1).put("width",3)
            .put("hp",5).put("max_hp",10).put("repair_hp_per_tick_per_stat",0.1);
        if(crew!=null)room.put(CrewRoomPlacement.KEY,crew);
        return room;
    }
    @Test public void rosterRepairPersistsAndCopiesExactMembers()throws Exception{
        CrewAiStore.Member a=roster.create("p","1","Same","One"),b=roster.create("p","1","Same","Two");
        assertNull(a.repairStat);roster.setRepairStat("p",a.instanceId,2.0);roster.setRepairStat("p",b.instanceId,3.0);
        List<CrewAiStore.Member> members=roster.list("p");
        JSONArray crew=new JSONArray().put(CrewRoomPlacement.snapshot(members.get(0))).put(CrewRoomPlacement.snapshot(members.get(1)));
        JSONObject r=room("Room",0,crew).put("repair_stats",new JSONArray().put(999));
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(r));
        BattleSnapshotMapper.Result result=new BattleSnapshotMapper(null).map(ship,"A");
        assertEquals(5.0,result.ship.rooms.get(0).repair.repairStatSum,0.0);
        assertEquals(2,result.ship.rooms.get(0).repair.friendlyCrew);
        roster.setRepairStat("p",a.instanceId,7.0);
        assertEquals(5.0,new BattleSnapshotMapper(null).map(ship,"A").ship.rooms.get(0).repair.repairStatSum,0.0);
        assertThrows(IllegalArgumentException.class,()->roster.setRepairStat("p",a.instanceId,-1.0));
        roster.setRepairStat("p",a.instanceId,null);assertNull(roster.list("p").get(0).repairStat);
    }
    @Test public void duplicateOrUnknownCrewCannotInflateRepair()throws Exception{
        CrewAiStore.Member a=roster.create("p","1","Name","One");roster.setRepairStat("p",a.instanceId,2.0);
        JSONObject one=CrewRoomPlacement.snapshot(roster.list("p").get(0));JSONArray crew=new JSONArray().put(one);
        JSONObject left=room("A",0,crew),right=room("B",1,crew);
        JSONArray placed=new JSONArray().put(left).put(right);
        assertTrue(CrewRoomPlacement.occupiedElsewhere(placed,0).contains(a.instanceId));
        BattleSnapshotMapper.Result result=new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",placed),"A");
        assertNull(result.ship.rooms.get(0).repair);assertNull(result.ship.rooms.get(1).repair);
        JSONObject unknown=room("C",0,new JSONArray().put(CrewRoomPlacement.snapshot(a))).put("repair_stats",new JSONArray().put(9));
        assertNull(new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",new JSONArray().put(unknown)),"A").ship.rooms.get(0).repair);
    }
    @Test public void manualLegacyAndExplicitNoCrewRemainDistinct()throws Exception{
        JSONObject legacy=room("Legacy",0,null).put("repair_stats",new JSONArray().put(4));
        JSONObject empty=room("Empty",1,new JSONArray()).put("repair_stats",new JSONArray().put(8));
        BattleSnapshotMapper.Result r=new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",new JSONArray().put(legacy).put(empty)),"A");
        assertEquals(4.0,r.ship.rooms.get(0).repair.repairStatSum,0.0);
        assertEquals(0.0,r.ship.rooms.get(1).repair.repairStatSum,0.0);
    }
    @Test public void geometryLimitsEachSideAndAndroidCapacity()throws Exception{
        JSONObject r=room("Android Studio",0,null).put("width",2).put("android_occupied",2).put("android_capacity",99)
            .put("reload_ticks",10).put("initial_reload_ticks",0);
        CrewRoomPlacement.validateCapacity(r,2,2);
        assertThrows(IllegalArgumentException.class,()->CrewRoomPlacement.validateCapacity(r,3,0));
        BattleSnapshotMapper.Result mapped=new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",new JSONArray().put(r)),"A");
        assertEquals(2,mapped.ship.rooms.get(0).android.capacity);
        r.put("android_occupied",3);mapped=new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",new JSONArray().put(r)),"A");
        assertNull(mapped.ship.rooms.get(0).android);
    }
}
