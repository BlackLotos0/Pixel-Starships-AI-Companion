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
import java.util.List;
import java.util.concurrent.Executor;
import javax.net.ssl.HttpsURLConnection;

/** Owns PixyShip ship-catalog network loading, JSON decoding and on-device cache. */
final class PixyShipCatalogRepository {
    private static final int MAX_BYTES = 8 * 1024 * 1024;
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
                        JSONArray ships = parseCatalogMap(bytes, "ships");
                        try (java.io.FileOutputStream output = activity.openFileOutput(SHIP_CATALOG_CACHE, Activity.MODE_PRIVATE)) {
                            output.write(bytes);
                            output.getFD().sync();
                        }
                        activity.runOnUiThread(() -> {
                            int oldPosition = spinner.getSelectedItemPosition();
                            for (int i = 0; i < ships.length(); i++) {
                                JSONObject hull = ships.optJSONObject(i);
                                if (hull != null) upsertHull(hullItems, hullLabels, hull);
                            }
                            if (spinner.getAdapter() instanceof ArrayAdapter) {
                                ((ArrayAdapter<?>) spinner.getAdapter()).notifyDataSetChanged();
                            } else {
                                spinner.setAdapter(new ArrayAdapter<>(
                                        activity, android.R.layout.simple_spinner_dropdown_item, hullLabels));
                            }
                            if (oldPosition >= 0 && oldPosition < hullItems.size()) spinner.setSelection(oldPosition);
                            status.setText("Список корпусов PixyShip обновлён. Макеты сохраняются локально по профилям.");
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
                try (InputStream input = activity.openFileInput(SHIP_CATALOG_CACHE)) {
                    return parseCatalogMap(readBounded(input, MAX_BYTES), "ships");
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

 private static String hullLabel(JSONObject hull) {
                 return hull.optString("name", "Корпус") + " • ур. " + hull.optInt("level", 1)
                         + " • " + hull.optInt("columns",0) + "×" + hull.optInt("rows",0);
     }

private static JSONArray parseCatalogMap(byte[] bytes, String catalogKey) throws JSONException {
                JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                Object data = root.has("data") ? root.opt("data") : root;
                if (!(data instanceof JSONObject)) {
                    throw new JSONException("Каталог " + catalogKey + " имеет неверный формат.");
                }
                JSONObject records = (JSONObject) data;
                JSONArray result = new JSONArray();
                java.util.Iterator<String> keys = records.keys();
                while (keys.hasNext()) {
                    JSONObject item = records.optJSONObject(keys.next());
                    if (item != null && item.has("id")) {
                        result.put(item);
                    }
                }
                if (result.length() == 0) {
                    throw new JSONException("Каталог " + catalogKey + " пуст.");
                }
                return result;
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
