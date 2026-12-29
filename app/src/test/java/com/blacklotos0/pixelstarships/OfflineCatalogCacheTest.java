package com.blacklotos0.pixelstarships;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class OfflineCatalogCacheTest {
    @Test
    public void wrapsAndUnwrapsCatalogWithVersionAndType() throws Exception {
        byte[] payload = "{\"records\":[]}".getBytes(StandardCharsets.UTF_8);

        byte[] wrapped = OfflineCatalogCache.wrap("rooms", payload, 123L);
        JSONObject envelope = new JSONObject(new String(wrapped, StandardCharsets.UTF_8));

        assertEquals(OfflineCatalogCache.SCHEMA_VERSION, envelope.getInt("cache_schema_version"));
        assertEquals("rooms", envelope.getString("catalog_type"));
        assertEquals(123L, envelope.getLong("cached_at"));
        assertEquals("[]", new JSONObject(new String(
                OfflineCatalogCache.unwrap(wrapped, "rooms"), StandardCharsets.UTF_8))
                .getJSONArray("records").toString());
    }

    @Test
    public void acceptsLegacyRawCatalogCache() throws Exception {
        byte[] legacy = "{\"records\":[]}".getBytes(StandardCharsets.UTF_8);

        assertEquals(new String(legacy, StandardCharsets.UTF_8),
                new String(OfflineCatalogCache.unwrap(legacy, "rooms"), StandardCharsets.UTF_8));
    }

    @Test
    public void rejectsWrongCacheTypeAndVersion() throws Exception {
        byte[] wrapped = OfflineCatalogCache.wrap("ships",
                "{\"data\":{}}".getBytes(StandardCharsets.UTF_8), 123L);

        assertThrows(JSONException.class, () -> OfflineCatalogCache.unwrap(wrapped, "rooms"));

        JSONObject wrongVersion = new JSONObject(new String(wrapped, StandardCharsets.UTF_8));
        wrongVersion.put("cache_schema_version", OfflineCatalogCache.SCHEMA_VERSION + 1);
        assertThrows(JSONException.class, () -> OfflineCatalogCache.unwrap(
                wrongVersion.toString().getBytes(StandardCharsets.UTF_8), "ships"));
        wrongVersion.put("cache_schema_version", "1");
        assertThrows(JSONException.class, () -> OfflineCatalogCache.unwrap(
                wrongVersion.toString().getBytes(StandardCharsets.UTF_8), "ships"));
    }
}
