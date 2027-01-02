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
}
