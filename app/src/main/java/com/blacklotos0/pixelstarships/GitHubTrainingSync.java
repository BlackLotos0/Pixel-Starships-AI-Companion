package com.blacklotos0.pixelstarships;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Device-local encrypted GitHub credentials and a retryable outbox for public training examples. */
final class GitHubTrainingSync {
    private static final String OWNER = "BlackLotos0";
    private static final String REPO = "Pixel-Starships-AI-Companion";
    private static final String KEY_ALIAS = "pixel_starships_github_sync_v1";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String API = "https://api.github.com";
    private final Context context;
    private final File tokenFile;
    private final File queueFile;

    GitHubTrainingSync(Context context) {
        this.context = context.getApplicationContext();
        tokenFile = new File(this.context.getFilesDir(), "github-token.enc");
        queueFile = new File(this.context.getFilesDir(), "training-outbox.json");
    }

    synchronized boolean hasToken() { return tokenFile.isFile() && tokenFile.length() > 0; }

    synchronized void saveToken(String token) throws Exception {
        String value = token == null ? "" : token.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("Введите GitHub-токен.");
        byte[] iv;
        byte[] encrypted;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        iv = cipher.getIV();
        encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        JSONObject saved = new JSONObject();
        saved.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP));
        saved.put("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP));
        writeFile(tokenFile, saved.toString().getBytes(StandardCharsets.UTF_8));
    }

    synchronized void clearToken() {
        // Credential file is private to this app. The Android Keystore key is intentionally retained.
        if (tokenFile.exists()) tokenFile.delete();
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        if (store.containsAlias(KEY_ALIAS)) return (SecretKey) store.getKey(KEY_ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    private synchronized String readToken() throws Exception {
        if (!hasToken()) throw new IllegalStateException("Сначала сохраните GitHub-токен.");
        JSONObject saved = new JSONObject(new String(readFile(tokenFile), StandardCharsets.UTF_8));
        byte[] iv = Base64.decode(saved.getString("iv"), Base64.NO_WRAP);
        byte[] encrypted = Base64.decode(saved.getString("ciphertext"), Base64.NO_WRAP);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    }

    synchronized boolean enqueue(JSONObject savedBattle) throws Exception {
        if (savedBattle == null || !isInformative(savedBattle)) return false;
        JSONObject clean = new JSONObject();
        clean.put("schema_version", 1);
        clean.put("source", "pixel-starships-ai-companion-android");
        clean.put("rules", savedBattle.optString("rules", ""));
        clean.put("crew", savedBattle.optString("crew", ""));
        clean.put("won", savedBattle.optBoolean("won"));
        clean.put("rating", savedBattle.optInt("rating", 3));
        clean.put("timestamp", savedBattle.optLong("timestamp", 0));
        clean.put("record_version", savedBattle.optInt("record_version", 1));
        if (savedBattle.has("model_context")) clean.put("model_context", savedBattle.getJSONObject("model_context"));
        String id = sha256(clean.toString());
        clean.put("record_id", id);
        JSONArray queue = readQueue();
        for (int i = 0; i < queue.length(); i++) {
            JSONObject queued = queue.optJSONObject(i);
            if (queued != null && id.equals(queued.optString("record_id"))) return false;
        }
        queue.put(clean);
        writeFile(queueFile, queue.toString().getBytes(StandardCharsets.UTF_8));
        return true;
    }

    private boolean isInformative(JSONObject record) {
        if (record.has("model_context")) {
            double p = record.optJSONObject("model_context").optDouble("model_win_probability", -1);
            if (p >= 0 && p <= 1) {
                double actual = record.optBoolean("won") ? 1.0 : 0.0;
                if (Math.abs(p - actual) >= 0.30) return true;
            }
        }
        int rating = record.optInt("rating", 3);
        return rating == 1 || rating == 5;
    }

    synchronized int pendingCount() { return readQueue().length(); }

    /** Runs on a worker thread. Successful and already-present records leave the durable outbox. */
    synchronized String syncPending() throws Exception {
        String token = readToken();
        JSONArray pending = readQueue();
        int sent = 0, remaining = 0;
        JSONArray retry = new JSONArray();
        for (int i=0;i<pending.length();i++) {
            JSONObject record = pending.optJSONObject(i);
            if (record == null) continue;
            try {
                uploadIfMissing(token, record);
                sent++;
            } catch (Exception error) {
                retry.put(record);
                remaining++;
            }
        }
        writeFile(queueFile, retry.toString().getBytes(StandardCharsets.UTF_8));
        return "Отправлено или уже было в GitHub: " + sent + ". Осталось в очереди: " + remaining + ".";
    }

    private void uploadIfMissing(String token, JSONObject record) throws Exception {
        String id = record.getString("record_id");
        String path = "training-data/battles/" + id + ".json";
        HttpURLConnection get = open(path, token, "GET");
        int status;
        try { status = get.getResponseCode(); } finally { get.disconnect(); }
        if (status == 200) return;
        if (status != 404) throw new java.io.IOException("GitHub GET вернул HTTP " + status);
        JSONObject body = new JSONObject();
        body.put("message", "Add battle training example " + id.substring(0, 12));
        body.put("content", Base64.encodeToString((record.toString(2) + "\n").getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        HttpURLConnection put = open(path, token, "PUT");
        put.setDoOutput(true);
        put.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream out = put.getOutputStream()) { out.write(bytes); }
        status = put.getResponseCode();
        String response = readResponse(status >= 400 ? put.getErrorStream() : put.getInputStream());
        put.disconnect();
        if (status != 201 && status != 200) throw new java.io.IOException("GitHub upload HTTP " + status + ": " + response);
    }

    private HttpURLConnection open(String path, String token, String method) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(API + "/repos/" + OWNER + "/" + REPO + "/contents/" + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        connection.setRequestProperty("User-Agent", "Pixel-Starships-AI-Companion-Android");
        return connection;
    }

    private JSONArray readQueue() {
        if (!queueFile.isFile()) return new JSONArray();
        try {
            return new JSONArray(new String(readFile(queueFile), StandardCharsets.UTF_8));
        } catch (Exception error) {
            // Never turn a corrupt outbox into an empty queue: the next sync would
            // otherwise overwrite the only remaining copy of pending records.
            throw new IllegalStateException(
                    "Локальная очередь GitHub повреждена; исходный файл сохранён без изменений. Не очищайте данные приложения.",
                    error);
        }
    }
    private static String sha256(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder();
        for (byte b : digest) result.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return result.toString();
    }
    private static void writeFile(File file, byte[] bytes) throws Exception {
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) { out.write(bytes); out.getFD().sync(); }
        if (!temp.renameTo(file)) { if (file.exists()) file.delete(); if (!temp.renameTo(file)) throw new java.io.IOException("Не удалось сохранить локальную очередь."); }
    }
    private static byte[] readFile(File file) throws Exception {
        try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int n; while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n); return out.toByteArray();
        }
    }
    private static String readResponse(InputStream input) throws Exception {
        if (input == null) return "";
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[2048]; int n; while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
