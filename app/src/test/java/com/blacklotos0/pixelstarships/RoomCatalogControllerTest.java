package com.blacklotos0.pixelstarships;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class RoomCatalogControllerTest {
    @Test
    public void snapshotFiltersEnergyOnlyRowsAndKeepsDuplicateRoomsDistinct() throws Exception {
        JSONObject snapshot = new JSONObject()
                .put("schema_version", 1)
                .put("source_sha256", "0123456789abcdef")
                .put("records", new JSONArray()
                        .put(new JSONObject().put("room", "Hangar")
                                .put("section", "Buildings").put("source_file", "room-db.md"))
                        .put(new JSONObject().put("room", "Hangar")
                                .put("section", "Special").put("source_file", "room-db.md"))
                        .put(new JSONObject().put("room", "Bolter")
                                .put("section", "Weapons").put("source_file", "energy-snapshot.md")));

        JSONArray rooms = RoomCatalogController.parseRoomCatalog(
                snapshot.toString().getBytes(StandardCharsets.UTF_8));

        assertEquals(2, rooms.length());
        JSONObject first = rooms.getJSONObject(0);
        JSONObject second = rooms.getJSONObject(1);
        assertNotEquals(first.getString("id"), second.getString("id"));
        assertTrue(first.getString("id").startsWith("snapshot:0123456789ab:"));
        assertEquals("user_provided_snapshot", first.getString("catalog_source"));
        assertEquals("Hangar", first.getString("name"));
    }

    @Test
    public void rejectsEmptyOrEnergyOnlySnapshot() throws Exception {
        JSONObject snapshot = new JSONObject()
                .put("records", new JSONArray().put(new JSONObject()
                        .put("room", "Bolter")
                        .put("source_file", "energy-snapshot.md")));

        assertThrows(JSONException.class, () -> RoomCatalogController.parseRoomCatalog(
                snapshot.toString().getBytes(StandardCharsets.UTF_8)));
        assertThrows(JSONException.class, () -> RoomCatalogController.parseRoomCatalog(
                "{\"records\":[]}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void rejectsMalformedOnlineCatalogInsteadOfReturningSuccessShapedEmptyList() {
        assertThrows(JSONException.class, () -> RoomCatalogController.parseRoomCatalog(
                "{\"data\":[]}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(JSONException.class, () -> RoomCatalogController.parseRoomCatalog(
                "{\"data\":{\"bad\":{\"name\":\"Missing ID\"}}}".getBytes(StandardCharsets.UTF_8)));
    }
}
