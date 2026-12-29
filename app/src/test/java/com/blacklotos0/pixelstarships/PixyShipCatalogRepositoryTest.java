package com.blacklotos0.pixelstarships;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class PixyShipCatalogRepositoryTest {
    @Test
    public void retainsOnlyHullsWithStableIdsAndExplicitPositiveDimensions() throws Exception {
        String catalog = "{\"data\":{"
                + "\"a\":{\"id\":12,\"name\":\"Source hull\",\"columns\":10,\"rows\":8},"
                + "\"b\":{\"id\":13,\"name\":\"Unknown geometry\"},"
                + "\"c\":{\"id\":14,\"name\":\"Invalid geometry\",\"columns\":0,\"rows\":8},"
                + "\"d\":{\"name\":\"Missing id\",\"columns\":5,\"rows\":5},"
                + "\"e\":{\"id\":15,\"name\":\"Malformed geometry\",\"columns\":10.5,\"rows\":8},"
                + "\"f\":{\"id\":{\"nested\":1},\"columns\":5,\"rows\":5}"
                + "}}";

        PixyShipCatalogRepository.CatalogParseResult parsed =
                PixyShipCatalogRepository.parseCatalog(catalog.getBytes(StandardCharsets.UTF_8), "ships");

        assertEquals(1, parsed.records.length());
        assertEquals(5, parsed.rejectedRecords);
        assertEquals("12", parsed.records.getJSONObject(0).getString("id"));
        assertEquals("source_reported",
                parsed.records.getJSONObject(0).getString("layout_geometry_status"));
        assertEquals("Source hull • уровень неизвестен • ID 12",
                PixyShipCatalogRepository.hullLabel(parsed.records.getJSONObject(0)));
    }

    @Test
    public void rejectsDuplicateIdsAndCatalogsWithoutUsableRecords() {
        String duplicates = "{\"data\":{"
                + "\"a\":{\"id\":7,\"columns\":4,\"rows\":5},"
                + "\"b\":{\"id\":7,\"columns\":6,\"rows\":5}"
                + "}}";
        assertThrows(JSONException.class, () -> PixyShipCatalogRepository.parseCatalog(
                duplicates.getBytes(StandardCharsets.UTF_8), "ships"));
        assertThrows(JSONException.class, () -> PixyShipCatalogRepository.parseCatalog(
                "{\"data\":{\"a\":{\"id\":1}}}".getBytes(StandardCharsets.UTF_8), "ships"));
    }

    @Test
    public void rejectsMalformedAndEmptyPayloads() {
        assertThrows(JSONException.class, () -> PixyShipCatalogRepository.parseCatalog(
                "{".getBytes(StandardCharsets.UTF_8), "ships"));
        assertThrows(JSONException.class, () -> PixyShipCatalogRepository.parseCatalog(
                "{\"data\":{}}".getBytes(StandardCharsets.UTF_8), "ships"));
    }
}
