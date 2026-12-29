package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import javax.net.ssl.HttpsURLConnection;

/** Owns PixyShip ship-catalog network loading, JSON decoding and on-device cache. */
final class PixyShipCatalogRepository {
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_CACHE_BYTES = MAX_BYTES + 16 * 1024;
    private static final String SHIP_CATALOG_URL = "https://pixyship.com/api/ships";
    private static final String SHIP_CATALOG_CACHE = "ship_catalog.json";
    private final Activity activity;
    private final Executor executor;

    PixyShipCatalogRepository(Activity activity, Executor executor) {
        this.activity = activity; this.executor = executor;
    }

void fetchShipCatalog(
                    Spinner spinner,
                    List<JSONObject> hullItems,
                    List<String> hullLabels,
                    TextView status
    ) {
                executor.execute(() -> {
                    HttpsURLConnection connection = null;
                    try {
                        connection = (HttpsURLConnection) new URL(SHIP_CATALOG_URL).openConnection();
                        connection.setRequestMethod("GET");
                        connection.setConnectTimeout(10_000);
                        connection.setReadTimeout(30_000);
                        connection.setRequestProperty("Accept", "application/json");
                        connection.setRequestProperty("Referer", "https://pixyship.com/");
                        connection.setRequestProperty("Origin", "https://pixyship.com");
                        int responseCode = connection.getResponseCode();
                        if (responseCode < 200 || responseCode >= 300) {
                            throw new IllegalStateException("PixyShip вернул HTTP " + responseCode + ".");
                        }
                        byte[] bytes = readBounded(connection.getInputStream(), MAX_BYTES);
                        CatalogParseResult parsed = parseCatalog(bytes, "ships");
                        byte[] cache = OfflineCatalogCache.wrap("ships", bytes, System.currentTimeMillis());
                        OfflineCatalogCache.writeAtomically(activity.getFilesDir(), SHIP_CATALOG_CACHE, cache);
                        activity.runOnUiThread(() -> {
                            for (int i = 0; i < parsed.records.length(); i++) {
                                JSONObject hull = parsed.records.optJSONObject(i);
                                if (hull != null) upsertHull(hullItems, hullLabels, hull);
                            }
                            spinner.setAdapter(new ArrayAdapter<>(
                                    activity, android.R.layout.simple_spinner_dropdown_item, hullLabels
                            ));
                            status.setText("Список корпусов PixyShip обновлён: "
                                    + parsed.records.length() + " записей с размерами из источника."
                                    + (parsed.rejectedRecords == 0 ? "" : " Исключено записей без ID или размеров: "
                                    + parsed.rejectedRecords + ".")
                                    + " PixyShip — сторонний источник; макеты сохраняются локально.");
                        });
                    } catch (Exception error) {
                        activity.runOnUiThread(() -> status.setText("Корпуса PixyShip недоступны: "
                                + error.getMessage()
                                + ". Можно использовать свободную сетку либо ранее сохранённый макет."));
                    } finally {
                        if (connection != null) {
                            connection.disconnect();
                        }
                    }
                });
    }

JSONArray readShipCatalogCache() {
                try (InputStream input = OfflineCatalogCache.openRead(activity.getFilesDir(), SHIP_CATALOG_CACHE)) {
                    byte[] cached = readBounded(input, MAX_CACHE_BYTES);
                    return parseCatalog(OfflineCatalogCache.unwrap(cached, "ships"), "ships").records;
                } catch (Exception ignored) {
                    return null;
                }
    }

private static void upsertHull(List<JSONObject> hulls, List<String> labels, JSONObject incoming) {
                 String id = incoming.optString("id", "").trim();
                 if (id.isEmpty() || "custom".equals(id)) return;
                 for (int i = 1; i < hulls.size(); i++) {
                     if (id.equals(hulls.get(i).optString("id", "").trim())) {
                         hulls.set(i, incoming); labels.set(i, hullLabel(incoming)); return;
                     }
                 }
                 hulls.add(incoming); labels.add(hullLabel(incoming));
     }

static String hullLabel(JSONObject hull) {
    return hull.optString("name", "Корпус") + " • " + hullLevelLabel(hull)
            + " • ID " + hull.optString("id");
}

static String hullLevelLabel(JSONObject hull) {
    Object level = hull.opt("level");
    if (level instanceof Number) {
        double number = ((Number) level).doubleValue();
        if (number >= 1 && number == Math.rint(number)) {
            return "ур. " + (int) number;
        }
    } else if (level instanceof String) {
        String text = ((String) level).trim();
        if (text.matches("[0-9]+")) {
            try {
                int number = Integer.parseInt(text);
                if (number > 0) {
                    return "ур. " + number;
                }
            } catch (NumberFormatException ignored) {
                return "уровень неизвестен";
            }
        }
    }
    return "уровень неизвестен";
}

static JSONArray parseCatalogMap(byte[] bytes, String catalogKey) throws JSONException {
                return parseCatalog(bytes, catalogKey).records;
    }

static CatalogParseResult parseCatalog(byte[] bytes, String catalogKey) throws JSONException {
                JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                Object data = root.has("data") ? root.opt("data") : root;
                if (!(data instanceof JSONObject)) {
                    throw new JSONException("Каталог " + catalogKey + " имеет неверный формат.");
                }
                JSONObject records = (JSONObject) data;
                JSONArray result = new JSONArray();
                Set<String> seenIds = new HashSet<>();
                int rejectedRecords = 0;
                java.util.Iterator<String> keys = records.keys();
                while (keys.hasNext()) {
                    JSONObject item = records.optJSONObject(keys.next());
                    if (item == null || !hasValidHullId(item) || !hasValidDimensions(item)) {
                        rejectedRecords++;
                        continue;
                    }
                    String id = item.optString("id").trim();
                    if (!seenIds.add(id)) {
                        throw new JSONException("В каталоге " + catalogKey + " повторяется ID корпуса: " + id);
                    }
                    JSONObject hull = new JSONObject(item.toString());
                    hull.put("catalog_source", "pixyship_api");
                    hull.put("layout_geometry_status", "source_reported");
                    result.put(hull);
                }
                if (result.length() == 0) {
                    throw new JSONException("В каталоге " + catalogKey
                            + " нет записей с ID и положительными размерами корпуса.");
                }
                return new CatalogParseResult(result, rejectedRecords);
    }

static final class CatalogParseResult {
    final JSONArray records;
    final int rejectedRecords;

    CatalogParseResult(JSONArray records, int rejectedRecords) {
        this.records = records;
        this.rejectedRecords = rejectedRecords;
    }
}

private static boolean hasValidHullId(JSONObject hull) {
    Object id = hull.opt("id");
    String value = hull.optString("id", "").trim();
    return (id instanceof String || id instanceof Number)
            && !value.isEmpty() && !"custom".equalsIgnoreCase(value);
}

private static boolean hasValidDimensions(JSONObject hull) {
    return isValidDimension(hull.opt("columns")) && isValidDimension(hull.opt("rows"));
}

private static boolean isValidDimension(Object value) {
    if (value instanceof String) {
        String text = ((String) value).trim();
        if (!text.matches("[0-9]+")) {
            return false;
        }
        try {
            value = Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
    if (!(value instanceof Number)) {
        return false;
    }
    double dimension = ((Number) value).doubleValue();
    return dimension >= 1 && dimension <= 30 && dimension == Math.rint(dimension);
}

private static byte[] readBounded(InputStream stream, int maximumBytes) throws Exception {
        if (stream == null) {
            throw new IllegalArgumentException("Не удалось открыть поток данных.");
        }
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > maximumBytes) {
                    throw new IllegalArgumentException("Размер загружаемых данных превышает "
                            + maximumBytes / (1024 * 1024) + " МБ.");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }
}
