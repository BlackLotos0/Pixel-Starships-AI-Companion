package com.blacklotos0.pixelstarships.data.crew;

import android.content.Context;
import android.util.Log;

import com.blacklotos0.pixelstarships.core.CrewCatalog;
import com.blacklotos0.pixelstarships.core.CrewCollection;
import com.blacklotos0.pixelstarships.core.CrewDesign;
import com.blacklotos0.pixelstarships.core.CrewFile;
import com.blacklotos0.pixelstarships.core.CrewPart;
import com.blacklotos0.pixelstarships.core.CrewSprite;
import com.blacklotos0.pixelstarships.core.CrewStat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads the official, versioned crew catalog without requiring a network connection. */
public final class CrewCatalogRepository {
    public static final String ASSET_NAME = "official-crew-catalog.json";
    private static final String TAG = "CrewCatalogRepository";
    private final Context appContext;

    public CrewCatalogRepository(Context context) {
        if (context == null) throw new IllegalArgumentException("Context is required");
        this.appContext = context.getApplicationContext();
    }

    /** Prefer the last successfully downloaded private snapshot; fall back to the bundled snapshot. */
    public CrewCatalog loadLocalOrBundled() throws IOException, JSONException {
        File cache = new File(appContext.getFilesDir(), ASSET_NAME);
        if (cache.isFile()) {
            try (InputStream input = new FileInputStream(cache)) {
                return parse(readAll(input));
            } catch (Exception error) {
                Log.w(TAG, "Cached crew catalog is invalid; using bundled snapshot", error);
                if (cache.exists() && !cache.delete()) Log.w(TAG, "Could not remove invalid crew cache");
            }
        }
        return loadBundled();
    }

    public CrewCatalog loadBundled() throws IOException, JSONException {
        try (InputStream input = appContext.getAssets().open(ASSET_NAME)) {
            return parse(readAll(input));
        }
    }

    public CrewCatalog parse(String json) throws JSONException {return parseCatalog(json);}
    public static CrewCatalog parseCatalog(String json) throws JSONException {
        if (json == null || json.trim().isEmpty()) throw new IllegalArgumentException("Crew catalog JSON is empty");
        JSONObject root = new JSONObject(json);
        JSONObject metadataObject = root.getJSONObject("metadata");
        Map<String, String> metadata = stringFields(metadataObject);

        JSONArray characterRows = root.getJSONArray("characters");
        JSONArray collectionRows = root.getJSONArray("collections");
        JSONArray spriteRows = root.getJSONArray("sprites");
        JSONArray fileRows = root.getJSONArray("files");
        requireCount(metadata, "recordCount", characterRows.length());
        requireCount(metadata, "collectionRecordCount", collectionRows.length());
        requireCount(metadata, "referencedSpriteCount", spriteRows.length());
        requireCount(metadata, "referencedFileCount", fileRows.length());

        List<CrewCollection> collections = new ArrayList<>(collectionRows.length());
        for (int i = 0; i < collectionRows.length(); i++) {
            JSONObject row = collectionRows.getJSONObject(i);
            collections.add(new CrewCollection(
                    requiredString(row, "id"), requiredString(row, "nameEn"), optionalString(row, "nameRu"),
                    optionalString(row, "descriptionEn"), optionalString(row, "descriptionRu"), stringFields(row)
            ));
        }

        List<CrewSprite> sprites = new ArrayList<>(spriteRows.length());
        for (int i = 0; i < spriteRows.length(); i++) {
            JSONObject row = spriteRows.getJSONObject(i);
            sprites.add(new CrewSprite(
                    requiredString(row, "id"), requiredString(row, "imageFileId"), optionalString(row, "spriteKey"),
                    requiredInt(row, "x"), requiredInt(row, "y"), requiredInt(row, "width"), requiredInt(row, "height"),
                    requiredString(row, "imageUrl")
            ));
        }

        List<CrewFile> files = new ArrayList<>(fileRows.length());
        for (int i = 0; i < fileRows.length(); i++) {
            JSONObject row = fileRows.getJSONObject(i);
            files.add(new CrewFile(requiredString(row, "id"), requiredString(row, "awsFilename"),
                    requiredString(row, "filename"), requiredLong(row, "size")));
        }

        List<CrewDesign> characters = new ArrayList<>(characterRows.length());
        for (int i = 0; i < characterRows.length(); i++) {
            JSONObject row = characterRows.getJSONObject(i);
            List<CrewPart> parts = new ArrayList<>();
            JSONArray partRows = row.getJSONArray("parts");
            for (int partIndex = 0; partIndex < partRows.length(); partIndex++) {
                JSONObject part = partRows.getJSONObject(partIndex);
                parts.add(new CrewPart(requiredString(part, "id"), requiredString(part, "name"),
                        requiredString(part, "type"), optionalString(part, "standardSpriteId"),
                        optionalString(part, "actionSpriteId"), stringFields(part)));
            }
            characters.add(new CrewDesign(
                    requiredString(row, "id"), requiredString(row, "nameEn"), optionalString(row, "nameRu"),
                    optionalString(row, "descriptionEn"), optionalString(row, "descriptionRu"),
                    optionalString(row, "rarity"), optionalString(row, "gender"), optionalString(row, "race"),
                    optionalString(row, "collectionId"), optionalString(row, "ability"),
                    optionalString(row, "abilityArgument"), optionalString(row, "abilityFinalArgument"),
                    optionalString(row, "profileSpriteId"), requiredInt(row, "minShipLevel"), requiredInt(row, "maxLevel"),
                    stats(row, false), stats(row, true), parts, stringFields(row)
            ));
        }
        return new CrewCatalog(metadata, characters, collections, sprites, files);
    }

    /** Atomically saves a newly downloaded, already-validated official snapshot in app-private storage. */
    public void saveCache(String json) throws IOException, JSONException {
        CrewCatalog parsed = parse(json);
        if (parsed.getCharacterCount() == 0) throw new IllegalArgumentException("Refusing to cache an empty crew catalog");
        if (!"Official Pixel Starships API".equals(parsed.getMetadata().get("source"))) {
            throw new IllegalArgumentException("Refusing to cache a non-official crew catalog source");
        }
        File destination = new File(appContext.getFilesDir(), ASSET_NAME);
        File temporary = new File(appContext.getFilesDir(), ASSET_NAME + ".tmp");
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(temporary, false)) {
            output.write(json.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }
        try {
            Files.move(temporary.toPath(), destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException error) {
            temporary.delete();
            throw error;
        }
    }

    private static Map<String, Double> stats(JSONObject row, boolean finalStats) throws JSONException {
        String prefix = finalStats ? "final" : "";
        Map<String, Double> values = new LinkedHashMap<>();
        for (CrewStat stat : CrewStat.values()) {
            String key = prefix + (finalStats ? capitalize(stat.getApiKey()) : stat.getApiKey());
            values.put(stat.getApiKey(), requiredDouble(row, key));
        }
        return values;
    }

    private static String capitalize(String value) {
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static Map<String, String> stringFields(JSONObject object) throws JSONException {
        Map<String, String> values = new LinkedHashMap<>();
        JSONArray names = object.names();
        if (names == null) return values;
        for (int i = 0; i < names.length(); i++) {
            String key = names.getString(i);
            Object value = object.opt(key);
            if (value instanceof JSONObject || value instanceof JSONArray || value == null || value == JSONObject.NULL) continue;
            values.put(key, String.valueOf(value));
        }
        return values;
    }

    private static void requireCount(Map<String, String> metadata, String field, int actual) {
        String value = metadata.get(field);
        if (value == null || !value.equals(String.valueOf(actual))) {
            throw new IllegalArgumentException("Crew catalog metadata count mismatch: " + field);
        }
    }

    private static String requiredString(JSONObject object, String field) throws JSONException {
        String value = optionalString(object, field);
        if (value == null || value.trim().isEmpty()) throw new JSONException("Missing required field " + field);
        return value;
    }

    private static String optionalString(JSONObject object, String field) {
        if (!object.has(field) || object.isNull(field)) return "";
        Object value = object.opt(field);
        return value == null ? "" : String.valueOf(value);
    }

    private static double requiredDouble(JSONObject object, String field) throws JSONException {
        String value = requiredString(object, field);
        try {
            double parsed = Double.parseDouble(value);
            if (!Double.isFinite(parsed) || parsed < 0) throw new NumberFormatException("not finite or negative");
            return parsed;
        } catch (NumberFormatException error) {
            throw new JSONException("Invalid numeric field " + field + ": " + value);
        }
    }

    private static int requiredInt(JSONObject object, String field) throws JSONException {
        double value = requiredDouble(object, field);
        if (value != Math.rint(value) || value > Integer.MAX_VALUE) throw new JSONException("Invalid integer field " + field);
        return (int) value;
    }

    private static long requiredLong(JSONObject object, String field) throws JSONException {
        double value = requiredDouble(object, field);
        if (value != Math.rint(value) || value > Long.MAX_VALUE) throw new JSONException("Invalid long field " + field);
        return (long) value;
    }

    private static String readAll(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toString(StandardCharsets.UTF_8.name());
    }
}
