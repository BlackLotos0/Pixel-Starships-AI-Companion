package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.view.View;
import android.widget.Filter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import javax.net.ssl.HttpsURLConnection;

/** Owns the PixyShip room catalog UI, refresh pipeline, cache and filters. */
final class RoomCatalogController {
    private static final int MAX_ROOM_CATALOG_BYTES = 8 * 1024 * 1024;
    private static final String ROOM_CATALOG_URL = "https://pixyship.com/api/rooms";
    private static final String ROOM_CATALOG_CACHE = "room_catalog.json";
    private static final String ROOM_CATALOG_ASSET = "room-catalog-snapshot.json";
    private static final String PREFERENCES = "companion";
    private final Activity activity;
    private final Executor executor;

    RoomCatalogController(Activity activity, Executor executor) { this.activity = activity; this.executor = executor; }

void openRoomCatalog() {
            AlertDialog dialog = new AlertDialog.Builder(activity)
                    .setTitle("Каталог отсеков")
                    .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                    .create();
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            int padding = dp(12);
            content.setPadding(padding, padding, padding, padding);

            TextView status = new TextView(activity);
            status.setText("Каталог загружается…");
            content.addView(status);

            EditText search = new EditText(activity);
            search.setHint("Поиск по названию или типу");
            content.addView(search);

            Spinner characteristic = new Spinner(activity);
            characteristic.setAdapter(new ArrayAdapter<>(
                    activity,
                    android.R.layout.simple_spinner_dropdown_item,
                    new String[]{
                            "Любая характеристика", "Название", "Тип", "Уровень", "Минимальный уровень корабля",
                            "Размер", "Энергия", "Генерация энергии", "Прочность", "Защита", "Вместимость",
                            "Перезарядка", "Дальность", "Урон отсеку", "Урон корпусу", "Урон щиту",
                            "Урон экипажу", "Ограничения"
                    }
            ));
            content.addView(characteristic);
            LinearLayout characteristicFilter = new LinearLayout(activity);
            characteristicFilter.setOrientation(LinearLayout.HORIZONTAL);
            Spinner comparison = new Spinner(activity);
            comparison.setAdapter(new ArrayAdapter<>(
                    activity,
                    android.R.layout.simple_spinner_dropdown_item,
                    new String[]{"содержит", "=", "≥", "≤"}
            ));
            characteristicFilter.addView(comparison, new LinearLayout.LayoutParams(0, dp(52), 1));
            EditText characteristicValue = new EditText(activity);
            characteristicValue.setHint("значение");
            characteristicFilter.addView(characteristicValue, new LinearLayout.LayoutParams(0, dp(52), 2));
            content.addView(characteristicFilter);

            ListView list = new ListView(activity);
            content.addView(list, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(380)
            ));

            Button refresh = new Button(activity);
            refresh.setText("Обновить список из PixyShip");
            content.addView(refresh);

            dialog.setView(content);
            dialog.show();
            dialog.getWindow().setLayout(
                    (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94),
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );

            JSONArray cached = readCachedCatalog();
            if (cached == null) {
                cached = readAssetCatalog();
            }
            if (cached != null) {
                attachRoomCatalog(cached, search, characteristic, comparison, characteristicValue, list);
                status.setText("Сохранённый каталог: " + cached.length() + " отсеков. "
                        + (readCachedCatalog() == null
                        ? "Встроенный офлайн-снимок; параметры могут быть неполными."
                        : readRoomCatalogCacheTime()));
            } else {
                status.setText("Каталог не найден: повторно установите приложение или подключитесь к сети.");
            }

            refresh.setOnClickListener(view ->
                    fetchRoomCatalog(status, search, characteristic, comparison, characteristicValue, list, refresh));
            fetchRoomCatalog(status, search, characteristic, comparison, characteristicValue, list, refresh);
        }

private void fetchRoomCatalog(
            TextView status,
            EditText search,
            Spinner characteristic,
            Spinner comparison,
            EditText characteristicValue,
            ListView list,
            Button refresh
    ) {
            refresh.setEnabled(false);
            status.setText("Загружаю каталог PixyShip…");
            executor.execute(() -> {
                HttpsURLConnection connection = null;
                try {
                    connection = (HttpsURLConnection) new URL(ROOM_CATALOG_URL).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(10_000);
                    connection.setReadTimeout(30_000);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("Referer", "https://pixyship.com/");
                    connection.setRequestProperty("Origin", "https://pixyship.com");
                    connection.setRequestProperty(
                            "User-Agent",
                            "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36"
                    );
                    int responseCode = connection.getResponseCode();
                    if (responseCode < 200 || responseCode >= 300) {
                        throw new IllegalStateException("PixyShip вернул HTTP " + responseCode + ".");
                    }
                    byte[] response = readBounded(connection.getInputStream(), MAX_ROOM_CATALOG_BYTES);
                    JSONArray rooms = parseRoomCatalog(response);
                    persistRoomCatalog(response);
                    activity.runOnUiThread(() -> {
                        attachRoomCatalog(rooms, search, characteristic, comparison, characteristicValue, list);
                        status.setText("Каталог PixyShip обновлён: " + rooms.length() + " отсеков. "
                                + DateFormat.getDateTimeInstance().format(new Date()));
                        refresh.setEnabled(true);
                    });
                } catch (Exception error) {
                    activity.runOnUiThread(() -> {
                        JSONArray available = readCachedCatalog();
                        if (available == null) {
                            available = readAssetCatalog();
                        }
                        if (available != null) {
                            attachRoomCatalog(available, search, characteristic, comparison, characteristicValue, list);
                        }
                        status.setText("Не удалось обновить каталог: " + error.getMessage()
                                + "\nПоказан локальный снимок или последняя загруженная версия.");
                        refresh.setEnabled(true);
                    });
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
            });
        }

private void attachRoomCatalog(
            JSONArray rooms,
            EditText search,
            Spinner characteristic,
            Spinner comparison,
            EditText characteristicValue,
            ListView list
    ) {
            RoomCatalogAdapter adapter = new RoomCatalogAdapter(rooms);
            list.setAdapter(adapter);
            if (search.getTag() == null) {
                search.setTag(new Object[]{characteristic, comparison, characteristicValue});
                search.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        Object currentAdapter = list.getAdapter();
                        if (currentAdapter instanceof RoomCatalogAdapter) {
                            filterRoomCatalog((RoomCatalogAdapter) currentAdapter,
                                    search, characteristic, comparison, characteristicValue);
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                });
                android.widget.AdapterView.OnItemSelectedListener update = new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                        Object currentAdapter = list.getAdapter();
                        if (currentAdapter instanceof RoomCatalogAdapter) {
                            filterRoomCatalog((RoomCatalogAdapter) currentAdapter,
                                    search, characteristic, comparison, characteristicValue);
                        }
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                };
                characteristic.setOnItemSelectedListener(update);
                comparison.setOnItemSelectedListener(update);
                characteristicValue.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        Object currentAdapter = list.getAdapter();
                        if (currentAdapter instanceof RoomCatalogAdapter) {
                            filterRoomCatalog((RoomCatalogAdapter) currentAdapter,
                                    search, characteristic, comparison, characteristicValue);
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                });
            }
            list.setOnItemClickListener((parent, view, position, id) -> {
                Object currentAdapter = list.getAdapter();
                JSONObject room = currentAdapter instanceof RoomCatalogAdapter
                        ? ((RoomCatalogAdapter) currentAdapter).getItem(position) : null;
                if (room != null) {
                    new AlertDialog.Builder(activity)
                            .setTitle(room.optString("name", "Отсек"))
                            .setMessage(formatRoomDetails(room))
                            .setPositiveButton("Закрыть", (ignored, which) -> ignored.dismiss())
                            .show();
                }
            });
        }

private void filterRoomCatalog(
                    RoomCatalogAdapter adapter,
                    EditText search,
                    Spinner characteristic,
                    Spinner comparison,
                    EditText value
    ) {
                adapter.setFilters(
                        search.getText().toString(),
                        characteristic.getSelectedItem() == null ? "Любая характеристика"
                                : characteristic.getSelectedItem().toString(),
                        comparison.getSelectedItem() == null ? "содержит"
                                : comparison.getSelectedItem().toString(),
                        value.getText().toString()
                );
                adapter.getFilter().filter(search.getText().toString());
    }

JSONArray readAssetCatalog() {
                try (InputStream input = activity.getAssets().open(ROOM_CATALOG_ASSET)) {
                    return parseRoomCatalog(readBounded(input, MAX_ROOM_CATALOG_BYTES));
                } catch (Exception error) {
                    return null;
                }
    }

JSONArray readCachedCatalog() {
            try (InputStream input = activity.openFileInput(ROOM_CATALOG_CACHE)) {
                return parseRoomCatalog(readBounded(input, MAX_ROOM_CATALOG_BYTES));
            } catch (Exception ignored) {
                return null;
            }
        }

private String readRoomCatalogCacheTime() {
            long savedAt = activity.getSharedPreferences(PREFERENCES, Activity.MODE_PRIVATE)
                    .getLong("room_catalog_saved_at", 0);
            if (savedAt == 0) {
                return "Время обновления неизвестно.";
            }
            return "Обновлён " + DateFormat.getDateTimeInstance().format(new Date(savedAt)) + ".";
        }

private void persistRoomCatalog(byte[] response) throws Exception {
            try (java.io.FileOutputStream output = activity.openFileOutput(ROOM_CATALOG_CACHE, Activity.MODE_PRIVATE)) {
                output.write(response);
                output.getFD().sync();
            }
            activity.getSharedPreferences(PREFERENCES, Activity.MODE_PRIVATE)
                    .edit()
                    .putLong("room_catalog_saved_at", System.currentTimeMillis())
                    .apply();
        }

private static JSONArray parseRoomCatalog(byte[] response) throws JSONException {
            JSONObject root = new JSONObject(new String(response, StandardCharsets.UTF_8));
            Object data = root.has("data") ? root.opt("data") : root;
            JSONArray records = root.optJSONArray("records");
            if (records != null) {
                JSONArray normalized = new JSONArray();
                for (int i = 0; i < records.length(); i++) {
                    JSONObject record = records.optJSONObject(i);
                    if (record == null) {
                        continue;
                    }
                    JSONObject room = new JSONObject(record.toString());
                    room.put("id", room.optString("room", "record-" + i) + "#" + i);
                    room.put("name", room.optString("room", "Отсек"));
                    room.put("type", room.optString("section", "неизвестный тип"));
                    room.put("catalog_source", "database_snapshot");
                    normalized.put(room);
                }
                if (normalized.length() == 0) {
                    throw new JSONException("Во встроенном снимке не найдено отсеков.");
                }
                return normalized;
            }
            if (!(data instanceof JSONObject)) {
                throw new JSONException("Ответ каталога имеет неверный формат.");
            }
            JSONObject roomMap = (JSONObject) data;
            JSONArray rooms = new JSONArray();
            java.util.Iterator<String> keys = roomMap.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject room = roomMap.optJSONObject(key);
                if (room == null || !room.has("id")) {
                    continue;
                }
                room.put("catalog_source", "pixyship_api");
                rooms.put(room);
            }
            if (rooms.length() == 0) {
                throw new JSONException("В ответе не найдено ни одного отсека.");
            }
            return rooms;
        }

private String formatRoomDetails(JSONObject room) {
            StringBuilder details = new StringBuilder();
            appendRoomDetail(details, "ID", room, "id");
            appendRoomDetail(details, "Тип", room, "type");
            appendRoomDetail(details, "Уровень", room, "level");
            appendRoomDetail(details, "Размер", room, "width", "×", "height");
            appendRoomDetail(details, "Минимальный уровень корабля", room, "min_ship_level");
            appendRoomDetail(details, "Потребление энергии", room, "power_use");
            appendRoomDetail(details, "Генерация энергии", room, "power_gen");
            appendRoomDetail(details, "Прочность", room, "hp");
            appendRoomDetail(details, "Защита", room, "defense");
            appendRoomDetail(details, "Вместимость", room, "capacity");
            appendRoomDetail(details, "Перезарядка", room, "reload");
            appendRoomDetail(details, "Дальность", room, "range");
            appendRoomDetail(details, "Минимальная дальность", room, "min_range");
            appendRoomDetail(details, "Урон отсеку", room, "system_damage");
            appendRoomDetail(details, "Урон корпусу", room, "hull_damage");
            appendRoomDetail(details, "Урон щиту", room, "shield_damage");
            appendRoomDetail(details, "Урон экипажу", room, "character_damage");
            appendRoomDetail(details, "Прямой урон отсеку", room, "direct_system_damage");
            appendRoomDetail(details, "Залп", room, "volley");
            appendRoomDetail(details, "Задержка залпа", room, "volley_delay");
            appendRoomDetail(details, "Тип производства", room, "manufacture_type");
            appendRoomDetail(details, "ID производимого отряда", room, "craft_design_id");
            appendRoomDetail(details, "Вместимость производства", room, "manufacture_capacity");
            appendRoomDetail(details, "Короткое имя", room, "short_name");
            if (!room.optString("values", "").isEmpty()) {
                details.append("Параметры из офлайн-снимка: ")
                        .append(room.optString("values")).append('\n');
                details.append("Раздел источника: ")
                        .append(room.optString("section", "не указан")).append('\n');
            }
            details.append("Источник: ").append(
                    "database_snapshot".equals(room.optString("catalog_source"))
                            ? "снимок базы пользователя (возможны пробелы в параметрах)"
                            : "PixyShip API"
            ).append('\n');
            details.append("\nВсе поля PixyShip:\n");
            try {
                details.append(room.toString(2));
            } catch (JSONException error) {
                details.append(room.toString());
            }
            return details.toString();
        }

private final class RoomCatalogAdapter extends BaseAdapter implements android.widget.Filterable {
            private final List<JSONObject> source = new ArrayList<>();
            private List<JSONObject> visible = new ArrayList<>();
            private String searchText = "";
            private String characteristic = "Любая характеристика";
            private String comparison = "содержит";
            private String characteristicValue = "";
            private final Filter filter = new Filter() {
                @Override
                protected FilterResults performFiltering(CharSequence constraint) {
                    String query = searchText.trim().toLowerCase(Locale.ROOT);
                    List<JSONObject> matches = new ArrayList<>();
                    for (JSONObject room : source) {
                        String searchable = room.optString("name", "") + " "
                                + room.optString("short_name", "") + " "
                                + room.optString("type", "") + " "
                                + room.optString("id", "") + " " + room.optString("values", "");
                        if (searchable.toLowerCase(Locale.ROOT).contains(query)
                                && matchesCharacteristic(room)) {
                            matches.add(room);
                        }
                    }
                    FilterResults results = new FilterResults();
                    results.values = matches;
                    results.count = matches.size();
                    return results;
                }

                @Override
                @SuppressWarnings("unchecked")
                protected void publishResults(CharSequence constraint, FilterResults results) {
                    visible = (List<JSONObject>) results.values;
                    notifyDataSetChanged();
                }
            };

            RoomCatalogAdapter(JSONArray rooms) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null) {
                        source.add(room);
                    }
                }
                Collections.sort(source, Comparator
                        .comparing((JSONObject room) -> room.optString("type", ""))
                        .thenComparing(room -> room.optString("name", "")));
                visible = new ArrayList<>(source);
            }

            @Override
            public int getCount() {
                return visible.size();
            }

            @Override
            public JSONObject getItem(int position) {
                return visible.get(position);
            }

            @Override
            public long getItemId(int position) {
                return getItem(position).optLong("id", position);
            }

            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView row = convertView instanceof TextView
                        ? (TextView) convertView
                        : new TextView(activity);
                JSONObject room = getItem(position);
                row.setText(room.optString("name", "Отсек")
                        + "  •  " + room.optString("type", "тип не указан")
                        + "  •  ID " + room.optString("id", "?"));
                row.setTextSize(15);
                row.setPadding(dp(10), dp(12), dp(10), dp(12));
                return row;
            }

            @Override
            public Filter getFilter() {
                return filter;
            }

            void setFilters(
                    String searchText,
                    String characteristic,
                    String comparison,
                    String characteristicValue
            ) {
                this.searchText = searchText;
                this.characteristic = characteristic;
                this.comparison = comparison;
                this.characteristicValue = characteristicValue.trim();
            }

            private boolean matchesCharacteristic(JSONObject room) {
                if (characteristic.equals("Любая характеристика") || characteristicValue.isEmpty()) {
                    return true;
                }
                String actual = roomCharacteristic(room, characteristic);
                if (actual.isEmpty()) {
                    return false;
                }
                if (comparison.equals("содержит")) {
                    return actual.toLowerCase(Locale.ROOT)
                            .contains(characteristicValue.toLowerCase(Locale.ROOT));
                }
                try {
                    double wanted = Double.parseDouble(characteristicValue.replace(',', '.'));
                    java.util.regex.Matcher numbers = java.util.regex.Pattern
                            .compile("-?\\d+(?:[.,]\\d+)?")
                            .matcher(actual);
                    boolean foundNumber = false;
                    while (numbers.find()) {
                        foundNumber = true;
                        double found = Double.parseDouble(numbers.group().replace(',', '.'));
                        if ((comparison.equals("=") && found == wanted)
                                || (comparison.equals("≥") && found >= wanted)
                                || (comparison.equals("≤") && found <= wanted)) {
                            return true;
                        }
                    }
                    return !foundNumber && comparison.equals("=")
                            && actual.equalsIgnoreCase(characteristicValue);
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }

private static String roomCharacteristic(JSONObject room, String characteristic) {
        String key;
        switch (characteristic) {
            case "Название": key = "name"; break;
            case "Тип": key = "type"; break;
            case "Уровень": key = "level"; break;
            case "Минимальный уровень корабля": key = "min_ship_level"; break;
            case "Размер": key = "width"; break;
            case "Энергия": key = "power_use"; break;
            case "Генерация энергии": key = "power_gen"; break;
            case "Прочность": key = "hp"; break;
            case "Защита": key = "defense"; break;
            case "Вместимость": key = "capacity"; break;
            case "Перезарядка": key = "reload"; break;
            case "Дальность": key = "range"; break;
            case "Урон отсеку": key = "system_damage"; break;
            case "Урон корпусу": key = "hull_damage"; break;
            case "Урон щиту": key = "shield_damage"; break;
            case "Урон экипажу": key = "character_damage"; break;
            case "Ограничения": key = "availability"; break;
            default: return "";
        }
        Object value = room.opt(key);
        if (value != null && value != JSONObject.NULL && !value.toString().isEmpty()) {
            if (characteristic.equals("Размер")) {
                Object height = room.opt("height");
                return height == null ? value.toString() : value + "×" + height;
            }
            return value.toString();
        }
        if (characteristic.equals("Тип") && room.has("section")) {
            return room.optString("section");
        }
        String values = room.optString("values", "");
        String label = characteristic + "=";
        for (String item : values.split(";")) {
            String trimmed = item.trim();
            if (trimmed.startsWith(label)) {
                return trimmed.substring(label.length()).trim();
            }
        }
        if (characteristic.equals("Ограничения")) {
            for (String item : values.split(";")) {
                if (item.toLowerCase(Locale.ROOT).contains("доступность")
                        || item.toLowerCase(Locale.ROOT).contains("огранич")) {
                    return item;
                }
            }
        }
        return "";
    }

private static void appendRoomDetail(
                StringBuilder output,
                String label,
                JSONObject room,
                String key
        ) {
            Object value = room.opt(key);
            if (value != null && value != JSONObject.NULL && !value.toString().isEmpty()) {
                output.append(label).append(": ").append(value).append('\n');
            }
        }

private static void appendRoomDetail(
                StringBuilder output,
                String label,
                JSONObject room,
                String firstKey,
                String separator,
                String secondKey
        ) {
            Object first = room.opt(firstKey);
            Object second = room.opt(secondKey);
            if (first != null && second != null
                    && first != JSONObject.NULL && second != JSONObject.NULL) {
                output.append(label).append(": ").append(first).append(separator).append(second).append('\n');
            }
        }

private final class RoomCatalogAdapter extends BaseAdapter implements android.widget.Filterable {
            private final List<JSONObject> source = new ArrayList<>();
            private List<JSONObject> visible = new ArrayList<>();
            private String searchText = "";
            private String characteristic = "Любая характеристика";
            private String comparison = "содержит";
            private String characteristicValue = "";
            private final Filter filter = new Filter() {
                @Override
                protected FilterResults performFiltering(CharSequence constraint) {
                    String query = searchText.trim().toLowerCase(Locale.ROOT);
                    List<JSONObject> matches = new ArrayList<>();
                    for (JSONObject room : source) {
                        String searchable = room.optString("name", "") + " "
                                + room.optString("short_name", "") + " "
                                + room.optString("type", "") + " "
                                + room.optString("id", "") + " " + room.optString("values", "");
                        if (searchable.toLowerCase(Locale.ROOT).contains(query)
                                && matchesCharacteristic(room)) {
                            matches.add(room);
                        }
                    }
                    FilterResults results = new FilterResults();
                    results.values = matches;
                    results.count = matches.size();
                    return results;
                }

                @Override
                @SuppressWarnings("unchecked")
                protected void publishResults(CharSequence constraint, FilterResults results) {
                    visible = (List<JSONObject>) results.values;
                    notifyDataSetChanged();
                }
            };

            RoomCatalogAdapter(JSONArray rooms) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null) {
                        source.add(room);
                    }
                }
                Collections.sort(source, Comparator
                        .comparing((JSONObject room) -> room.optString("type", ""))
                        .thenComparing(room -> room.optString("name", "")));
                visible = new ArrayList<>(source);
            }

            @Override
            public int getCount() {
                return visible.size();
            }

            @Override
            public JSONObject getItem(int position) {
                return visible.get(position);
            }

            @Override
            public long getItemId(int position) {
                return getItem(position).optLong("id", position);
            }

            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView row = convertView instanceof TextView
                        ? (TextView) convertView
                        : new TextView(activity);
                JSONObject room = getItem(position);
                row.setText(room.optString("name", "Отсек")
                        + "  •  " + room.optString("type", "тип не указан")
                        + "  •  ID " + room.optString("id", "?"));
                row.setTextSize(15);
                row.setPadding(dp(10), dp(12), dp(10), dp(12));
                return row;
            }

            @Override
            public Filter getFilter() {
                return filter;
            }

            void setFilters(
                    String searchText,
                    String characteristic,
                    String comparison,
                    String characteristicValue
            ) {
                this.searchText = searchText;
                this.characteristic = characteristic;
                this.comparison = comparison;
                this.characteristicValue = characteristicValue.trim();
            }

            private boolean matchesCharacteristic(JSONObject room) {
                if (characteristic.equals("Любая характеристика") || characteristicValue.isEmpty()) {
                    return true;
                }
                String actual = roomCharacteristic(room, characteristic);
                if (actual.isEmpty()) {
                    return false;
                }
                if (comparison.equals("содержит")) {
                    return actual.toLowerCase(Locale.ROOT)
                            .contains(characteristicValue.toLowerCase(Locale.ROOT));
                }
                try {
                    double wanted = Double.parseDouble(characteristicValue.replace(',', '.'));
                    java.util.regex.Matcher numbers = java.util.regex.Pattern
                            .compile("-?\\d+(?:[.,]\\d+)?")
                            .matcher(actual);
                    boolean foundNumber = false;
                    while (numbers.find()) {
                        foundNumber = true;
                        double found = Double.parseDouble(numbers.group().replace(',', '.'));
                        if ((comparison.equals("=") && found == wanted)
                                || (comparison.equals("≥") && found >= wanted)
                                || (comparison.equals("≤") && found <= wanted)) {
                            return true;
                        }
                    }
                    return !foundNumber && comparison.equals("=")
                            && actual.equalsIgnoreCase(characteristicValue);
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }

private static String roomCharacteristic(JSONObject room, String characteristic) {
        String key;
        switch (characteristic) {
            case "Название": key = "name"; break;
            case "Тип": key = "type"; break;
            case "Уровень": key = "level"; break;
            case "Минимальный уровень корабля": key = "min_ship_level"; break;
            case "Размер": key = "width"; break;
            case "Энергия": key = "power_use"; break;
            case "Генерация энергии": key = "power_gen"; break;
            case "Прочность": key = "hp"; break;
            case "Защита": key = "defense"; break;
            case "Вместимость": key = "capacity"; break;
            case "Перезарядка": key = "reload"; break;
            case "Дальность": key = "range"; break;
            case "Урон отсеку": key = "system_damage"; break;
            case "Урон корпусу": key = "hull_damage"; break;
            case "Урон щиту": key = "shield_damage"; break;
            case "Урон экипажу": key = "character_damage"; break;
            case "Ограничения": key = "availability"; break;
            default: return "";
        }
        Object value = room.opt(key);
        if (value != null && value != JSONObject.NULL && !value.toString().isEmpty()) {
            if (characteristic.equals("Размер")) {
                Object height = room.opt("height");
                return height == null ? value.toString() : value + "×" + height;
            }
            return value.toString();
        }
        if (characteristic.equals("Тип") && room.has("section")) {
            return room.optString("section");
        }
        String values = room.optString("values", "");
        String label = characteristic + "=";
        for (String item : values.split(";")) {
            String trimmed = item.trim();
            if (trimmed.startsWith(label)) {
                return trimmed.substring(label.length()).trim();
            }
        }
        if (characteristic.equals("Ограничения")) {
            for (String item : values.split(";")) {
                if (item.toLowerCase(Locale.ROOT).contains("доступность")
                        || item.toLowerCase(Locale.ROOT).contains("огранич")) {
                    return item;
                }
            }
        }
        return "";
    }
    private static byte[] readBounded(InputStream stream, int maximumBytes) throws Exception {
        if (stream == null) throw new IllegalArgumentException("Не удалось открыть поток каталога.");
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int total = 0, count;
            while ((count = input.read(buffer)) != -1) {
                total += count; if (total > maximumBytes) throw new IllegalArgumentException("Размер каталога превышает лимит.");
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }
    private int dp(int value) { return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f); }
}
