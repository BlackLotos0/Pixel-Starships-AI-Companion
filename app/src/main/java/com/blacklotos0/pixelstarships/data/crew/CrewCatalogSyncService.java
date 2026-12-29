package com.blacklotos0.pixelstarships.data.crew;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Xml;

import com.blacklotos0.pixelstarships.core.CrewCatalog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Checks official API versions and atomically caches a complete validated crew snapshot. */
public final class CrewCatalogSyncService implements AutoCloseable {
    private static final String SETTINGS_HOST = "api.pixelstarships.com";
    private static final String SETTINGS_PATH = "/SettingService/GetLatestVersion3";
    private static final String CHARACTER_PATH = "/CharacterService/ListAllCharacterDesigns2";
    private static final String COLLECTION_PATH = "/CollectionService/ListAllCollectionDesigns";
    private static final String SPRITE_PATH = "/FileService/ListSprites2";
    private static final String FILE_PATH = "/FileService/ListFiles4";
    private static final String IMAGE_BASE_URL = "https://pixelstarships.s3.amazonaws.com/";
    private static final String PREFERENCES = "crew_catalog_sync";
    private static final String LAST_ATTEMPT = "last_attempt";
    private static final String LAST_SUCCESS = "last_success";
    private static final long CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L;
    private static final long RETRY_BACKOFF_MS = 60L * 60L * 1000L;
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final int MAX_RESPONSE_BYTES = 24 * 1024 * 1024;

    private static final Map<String, String> CHARACTER_FIELDS = mapOf(
            "id", "characterdesignid", "name", "characterdesignname",
            "description", "characterdesigndescription", "rarity", "rarity",
            "gender", "gendertype", "race", "racetype", "collectionId", "collectiondesignid",
            "minShipLevel", "minshiplevel", "hp", "hp", "pilot", "pilot",
            "attack", "attack", "fireResistance", "fireresistance", "repair", "repair",
            "weapon", "weapon", "science", "science", "engine", "engine", "research", "research",
            "level", "level", "maxLevel", "maxcharacterlevel", "finalHp", "finalhp",
            "finalPilot", "finalpilot", "finalAttack", "finalattack", "finalRepair", "finalrepair",
            "finalWeapon", "finalweapon", "finalScience", "finalscience", "finalEngine", "finalengine",
            "finalResearch", "finalresearch", "ability", "specialabilitytype",
            "abilityArgument", "specialabilityargument", "abilityFinalArgument", "specialabilityfinalargument",
            "equipmentMask", "equipmentmask", "flags", "flags", "tags", "tags",
            "trainingCapacity", "trainingcapacity", "maxCount", "maxcount",
            "rootCharacterDesignId", "rootcharacterdesignid", "progressionType", "progressiontype",
            "profileSpriteId", "profilespriteid", "runSpeed", "runspeed",
            "walkingSpeed", "walkingspeed", "boostValuesString", "boostvaluesstring"
    );
    private static final Map<String, String> PART_FIELDS = mapOf(
            "id", "characterpartid", "name", "characterpartname", "type", "characterparttype",
            "standardFileId", "standardfileid", "standardSpriteId", "standardspriteid",
            "standardBorderFileId", "standardborderfileid", "actionFileId", "actionfileid",
            "actionSpriteId", "actionspriteid", "actionBorderFileId", "actionborderfileid", "flags", "flags"
    );
    private static final Map<String, String> COLLECTION_FIELDS = mapOf(
            "id", "collectiondesignid", "name", "collectionname", "description", "collectiondescription",
            "type", "collectiontype", "minCombo", "mincombo", "maxCombo", "maxcombo",
            "enhancementType", "enhancementtype", "baseEnhancementValue", "baseenhancementvalue",
            "stepEnhancementValue", "stepenhancementvalue", "abilityName", "abilityname",
            "abilityIconSpriteId", "abilityiconspriteid", "argument", "argument",
            "baseChance", "basechance", "stepChance", "stepchance", "cooldownTime", "cooldowntime",
            "maxUse", "maxuse", "triggerType", "triggertype", "triggerArgument", "triggerargument",
            "triggerArgumentComparison", "triggerargumentcomparison", "flags", "flags",
            "iconSpriteId", "iconspriteid", "spriteId", "spriteid", "colorString", "colorstring",
            "metadata", "metadata", "stepCooldownTime", "stepcooldowntime", "stepMaxUse", "stepmaxuse"
    );
    private static final Map<String, String> SPRITE_FIELDS = mapOf(
            "id", "spriteid", "imageFileId", "imagefileid", "spriteKey", "spritekey",
            "width", "width", "height", "height", "x", "x", "y", "y"
    );
    private static final Map<String, String> FILE_FIELDS = mapOf(
            "id", "id", "awsFilename", "awsfilename", "dateUpdated", "dateupdated",
            "fileDownloadCategory", "filedownloadcategory", "filename", "filename",
            "isLanguageSpecific", "islanguagespecific", "size", "size"
    );

    private final Context appContext;
    private final CrewCatalogRepository repository;
    private final SharedPreferences preferences;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public CrewCatalogSyncService(Context context, CrewCatalogRepository repository) {
        if (context == null || repository == null) throw new IllegalArgumentException("Context and repository are required");
        this.appContext = context.getApplicationContext();
        this.repository = repository;
        this.preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    public void syncIfStale(CrewCatalog current, Callback callback) {
        if (current == null || callback == null) throw new IllegalArgumentException("Current catalog and callback are required");
        long now = System.currentTimeMillis();
        long lastSuccess = preferences.getLong(LAST_SUCCESS, 0L);
        long lastAttempt = preferences.getLong(LAST_ATTEMPT, 0L);
        if (now - lastSuccess < CHECK_INTERVAL_MS) {
            postComplete(callback, new SyncResult(current, false, "Официальные версии проверялись менее суток назад; используется локальный каталог."));
            return;
        }
        if (now - lastAttempt < RETRY_BACKOFF_MS) {
            postComplete(callback, new SyncResult(current, false, "После последней неудачной попытки действует часовая пауза; можно запустить проверку вручную."));
            return;
        }
        runSync(current, callback);
    }

    public void checkNow(CrewCatalog current, Callback callback) {
        if (current == null || callback == null) throw new IllegalArgumentException("Current catalog and callback are required");
        runSync(current, callback);
    }

    private void runSync(CrewCatalog current, Callback callback) {
        executor.execute(() -> {
            long now = System.currentTimeMillis();
            preferences.edit().putLong(LAST_ATTEMPT, now).apply();
            try {
                String settingsUrl = buildUrl(SETTINGS_HOST, SETTINGS_PATH, mapOf(
                        "deviceType", "DeviceTypeAndroid", "languageKey", "en"));
                Map<String, String> settings = parseSettings(fetch(settingsUrl));
                String host = validateHost(settings.get("productionserver"));
                if (sameVersions(current, settings)) {
                    preferences.edit().putLong(LAST_SUCCESS, System.currentTimeMillis()).apply();
                    postComplete(callback, new SyncResult(current, false, "Официальный каталог актуален. Версии персонажей, коллекций, спрайтов и файлов совпадают."));
                    return;
                }

                String snapshotJson = buildSnapshot(settings, settingsUrl, host);
                CrewCatalog updated = repository.parse(snapshotJson);
                repository.saveCache(snapshotJson);
                preferences.edit().putLong(LAST_SUCCESS, System.currentTimeMillis()).apply();
                String message = "Каталог обновлён из официального API: " + updated.getCharacterCount()
                        + " персонажей, " + updated.getCollectionCount() + " коллекций. Новая версия сохранена локально.";
                postComplete(callback, new SyncResult(updated, true, message));
            } catch (Exception error) {
                String message = "Не удалось обновить каталог; продолжает использоваться сохранённая версия. "
                        + (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
                postError(callback, message);
            }
        });
    }

    private String buildSnapshot(Map<String, String> settings, String settingsUrl, String host) throws Exception {
        int characterVersion = positiveVersion(settings, "characterdesignversion");
        int collectionVersion = positiveVersion(settings, "collectiondesignversion");
        int spriteVersion = positiveVersion(settings, "spriteversion");
        int fileVersion = positiveVersion(settings, "fileversion");
        int settingsVersion = parseOptionalInt(settings.get("serversettingversion"), 0);
        String clientDateTime = clientDateTimeUtc();

        Map<String, String> enParams = mapOf("clientDateTime", clientDateTime,
                "designVersion", String.valueOf(characterVersion), "languageKey", "en");
        Map<String, String> ruParams = mapOf("clientDateTime", clientDateTime,
                "designVersion", String.valueOf(characterVersion), "languageKey", "ru");
        String charactersEnUrl = buildUrl(host, CHARACTER_PATH, enParams);
        String charactersRuUrl = buildUrl(host, CHARACTER_PATH, ruParams);
        String collectionsEnUrl = buildUrl(host, COLLECTION_PATH, mapOf("clientDateTime", clientDateTime,
                "designVersion", String.valueOf(collectionVersion), "languageKey", "en"));
        String collectionsRuUrl = buildUrl(host, COLLECTION_PATH, mapOf("clientDateTime", clientDateTime,
                "designVersion", String.valueOf(collectionVersion), "languageKey", "ru"));
        String spritesUrl = buildUrl(host, SPRITE_PATH, mapOf("designVersion", String.valueOf(spriteVersion), "languageKey", "en"));
        String filesUrl = buildUrl(host, FILE_PATH, mapOf("designVersion", String.valueOf(fileVersion), "languageKey", "en"));

        JSONArray charactersEn = parseCharacters(fetch(charactersEnUrl));
        JSONArray charactersRu = parseCharacters(fetch(charactersRuUrl));
        JSONArray collectionsEn = parseSimpleRows(fetch(collectionsEnUrl), "collectiondesign", COLLECTION_FIELDS, "collections");
        JSONArray collectionsRu = parseSimpleRows(fetch(collectionsRuUrl), "collectiondesign", COLLECTION_FIELDS, "collections");
        JSONArray spritesAll = parseSimpleRows(fetch(spritesUrl), "sprite", SPRITE_FIELDS, "sprites");
        JSONArray filesAll = parseSimpleRows(fetch(filesUrl), "file", FILE_FIELDS, "files");

        JSONArray characters = mergeLocalized(charactersEn, charactersRu, false);
        JSONArray collections = mergeLocalized(collectionsEn, collectionsRu, true);
        SpriteFileSelection selection = attachSpriteAssets(characters, spritesAll, filesAll);

        JSONObject sourceUrls = new JSONObject();
        sourceUrls.put("settings", settingsUrl);
        sourceUrls.put("characters_en", charactersEnUrl);
        sourceUrls.put("characters_ru", charactersRuUrl);
        sourceUrls.put("collections_en", collectionsEnUrl);
        sourceUrls.put("collections_ru", collectionsRuUrl);
        sourceUrls.put("sprites_en", spritesUrl);
        sourceUrls.put("files_en", filesUrl);

        JSONObject metadata = new JSONObject();
        metadata.put("schemaVersion", "1.0");
        metadata.put("game", "PSS1");
        metadata.put("source", "Official Pixel Starships API");
        metadata.put("sourceUrl", charactersEnUrl);
        metadata.put("settingsUrl", settingsUrl);
        metadata.put("sourceUrls", sourceUrls);
        metadata.put("productionServer", host);
        metadata.put("settingsVersion", settingsVersion);
        metadata.put("characterDesignVersion", characterVersion);
        metadata.put("collectionDesignVersion", collectionVersion);
        metadata.put("spriteVersion", spriteVersion);
        metadata.put("fileVersion", fileVersion);
        metadata.put("spriteRecordCount", spritesAll.length());
        metadata.put("fileRecordCount", filesAll.length());
        metadata.put("referencedSpriteCount", selection.sprites.length());
        metadata.put("referencedFileCount", selection.files.length());
        metadata.put("imageBaseUrl", IMAGE_BASE_URL);
        metadata.put("languageKeys", new JSONArray(Arrays.asList("en", "ru")));
        metadata.put("retrievedAt", nowIsoUtc());
        metadata.put("recordCount", characters.length());
        metadata.put("collectionRecordCount", collections.length());
        metadata.put("localizedCharacterCount", countLocalized(characters, "nameRu"));
        metadata.put("localizedCollectionCount", countLocalized(collections, "nameRu"));
        metadata.put("notes", "Unfiltered official CharacterDesigns and CollectionDesigns responses. No assumptions about recruitability or gameplay semantics; optional API fields may be null.");

        JSONObject root = new JSONObject();
        root.put("metadata", metadata);
        root.put("characters", characters);
        root.put("collections", collections);
        root.put("sprites", selection.sprites);
        root.put("files", selection.files);
        return root.toString();
    }

    private static boolean sameVersions(CrewCatalog current, Map<String, String> settings) {
        Map<String, String> metadata = current.getMetadata();
        return equalsVersion(metadata.get("characterDesignVersion"), settings.get("characterdesignversion"))
                && equalsVersion(metadata.get("collectionDesignVersion"), settings.get("collectiondesignversion"))
                && equalsVersion(metadata.get("spriteVersion"), settings.get("spriteversion"))
                && equalsVersion(metadata.get("fileVersion"), settings.get("fileversion"));
    }

    private static boolean equalsVersion(String current, String latest) {
        return current != null && latest != null && current.trim().equals(latest.trim());
    }

    private static int positiveVersion(Map<String, String> settings, String key) {
        int value = parseOptionalInt(settings.get(key), -1);
        if (value <= 0) throw new IllegalArgumentException("Invalid official API version: " + key);
        return value;
    }

    private static int parseOptionalInt(String value, int fallback) {
        if (value == null || value.trim().isEmpty()) return fallback;
        try { return Integer.parseInt(value.trim()); }
        catch (NumberFormatException error) { return fallback; }
    }

    private static JSONArray parseCharacters(byte[] payload) throws Exception {
        XmlPullParser parser = newParser(payload, "characters");
        JSONArray records = new JSONArray();
        JSONObject current = null;
        JSONArray parts = null;
        int designDepth = -1;
        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                checkApiError(parser, "characters");
                String name = parser.getName();
                if ("characterdesign".equalsIgnoreCase(name)) {
                    if (current != null) throw new IOException("Nested CharacterDesign elements are invalid");
                    current = mappedAttributes(parser, CHARACTER_FIELDS);
                    parts = new JSONArray();
                    designDepth = parser.getDepth();
                } else if ("characterpart".equalsIgnoreCase(name) && current != null
                        && parser.getDepth() > designDepth) {
                    parts.put(mappedAttributes(parser, PART_FIELDS));
                }
            } else if (event == XmlPullParser.END_TAG && current != null
                    && "characterdesign".equalsIgnoreCase(parser.getName())
                    && parser.getDepth() == designDepth) {
                current.put("parts", parts);
                records.put(current);
                current = null;
                parts = null;
                designDepth = -1;
            }
            event = parser.next();
        }
        if (current != null) throw new IOException("Unterminated CharacterDesign element");
        requireRows(records, "characters");
        return records;
    }

    private static JSONArray parseSimpleRows(byte[] payload, String elementName,
                                             Map<String, String> fields, String label) throws Exception {
        XmlPullParser parser = newParser(payload, label);
        JSONArray records = new JSONArray();
        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                checkApiError(parser, label);
                if (elementName.equalsIgnoreCase(parser.getName())) records.put(mappedAttributes(parser, fields));
            }
            event = parser.next();
        }
        requireRows(records, label);
        return records;
    }

    private static Map<String, String> parseSettings(byte[] payload) throws Exception {
        XmlPullParser parser = newParser(payload, "settings");
        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                checkApiError(parser, "settings");
                if ("setting".equalsIgnoreCase(parser.getName())) {
                    Map<String, String> values = attributes(parser);
                    for (String required : Arrays.asList("productionserver", "characterdesignversion",
                            "collectiondesignversion", "spriteversion", "fileversion")) {
                        if (values.get(required) == null || values.get(required).trim().isEmpty()) {
                            throw new IOException("Settings response is missing " + required);
                        }
                    }
                    return values;
                }
            }
            event = parser.next();
        }
        throw new IOException("Settings response does not contain a Setting element");
    }

    private static JSONArray mergeLocalized(JSONArray english, JSONArray russian, boolean collection) throws Exception {
        Map<String, JSONObject> enById = indexById(english, "English");
        Map<String, JSONObject> ruById = indexById(russian, "Russian");
        if (!enById.keySet().equals(ruById.keySet())) {
            throw new IOException("English and Russian API responses contain different design IDs");
        }
        JSONArray merged = new JSONArray();
        for (int i = 0; i < english.length(); i++) {
            JSONObject original = english.getJSONObject(i);
            JSONObject item = new JSONObject(original.toString());
            String id = item.optString("id", "");
            JSONObject localized = ruById.get(id);
            String nameEn = item.optString("name", "");
            String descriptionEn = item.optString("description", "");
            item.remove("name");
            item.remove("description");
            item.put("nameEn", nameEn);
            item.put("descriptionEn", descriptionEn);
            item.put("nameRu", localized.optString("name", ""));
            item.put("descriptionRu", localized.optString("description", ""));
            if (collection) item.put("abilityNameRu", localized.optString("abilityName", ""));
            merged.put(item);
        }
        return merged;
    }

    private static Map<String, JSONObject> indexById(JSONArray rows, String label) throws Exception {
        Map<String, JSONObject> map = new LinkedHashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String id = row.optString("id", "");
            if (id.isEmpty()) throw new IOException(label + " API row has no ID");
            if (map.put(id, row) != null) throw new IOException(label + " API contains duplicate ID " + id);
        }
        return map;
    }

    private static SpriteFileSelection attachSpriteAssets(JSONArray characters, JSONArray allSprites,
                                                          JSONArray allFiles) throws Exception {
        Map<String, JSONObject> spriteById = indexById(allSprites, "Sprite");
        Map<String, JSONObject> fileById = indexById(allFiles, "File");
        Set<String> requiredIds = new TreeSet<>(Comparator.comparingLong((String value) -> Long.parseLong(value)));
        for (int i = 0; i < characters.length(); i++) {
            JSONObject character = characters.getJSONObject(i);
            addSpriteId(requiredIds, character.optString("profileSpriteId", ""));
            JSONArray parts = character.getJSONArray("parts");
            for (int p = 0; p < parts.length(); p++) {
                JSONObject part = parts.getJSONObject(p);
                addSpriteId(requiredIds, part.optString("standardSpriteId", ""));
                addSpriteId(requiredIds, part.optString("actionSpriteId", ""));
            }
        }

        JSONArray selectedSprites = new JSONArray();
        Set<String> referencedFiles = new TreeSet<>(Comparator.comparingLong((String value) -> Long.parseLong(value)));
        for (String spriteId : requiredIds) {
            JSONObject source = spriteById.get(spriteId);
            if (source == null) throw new IOException("Character catalog references missing sprite " + spriteId);
            JSONObject sprite = new JSONObject(source.toString());
            String fileId = sprite.optString("imageFileId", "");
            JSONObject file = fileById.get(fileId);
            if (file == null || file.optString("awsFilename", "").isEmpty()) {
                throw new IOException("Sprite " + spriteId + " references missing image file " + fileId);
            }
            referencedFiles.add(fileId);
            sprite.put("imageUrl", IMAGE_BASE_URL + Uri.encode(file.getString("awsFilename"), "/"));
            selectedSprites.put(sprite);
        }

        JSONArray selectedFiles = new JSONArray();
        for (String fileId : referencedFiles) {
            JSONObject file = fileById.get(fileId);
            if (file == null) throw new IOException("Missing referenced image file " + fileId);
            selectedFiles.put(new JSONObject(file.toString()));
        }
        return new SpriteFileSelection(selectedSprites, selectedFiles);
    }

    private static void addSpriteId(Set<String> ids, String value) throws IOException {
        if (value == null || value.trim().isEmpty() || "0".equals(value.trim())) return;
        String id = value.trim();
        try { Long.parseLong(id); }
        catch (NumberFormatException error) { throw new IOException("Invalid sprite ID: " + id); }
        ids.add(id);
    }

    private static XmlPullParser newParser(byte[] payload, String label) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        parser.setInput(new ByteArrayInputStream(payload), "UTF-8");
        return parser;
    }

    private static JSONObject mappedAttributes(XmlPullParser parser, Map<String, String> fields) throws JSONException {
        Map<String, String> attrs = attributes(parser);
        JSONObject row = new JSONObject();
        for (Map.Entry<String, String> field : fields.entrySet()) {
            String value = attrs.get(field.getValue());
            row.put(field.getKey(), value == null ? JSONObject.NULL : value);
        }
        return row;
    }

    private static Map<String, String> attributes(XmlPullParser parser) {
        Map<String, String> attrs = new HashMap<>();
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            attrs.put(parser.getAttributeName(i).toLowerCase(Locale.ROOT), parser.getAttributeValue(i));
        }
        return attrs;
    }

    private static void checkApiError(XmlPullParser parser, String label) throws IOException {
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            if ("errormessage".equalsIgnoreCase(parser.getAttributeName(i))) {
                String value = parser.getAttributeValue(i);
                if (value != null && !value.trim().isEmpty()) throw new IOException(label + " API error: " + value);
            }
        }
    }

    private static void requireRows(JSONArray rows, String label) throws IOException {
        if (rows.length() == 0) throw new IOException(label + " API response is empty");
    }

    private static String validateHost(String value) throws IOException {
        String candidate = value == null ? "" : value.trim();
        if (candidate.isEmpty()) throw new IOException("Official API did not provide ProductionServer");
        if (!candidate.contains("://")) candidate = "https://" + candidate;
        URL parsed = new URL(candidate);
        String protocol = parsed.getProtocol().toLowerCase(Locale.ROOT);
        String host = parsed.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equals(protocol) || (parsed.getPort() != -1 && parsed.getPort() != 443)
                || (parsed.getPath() != null && !parsed.getPath().isEmpty() && !"/".equals(parsed.getPath()))
                || (!"api.pixelstarships.com".equals(host) && !"api2.pixelstarships.com".equals(host))) {
            throw new IOException("Refusing unexpected production server: " + value);
        }
        return host;
    }

    private static String buildUrl(String host, String path, Map<String, String> parameters) throws Exception {
        StringBuilder url = new StringBuilder("https://").append(host).append(path).append('?');
        boolean first = true;
        for (Map.Entry<String, String> parameter : parameters.entrySet()) {
            if (!first) url.append('&');
            first = false;
            url.append(URLEncoder.encode(parameter.getKey(), "UTF-8"));
            url.append('=');
            url.append(URLEncoder.encode(parameter.getValue(), "UTF-8"));
        }
        return url.toString();
    }

    private static byte[] fetch(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", "PixelStarshipsAICompanion-catalog-sync/1.0");
        connection.setRequestProperty("Accept", "application/xml,text/xml;q=0.9,*/*;q=0.5");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + status + " while requesting official catalog");
            long length = connection.getContentLengthLong();
            if (length > MAX_RESPONSE_BYTES) throw new IOException("Official API response exceeds size limit");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                int total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_RESPONSE_BYTES) throw new IOException("Official API response exceeds size limit");
                    output.write(buffer, 0, count);
                }
                if (total == 0) throw new IOException("Official API returned an empty response");
                return output.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static int countLocalized(JSONArray rows, String field) throws JSONException {
        int count = 0;
        for (int i = 0; i < rows.length(); i++) {
            if (!rows.getJSONObject(i).optString(field, "").trim().isEmpty()) count++;
        }
        return count;
    }

    private static String clientDateTimeUtc() {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date());
    }

    private static String nowIsoUtc() {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date());
    }

    private static Map<String, String> mapOf(String... values) {
        if (values.length % 2 != 0) throw new IllegalArgumentException("mapOf requires key/value pairs");
        Map<String, String> result = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) result.put(values[i], values[i + 1]);
        return result;
    }

    private void postComplete(Callback callback, SyncResult result) {
        mainHandler.post(() -> callback.onComplete(result));
    }

    private void postError(Callback callback, String message) {
        mainHandler.post(() -> callback.onError(message));
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    private static final class SpriteFileSelection {
        final JSONArray sprites;
        final JSONArray files;
        SpriteFileSelection(JSONArray sprites, JSONArray files) { this.sprites = sprites; this.files = files; }
    }

    public static final class SyncResult {
        private final CrewCatalog catalog;
        private final boolean updated;
        private final String message;
        SyncResult(CrewCatalog catalog, boolean updated, String message) {
            this.catalog = catalog; this.updated = updated; this.message = message;
        }
        public CrewCatalog getCatalog() { return catalog; }
        public boolean isUpdated() { return updated; }
        public String getMessage() { return message; }
    }

    public interface Callback {
        void onComplete(SyncResult result);
        void onError(String message);
    }
}
