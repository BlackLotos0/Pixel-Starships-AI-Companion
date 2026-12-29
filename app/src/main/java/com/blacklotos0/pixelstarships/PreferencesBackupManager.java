package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.core.RestoreTransaction;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Full, typed backup of the application's SharedPreferences without changing their live schema. */
final class PreferencesBackupManager {
    private static final int FORMAT_VERSION = 1;
    private final Context context;

    PreferencesBackupManager(Context context) {
        this.context = context.getApplicationContext();
    }

    void writeBackup(OutputStream output) throws IOException, JSONException {
        JSONObject root = new JSONObject();
        JSONObject files = new JSONObject();
        root.put("format", "pixel-starships-ai-companion-backup");
        root.put("version", FORMAT_VERSION);
        root.put("package", context.getPackageName());
        root.put("createdAt", System.currentTimeMillis());
        File directory = new File(context.getApplicationInfo().dataDir, "shared_prefs");
        File[] entries = directory.listFiles((dir, name) -> name.endsWith(".xml") && !name.endsWith(".xml.bak"));
        if (entries != null) {
            List<String> names = new ArrayList<>();
            for (File entry : entries) names.add(entry.getName().substring(0, entry.getName().length() - 4));
            Collections.sort(names);
            for (String name : names) files.put(name, encodePreferences(context.getSharedPreferences(name, Context.MODE_PRIVATE)));
        }
        root.put("preferences", files);
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write(root.toString(2));
        writer.flush();
    }

    void restoreBackup(InputStream input) throws IOException, JSONException {
        StringBuilder json = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        char[] buffer = new char[8192];
        int count;
        while ((count = reader.read(buffer)) != -1) {
            json.append(buffer, 0, count);
            if (json.length() > 20 * 1024 * 1024) throw new IOException("Файл резервной копии слишком большой.");
        }
        String state = json.toString();
        decodeBackup(state); // Reject a bad file before anything is touched.
        try {
            transaction().replace(state);
        } catch (IOException | JSONException | RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException(failure);
        }
    }

    /** Rolls back a restore that was interrupted. Call before preferences are read. */
    boolean recoverInterruptedRestore() throws Exception {
        return transaction().recover();
    }

    private RestoreTransaction transaction() {
        File journal = new File(context.getNoBackupFilesDir(), "restore-journal.json");
        return new RestoreTransaction(journal, new RestoreTransaction.Store() {
            @Override
            public String snapshot() throws Exception {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                writeBackup(output);
                return output.toString("UTF-8");
            }

            @Override
            public void apply(String state) throws Exception {
                applyPreferences(decodeBackup(state));
            }
        });
    }

    private Map<String, Map<String, Object>> decodeBackup(String state) throws JSONException {
        JSONObject root = new JSONObject(state);
        if (!"pixel-starships-ai-companion-backup".equals(root.optString("format"))
                || root.optInt("version", -1) != FORMAT_VERSION
                || !context.getPackageName().equals(root.optString("package"))) {
            throw new JSONException("Файл не является совместимой резервной копией этого приложения.");
        }
        JSONObject files = root.getJSONObject("preferences");
        Map<String, Map<String, Object>> decoded = new HashMap<>();
        java.util.Iterator<String> names = files.keys();
        while (names.hasNext()) {
            String name = names.next();
            if (name.isEmpty() || name.contains("/") || name.contains("\\")) {
                throw new JSONException("Недопустимое имя хранилища настроек.");
            }
            decoded.put(name, decodePreferences(files.getJSONObject(name)));
        }
        return decoded;
    }

    private void applyPreferences(Map<String, Map<String, Object>> decoded) throws IOException {
        File directory = new File(context.getApplicationInfo().dataDir, "shared_prefs");
        File[] current = directory.listFiles((dir, name) -> name.endsWith(".xml") && !name.endsWith(".xml.bak"));
        if (current != null) {
            for (File entry : current) {
                String name = entry.getName().substring(0, entry.getName().length() - 4);
                if (!decoded.containsKey(name) && !context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()) {
                    throw new IOException("Не удалось очистить настройки " + name);
                }
            }
        }
        for (Map.Entry<String, Map<String, Object>> file : decoded.entrySet()) {
            SharedPreferences target = context.getSharedPreferences(file.getKey(), Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = target.edit().clear();
            for (Map.Entry<String, Object> item : file.getValue().entrySet()) {
                Object value = item.getValue();
                if (value instanceof String) editor.putString(item.getKey(), (String) value);
                else if (value instanceof Boolean) editor.putBoolean(item.getKey(), (Boolean) value);
                else if (value instanceof Integer) editor.putInt(item.getKey(), (Integer) value);
                else if (value instanceof Long) editor.putLong(item.getKey(), (Long) value);
                else if (value instanceof Float) editor.putFloat(item.getKey(), (Float) value);
                else if (value instanceof Set) {
                    @SuppressWarnings("unchecked") Set<String> strings = (Set<String>) value;
                    editor.putStringSet(item.getKey(), strings);
                }
            }
            if (!editor.commit()) throw new IOException("Не удалось восстановить настройки " + file.getKey());
        }
    }

    private JSONObject encodePreferences(SharedPreferences preferences) throws JSONException {
        JSONObject result = new JSONObject();
        for (Map.Entry<String, ?> item : preferences.getAll().entrySet()) {
            Object value = item.getValue();
            JSONObject encoded = new JSONObject();
            if (value instanceof String) { encoded.put("type", "string"); encoded.put("value", value); }
            else if (value instanceof Boolean) { encoded.put("type", "boolean"); encoded.put("value", value); }
            else if (value instanceof Integer) { encoded.put("type", "int"); encoded.put("value", value); }
            else if (value instanceof Long) { encoded.put("type", "long"); encoded.put("value", value.toString()); }
            else if (value instanceof Float) { encoded.put("type", "float"); encoded.put("value", value); }
            else if (value instanceof Set) {
                encoded.put("type", "string-set");
                JSONArray array = new JSONArray();
                for (Object member : (Set<?>) value) array.put(String.valueOf(member));
                encoded.put("value", array);
            } else continue;
            result.put(item.getKey(), encoded);
        }
        return result;
    }

    private Map<String, Object> decodePreferences(JSONObject encoded) throws JSONException {
        Map<String, Object> values = new HashMap<>();
        java.util.Iterator<String> keys = encoded.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject item = encoded.getJSONObject(key);
            String type = item.getString("type");
            Object value;
            switch (type) {
                case "string": value = item.getString("value"); break;
                case "boolean": value = item.getBoolean("value"); break;
                case "int": value = item.getInt("value"); break;
                case "long": value = Long.parseLong(item.getString("value")); break;
                case "float": value = (float) item.getDouble("value"); break;
                case "string-set":
                    Set<String> set = new HashSet<>();
                    JSONArray array = item.getJSONArray("value");
                    for (int i = 0; i < array.length(); i++) set.add(array.getString(i));
                    value = set;
                    break;
                default: throw new JSONException("Неизвестный тип значения: " + type);
            }
            values.put(key, value);
        }
        return values;
    }
}
