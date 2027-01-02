package com.blacklotos0.pixelstarships;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import com.blacklotos0.pixelstarships.core.TrainingOutboxPolicy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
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
    private boolean syncing;
    private long credentialGeneration;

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
        TrainingOutboxPolicy.write(tokenFile, saved.toString(), 64 * 1024);
        credentialGeneration++;
    }

    synchronized void clearToken() {
        // Credential file is private to this app. The Android Keystore key is intentionally retained.
        if (tokenFile.exists()) tokenFile.delete();
        credentialGeneration++;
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
        JSONObject saved = new JSONObject(TrainingOutboxPolicy.read(tokenFile, 64 * 1024));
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
        if (savedBattle.optJSONObject("model_context") != null) clean.put("model_context", savedBattle.getJSONObject("model_context"));
        String id = sha256(clean.toString());
        clean.put("record_id", id);
        JSONArray queue = readQueue();
        for (int i = 0; i < queue.length(); i++) {
            JSONObject queued = queue.optJSONObject(i);
            if (queued != null && id.equals(queued.optString("record_id"))) return false;
        }
        queue.put(clean);
        TrainingOutboxPolicy.write(queueFile, queue.toString(), TrainingOutboxPolicy.MAX_LOCAL_BYTES);
        return true;
    }

    private boolean isInformative(JSONObject record) {
        JSONObject model = record.optJSONObject("model_context");
        if (model != null) {
            double p = model.optDouble("model_win_probability", -1);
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
    String syncPending() throws Exception {
        final String token;
        final JSONArray pending;
        final long generation;
        synchronized (this) {
            if (syncing) return "Синхронизация уже выполняется.";
            token = readToken();
            pending = readQueue();
            generation = credentialGeneration;
            syncing = true;
        }
        java.util.Set<String> sentIds = new java.util.HashSet<>();
        try {
            int attempts = 0;
            for (int i=0; i<pending.length() && attempts<TrainingOutboxPolicy.MAX_RECORDS_PER_SYNC; i++) {
                JSONObject record = pending.optJSONObject(i);
                if (record == null) continue; // Preserve malformed/non-object records for recovery.
                String id = record.optString("record_id");
                if (!id.matches("[0-9a-f]{64}")) continue;
                synchronized (this) {
                    if (generation != credentialGeneration || Thread.currentThread().isInterrupted()) break;
                }
                attempts++;
                try {
                    uploadIfMissing(token, record);
                    sentIds.add(id);
                } catch (Exception failure) {
                    // A network/rate-limit/credential failure must not hold up every other app task.
                    break;
                }
            }
            synchronized (this) {
                // Re-read under lock: preserve records enqueued while networking was in progress.
                JSONArray current = readQueue();
                JSONArray retry = new JSONArray();
                for (int i=0;i<current.length();i++) {
                    JSONObject record = current.optJSONObject(i);
                    if (record == null || !sentIds.contains(record.optString("record_id"))) retry.put(current.get(i));
                }
                if (!sentIds.isEmpty()) TrainingOutboxPolicy.write(queueFile, retry.toString(), TrainingOutboxPolicy.MAX_LOCAL_BYTES);
                return "Отправлено или уже было в GitHub: " + sentIds.size()
                        + ". Осталось в очереди: " + retry.length() + ". Повторите синхронизацию для следующей части.";
            }
        } finally {
            synchronized (this) { syncing = false; }
        }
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
        try {
            try (OutputStream out = put.getOutputStream()) { out.write(bytes); }
            status = put.getResponseCode();
            if (status != 201 && status != 200) throw new java.io.IOException("GitHub upload HTTP " + status);
        } finally { put.disconnect(); }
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
            return new JSONArray(TrainingOutboxPolicy.read(queueFile, TrainingOutboxPolicy.MAX_LOCAL_BYTES));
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
}
