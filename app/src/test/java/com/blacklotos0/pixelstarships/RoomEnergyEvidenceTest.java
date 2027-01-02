package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.data.ai.ShipAiPlanner;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RoomEnergyEvidenceTest {
    private JSONObject room(String name,int level)throws Exception{
        return new JSONObject().put("name",name).put("level",level).put("width",1).put("height",1)
            .put("hp",10).put("max_hp",10).put("power",4).put("priority",2);
    }
    private void set(JSONObject room,String role,String amount)throws Exception{
        room.put(RoomEnergyEvidence.KEY,RoomEnergyEvidence.create(room,role,amount));
    }
    @Test public void exactInstanceOverridesMissingCatalogue()throws Exception{
        JSONObject a=room("Fusion Reactor",7),b=room("Example Room",7),c=room("Example Room",7).put("x",1);
        set(a,"generator","9");set(b,"consumer","8");
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(a).put(b).put(c));
        BattleSnapshotMapper.Result result=new BattleSnapshotMapper(null).map(ship,"A");
        assertEquals(3,result.ship.rooms.size());
        assertEquals(Integer.valueOf(9),result.ship.rooms.get(0).generatorOutput);
        assertEquals(8,result.ship.rooms.get(1).maxPower);
        assertEquals(-1,result.ship.rooms.get(2).maxPower);
    }
    @Test public void plannerUsesSameValuesAndDoesNotGeneralizeMixedInstances()throws Exception{
        JSONObject a=room("Fusion Reactor",7),b=room("Example Room",7),c=room("Example Room",7).put("x",1);
        set(a,"generator","9");set(b,"consumer","8");set(c,"consumer","6");
        JSONObject ship=new JSONObject().put("rooms",new JSONArray().put(a).put(b).put(c));
        ShipAiPlanner.Context result=ShipAiPlanner.inspect(ship,null);
        assertEquals(9,result.knownGeneration);assertEquals(14,result.knownDemand);
        assertEquals(0,result.unknownEnergy);assertNull(result.rooms.get(1).maxPower);
    }
    @Test public void validationDoesNotCoerceImportedValues()throws Exception{
        JSONObject room=room("Room",3);set(room,"consumer","0");
        assertEquals(0,RoomEnergyEvidence.read(room,null).power);
        assertThrows(IllegalArgumentException.class,()->RoomEnergyEvidence.read(room,"generator"));
        room.getJSONObject(RoomEnergyEvidence.KEY).put("power",2.5);
        assertThrows(IllegalArgumentException.class,()->RoomEnergyEvidence.read(room,null));
        set(room,"consumer","6");room.put("level",4);
        assertThrows(IllegalArgumentException.class,()->RoomEnergyEvidence.read(room,null));
        assertThrows(IllegalArgumentException.class,()->RoomEnergyEvidence.create(room,"consumer","51"));
        assertNull(RoomEnergyEvidence.create(room,"",""));
    }
    @Test public void invalidDataDoesNotBecomeGeneration()throws Exception{
        JSONObject r=room("Room",3);set(r,"generator","5");r.getJSONObject(RoomEnergyEvidence.KEY).put("power","5");
        BattleSnapshotMapper.Result result=new BattleSnapshotMapper(null).map(new JSONObject().put("rooms",new JSONArray().put(r)),"A");
        assertNull(result.ship.rooms.get(0).generatorOutput);
        assertEquals(-1,result.ship.rooms.get(0).maxPower);
        assertFalse(result.limitations.isEmpty());
    }
}
