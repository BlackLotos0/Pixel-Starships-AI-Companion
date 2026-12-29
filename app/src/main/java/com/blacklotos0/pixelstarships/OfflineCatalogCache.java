package com.blacklotos0.pixelstarships;

import android.util.AtomicFile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

final class OfflineCatalogCache {
    static final int SCHEMA_VERSION = 1;

    private OfflineCatalogCache() {
    }

    static byte[] wrap(String catalogType, byte[] payload, long cachedAt) throws JSONException {
        JSONObject envelope = new JSONObject();
        envelope.put("cache_schema_version", SCHEMA_VERSION);
        envelope.put("catalog_type", catalogType);
        envelope.put("cached_at", cachedAt);
        envelope.put("payload", new JSONObject(new String(payload, StandardCharsets.UTF_8)));
        return envelope.toString().getBytes(StandardCharsets.UTF_8);
    }

    static byte[] unwrap(byte[] cached, String expectedCatalogType) throws JSONException {
        JSONObject envelope = new JSONObject(new String(cached, StandardCharsets.UTF_8));
        if (!envelope.has("cache_schema_version")) {
            return cached;
        }
        Object version = envelope.opt("cache_schema_version");
        if (!(version instanceof Number)
                || ((Number) version).doubleValue() != SCHEMA_VERSION) {
            throw new JSONException("Версия кеша каталога не поддерживается.");
        }
        if (!expectedCatalogType.equals(envelope.optString("catalog_type"))) {
            throw new JSONException("Тип кеша не совпадает с запрошенным каталогом.");
        }
        JSONObject payload = envelope.optJSONObject("payload");
        if (payload == null) {
            throw new JSONException("В кеше каталога отсутствует объект данных.");
        }
        return payload.toString().getBytes(StandardCharsets.UTF_8);
    }

    static void writeAtomically(File filesDirectory, String filename, byte[] contents) throws IOException {
        AtomicFile file = new AtomicFile(new File(filesDirectory, filename));
        FileOutputStream output = file.startWrite();
        try {
            output.write(contents);
            output.getFD().sync();
            file.finishWrite(output);
        } catch (IOException | RuntimeException error) {
            file.failWrite(output);
            throw error;
        }
    }

    static InputStream openRead(File filesDirectory, String filename) throws IOException {
        return new AtomicFile(new File(filesDirectory, filename)).openRead();
    }
}
