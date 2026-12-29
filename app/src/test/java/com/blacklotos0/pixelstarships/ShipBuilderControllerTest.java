package com.blacklotos0.pixelstarships;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ShipBuilderControllerTest {
    @Test
    public void usesOnlyExplicitPositiveBoundedHullDimensions() throws Exception {
        assertArrayEquals(new int[]{10, 8}, ShipBuilderController.hullDimensions(
                new JSONObject().put("id", 1).put("columns", 10).put("rows", 8)));
        assertArrayEquals(new int[]{10, 8}, ShipBuilderController.hullDimensions(
                new JSONObject().put("id", 1).put("columns", "10").put("rows", 8)));
        assertNull(ShipBuilderController.hullDimensions(new JSONObject().put("id", 2)));
        assertNull(ShipBuilderController.hullDimensions(
                new JSONObject().put("id", 3).put("columns", 10.5).put("rows", 8)));
        assertNull(ShipBuilderController.hullDimensions(
                new JSONObject().put("id", "custom").put("columns", 10).put("rows", 8)));
    }

    @Test
    public void keepsSavedPlacementDimensionsWhenCatalogGeometryIsUnknown() throws Exception {
        JSONArray placements = new JSONArray().put(new JSONObject()
                .put("id", "legacy-room").put("name", "Unknown room")
                .put("x", 2).put("y", 3).put("width", 2).put("height", 1));

        ShipBuilderController.resolveLegacyPlacementDimensions(placements, Collections.emptyList());

        JSONObject placement = placements.getJSONObject(0);
        assertEquals(2, placement.getInt("width"));
        assertEquals(1, placement.getInt("height"));
        assertEquals(2, placement.getInt("x"));
        assertEquals(3, placement.getInt("y"));
    }

    @Test
    public void enforcesOnlyMasksThatMatchReportedHullDimensions() {
        assertTrue(ShipBuilderController.isUsableHullMask("1111", 2, 2));
        assertFalse(ShipBuilderController.isUsableHullMask("111", 2, 2));
        assertFalse(ShipBuilderController.isUsableHullMask("", 2, 2));
    }
}
