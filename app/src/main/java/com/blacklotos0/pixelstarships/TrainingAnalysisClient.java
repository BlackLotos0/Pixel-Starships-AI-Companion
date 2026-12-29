package com.blacklotos0.pixelstarships;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Reads the public, generated training analysis report without requiring a GitHub token. */
final class TrainingAnalysisClient {
    private static final String REPORT_URL = "https://raw.githubusercontent.com/BlackLotos0/Pixel-Starships-AI-Companion/main/training-data/analysis/latest.json";
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    JSONObject fetchLatest() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(REPORT_URL).openConnection();
        connection.setRequestMethod("GET");
        connection.setUseCaches(false);
        connection.setRequestProperty("Cache-Control", "no-cache");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "Pixel-Starships-AI-Companion-Android");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IllegalStateException("GitHub вернул HTTP " + status + ".");
            int length = connection.getContentLength();
            if (length > MAX_BYTES) throw new IllegalStateException("Отчёт GitHub превышает допустимый размер.");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int total = 0; int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_BYTES) throw new IllegalStateException("Отчёт GitHub превышает допустимый размер.");
                    output.write(buffer, 0, count);
                }
                JSONObject report = new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
                if (report.optInt("analysis_schema_version", -1) != 1) throw new IllegalStateException("Неизвестная версия формата отчёта GitHub.");
                if (!report.has("candidate_simulator_tests") || !(report.opt("candidate_simulator_tests") instanceof org.json.JSONArray))
                    throw new IllegalStateException("В отчёте отсутствует список гипотез симулятора.");
                return report;
            }
        } finally { connection.disconnect(); }
    }
}
