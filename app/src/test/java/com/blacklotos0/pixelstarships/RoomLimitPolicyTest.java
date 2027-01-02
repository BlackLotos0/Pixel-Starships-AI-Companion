package com.blacklotos0.pixelstarships;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class RoomLimitPolicyTest {
    @Test public void exactRoomLimitIsValidOnSaveButCannotAddMore() throws Exception {
        JSONArray rooms = new JSONArray();
        rooms.put(new JSONObject().put("name", "Hangar"));
        assertNull(RoomLimitPolicy.firstViolation(rooms,12));
        assertNotNull(RoomLimitPolicy.violation(rooms,12,"Hangar"));
        rooms.put(new JSONObject().put("name", "Hangar"));
        assertNotNull(RoomLimitPolicy.firstViolation(rooms,12));
    }
    @Test public void tacticalLauncherAliasesShareOneSlotAndReleaseOnRemoval()throws Exception{
        JSONArray rooms=new JSONArray();
        rooms.put(new JSONObject().put("name","Tactical Nuke Launcher").put("level",1));
        for(int hull:new int[]{0,12,14}){
            assertEquals(1,RoomLimitPolicy.limitFor(hull,"Tactical Nuke Launcher"));
            assertNotNull(RoomLimitPolicy.violation(rooms,hull,"ТПУ"));
            assertNotNull(RoomLimitPolicy.violation(rooms,hull,"Tactical Nuclear Launcher"));
            assertNull(RoomLimitPolicy.firstViolation(rooms,hull));
        }
        rooms.put(new JSONObject().put("name","Тактическая ядерная пусковая установка").put("level",4));
        assertNotNull(RoomLimitPolicy.firstViolation(rooms,14));
        rooms.remove(0);
        assertNull(RoomLimitPolicy.firstViolation(rooms,14));
        rooms.remove(0);
        assertNull(RoomLimitPolicy.violation(rooms,14,"Tactical Nuke Launcher"));
        assertEquals(3,RoomLimitPolicy.limitFor(14,"Plasma Discharger"));
        assertEquals(-1,RoomLimitPolicy.limitFor(14,"Unknown room"));
    }
}
