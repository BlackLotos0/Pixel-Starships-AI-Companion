package com.blacklotos0.pixelstarships;
import com.blacklotos0.pixelstarships.data.ai.RoomIdentity;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShipRoomInventoryTest {
    private JSONObject room(String name,int x,int y)throws Exception{
        return new JSONObject().put("instance_id",RoomIdentity.newId()).put("name",name).put("level",4)
            .put("x",x).put("y",y).put("width",1).put("height",1).put("power",3).put("priority",2)
            .put("repair_stats",new JSONArray().put(4)).put("crew_reload_stat_sum",50);
    }
    @Test public void completeRoundTripKeepsIdentityAndSettings()throws Exception{
        JSONObject original=room("Tactical Nuke Launcher",1,1);
        String id=original.getString("instance_id");
        JSONArray installed=new JSONArray().put(original);
        ShipRoomInventory stored=ShipRoomInventory.remove(installed,new JSONArray(),0);
        assertEquals(1,installed.length());assertEquals(0,stored.installed.length());assertEquals(1,stored.stored.length());
        assertNull(RoomLimitPolicy.violation(stored.installed,14,"ТПУ"));
        ShipRoomInventory persisted=ShipRoomInventory.read(stored.encode());
        ShipRoomInventory placed=ShipRoomInventory.place(persisted.installed,persisted.stored,id,2,1,14,5,5,"");
        assertEquals(0,placed.stored.length());assertEquals(1,placed.installed.length());
        JSONObject r=placed.installed.getJSONObject(0);
        assertEquals(id,r.getString("instance_id"));assertEquals(2,r.getInt("x"));assertEquals(4,r.getInt("level"));
        assertEquals(3,r.getInt("power"));assertEquals(50,r.getInt("crew_reload_stat_sum"));
        assertEquals(original.getJSONArray("repair_stats").toString(),r.getJSONArray("repair_stats").toString());
        assertEquals(1,persisted.stored.length());assertEquals(1,original.getInt("x"));
        assertNotNull(RoomLimitPolicy.violation(placed.installed,14,"Tactical Nuke Launcher"));
    }
    @Test public void invalidReinstallationNeverConsumesStoredRoom()throws Exception{
        JSONObject candidate=room("Tactical Nuke Launcher",1,1);
        String id=candidate.getString("instance_id");
        JSONArray stored=new JSONArray().put(candidate);
        JSONArray installed=new JSONArray().put(room("ТПУ",0,0));
        assertThrows(IllegalArgumentException.class,()->ShipRoomInventory.place(installed,stored,id,2,2,14,5,5,""));
        assertThrows(IllegalArgumentException.class,()->ShipRoomInventory.place(new JSONArray(),stored,id,-1,0,14,5,5,""));
        assertThrows(IllegalArgumentException.class,()->ShipRoomInventory.place(new JSONArray(),stored,id,0,0,14,2,2,"0111"));
        assertEquals(1,stored.length());assertEquals(1,installed.length());
        JSONObject blocker=room("Other",2,2);
        assertThrows(IllegalArgumentException.class,()->ShipRoomInventory.place(new JSONArray().put(blocker),stored,id,2,2,14,5,5,""));
    }
    @Test public void legacySnapshotsAndDuplicateCrew()throws Exception{
        assertEquals(0,ShipRoomInventory.read("{\"rooms\":[]}").stored.length());
        JSONObject a=room("A",1,1),b=room("B",2,2);
        String crew=UUIDString();
        JSONArray assigned=new JSONArray().put(new JSONObject().put("instance_id",crew).put("repair_stat",2));
        a.put("initial_crew",assigned);b.put("initial_crew",assigned);
        assertThrows(IllegalArgumentException.class,()->ShipRoomInventory.place(new JSONArray().put(a),new JSONArray().put(b),b.getString("instance_id"),3,3,14,5,5,""));
    }
    private String UUIDString(){return RoomIdentity.newId();}
}
