package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.SimulationResult;
import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;

public final class MainActivity extends Activity {
    private static final int PICK_IMAGE = 41;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    private static final int MAX_ROOM_CATALOG_BYTES = 8 * 1024 * 1024;
    private static final String ROOM_CATALOG_URL = "https://pixyship.com/api/rooms";
    private static final String ROOM_CATALOG_CACHE = "room_catalog.json";
    private static final String PREFERENCES = "companion";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private EditText rulesInput;
    private EditText researchInput;
    private EditText crewInput;
    private EditText playedCrewInput;
    private EditText attackInput;
    private EditText defenseInput;
    private EditText enemyAttackInput;
    private EditText enemyDefenseInput;
    private EditText endpointInput;
    private EditText ratingInput;
    private EditText extractedFieldsInput;
    private Spinner outcomeSpinner;
    private TextView resultView;
    private TextView extractionSummaryView;
    private LinearLayout extractionReviewPanel;
    private Button saveExtractedFieldsButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(createScreen());
    }

    @Override
    protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private View createScreen() {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(18);
        page.setPadding(padding, padding, padding, padding);
        scrollView.addView(page);

        TextView title = new TextView(this);
        title.setText("Pixel Starships — помощник");
        title.setTextSize(24);
        title.setTypeface(null, Typeface.BOLD);
        page.addView(title);
        addText(page, "Правила вводятся как ID условия -> ID действия. Локальный каталог неполный; неизвестные команды отмечаются как непроверенные. Симулятор приближённый и не является точной копией игры.");

        rulesInput = addField(page, "Команды ИИ (ID условия -> ID действия, одна на строку)", "33 -> 6");
        researchInput = addField(page, "Уровень исследования ИИ (0–1000)", "100", true);
        crewInput = addField(page, "Кандидаты экипажа (Имя=оценка 0–100)", "Medic=72\nGunner=80\nEngineer=75");
        playedCrewInput = addField(page, "Экипаж, использованный в сохранённом бою (Имя + Имя)", "Medic + Gunner");
        attackInput = addField(page, "Ваша атака (условная оценка 0–100)", "65", true);
        defenseInput = addField(page, "Ваша защита (условная оценка 0–100)", "60", true);
        enemyAttackInput = addField(page, "Атака соперника (условная оценка 0–100)", "55", true);
        enemyDefenseInput = addField(page, "Защита соперника (условная оценка 0–100)", "50", true);

        Button diagnoseButton = addButton(page, "Проверить правила ИИ");
        diagnoseButton.setOnClickListener(view -> diagnose());

        Button simulateButton = addButton(page, "Сравнить пары экипажа");
        simulateButton.setOnClickListener(view -> simulate());

        Button roomCatalogButton = addButton(page, "Открыть каталог всех отсеков");
        roomCatalogButton.setOnClickListener(view -> openRoomCatalog());

        addHeading(page, "Обучение на ваших боях");
        outcomeSpinner = new Spinner(this);
        outcomeSpinner.setAdapter(new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Победа", "Поражение"}
        ));
        page.addView(outcomeSpinner);
        ratingInput = addField(page, "Оценка рекомендации (1–5)", "3", true);
        Button saveButton = addButton(page, "Сохранить результат боя");
        saveButton.setOnClickListener(view -> saveBattle());

        addHeading(page, "Анализ фото через Gemini");
        addText(page, "Изображение будет отправлено на указанный HTTPS-сервер, который вызывает Gemini. API-ключ хранится только на сервере.");
        endpointInput = addField(page, "HTTPS URL вашего сервера анализа", "");
        Button imageButton = addButton(page, "Выбрать скриншот");
        imageButton.setOnClickListener(view -> chooseScreenshot());

        extractionReviewPanel = new LinearLayout(this);
        extractionReviewPanel.setOrientation(LinearLayout.VERTICAL);
        extractionReviewPanel.setVisibility(View.GONE);
        extractionSummaryView = new TextView(this);
        extractionReviewPanel.addView(extractionSummaryView);
        extractedFieldsInput = addField(
                extractionReviewPanel,
                "Распознанные поля (исправьте при необходимости, затем подтвердите)",
                ""
        );
        extractedFieldsInput.setSingleLine(false);
        extractedFieldsInput.setMinLines(5);
        extractedFieldsInput.setGravity(android.view.Gravity.TOP);
        Button applyExtractedFieldsButton = addButton(
                extractionReviewPanel,
                "Заполнить форму анализа проверенными данными"
        );
        applyExtractedFieldsButton.setOnClickListener(view -> applyExtractedFields());
        saveExtractedFieldsButton = addButton(extractionReviewPanel, "Сохранить проверенные поля локально");
        saveExtractedFieldsButton.setOnClickListener(view -> saveExtractedFields());
        page.addView(extractionReviewPanel);

        resultView = new TextView(this);
        resultView.setTextSize(16);
        resultView.setPadding(0, dp(18), 0, dp(20));
        page.addView(resultView);
        return scrollView;
    }

    private void diagnose() {
        hideKeyboard();
        int wins = 0;
        int losses = 0;
        JSONArray history;
        try {
            history = getHistory();
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось прочитать локальную историю боёв: " + error.getMessage());
            return;
        }
        finishDiagnose(history, wins, losses);
    }

    private void openRoomCatalog() {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Каталог отсеков")
                    .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                    .create();
            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            int padding = dp(12);
            content.setPadding(padding, padding, padding, padding);

            TextView status = new TextView(this);
            status.setText("Каталог загружается…");
            content.addView(status);

            EditText search = new EditText(this);
            search.setHint("Поиск по названию или типу");
            content.addView(search);

            ListView list = new ListView(this);
            content.addView(list, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(380)
            ));

            Button refresh = new Button(this);
            refresh.setText("Обновить список из PixyShip");
            content.addView(refresh);

            dialog.setView(content);
            dialog.show();
            dialog.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.94),
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );

            JSONArray cached = readRoomCatalogCache();
            if (cached != null) {
                attachRoomCatalog(cached, search, list);
                status.setText("Сохранённый каталог: " + cached.length() + " отсеков. "
                        + readRoomCatalogCacheTime());
            } else {
                status.setText("Локального каталога пока нет. Подключитесь к интернету и обновите список.");
            }

            refresh.setOnClickListener(view -> fetchRoomCatalog(status, search, list, refresh));
            if (cached == null) {
                fetchRoomCatalog(status, search, list, refresh);
            }
        }

    private void fetchRoomCatalog(
            TextView status,
            EditText search,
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
                    runOnUiThread(() -> {
                        attachRoomCatalog(rooms, search, list);
                        status.setText("Каталог PixyShip обновлён: " + rooms.length() + " отсеков. "
                                + DateFormat.getDateTimeInstance().format(new Date()));
                        refresh.setEnabled(true);
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        status.setText("Не удалось обновить каталог: " + error.getMessage()
                                + (readRoomCatalogCache() == null
                                ? "\nПроверьте интернет и попробуйте ещё раз."
                                : "\nПоказан последний сохранённый каталог."));
                        refresh.setEnabled(true);
                    });
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
            });
        }

    private void attachRoomCatalog(JSONArray rooms, EditText search, ListView list) {
            RoomCatalogAdapter adapter = new RoomCatalogAdapter(rooms);
            list.setAdapter(adapter);
            if (search.getTag() == null) {
                search.setTag(Boolean.TRUE);
                search.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        Object currentAdapter = list.getAdapter();
                        if (currentAdapter instanceof RoomCatalogAdapter) {
                            ((RoomCatalogAdapter) currentAdapter).getFilter().filter(value);
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                });
            }
            list.setOnItemClickListener((parent, view, position, id) -> {
                JSONObject room = adapter.getItem(position);
                if (room != null) {
                    new AlertDialog.Builder(this)
                            .setTitle(room.optString("name", "Отсек"))
                            .setMessage(formatRoomDetails(room))
                            .setPositiveButton("Закрыть", (ignored, which) -> ignored.dismiss())
                            .show();
                }
            });
        }

    private JSONArray readRoomCatalogCache() {
            try (InputStream input = openFileInput(ROOM_CATALOG_CACHE)) {
                return parseRoomCatalog(readBounded(input, MAX_ROOM_CATALOG_BYTES));
            } catch (Exception ignored) {
                return null;
            }
        }

    private String readRoomCatalogCacheTime() {
            long savedAt = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .getLong("room_catalog_saved_at", 0);
            if (savedAt == 0) {
                return "Время обновления неизвестно.";
            }
            return "Обновлён " + DateFormat.getDateTimeInstance().format(new Date(savedAt)) + ".";
        }

    private void persistRoomCatalog(byte[] response) throws Exception {
            try (java.io.FileOutputStream output = openFileOutput(ROOM_CATALOG_CACHE, MODE_PRIVATE)) {
                output.write(response);
                output.getFD().sync();
            }
            getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .edit()
                    .putLong("room_catalog_saved_at", System.currentTimeMillis())
                    .apply();
        }

    private static JSONArray parseRoomCatalog(byte[] response) throws JSONException {
            JSONObject root = new JSONObject(new String(response, StandardCharsets.UTF_8));
            Object data = root.has("data") ? root.opt("data") : root;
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
            details.append("\nВсе поля PixyShip:\n");
            try {
                details.append(room.toString(2));
            } catch (JSONException error) {
                details.append(room.toString());
            }
            return details.toString();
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

        private final class RoomCatalogAdapter extends BaseAdapter implements android.widget.Filterable {
            private final List<JSONObject> source = new ArrayList<>();
            private List<JSONObject> visible = new ArrayList<>();
            private final Filter filter = new Filter() {
                @Override
                protected FilterResults performFiltering(CharSequence constraint) {
                    String query = constraint == null
                            ? ""
                            : constraint.toString().trim().toLowerCase(Locale.ROOT);
                    List<JSONObject> matches = new ArrayList<>();
                    for (JSONObject room : source) {
                        String searchable = room.optString("name", "") + " "
                                + room.optString("short_name", "") + " "
                                + room.optString("type", "") + " "
                                + room.optString("id", "");
                        if (searchable.toLowerCase(Locale.ROOT).contains(query)) {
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
                        : new TextView(MainActivity.this);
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

    private void finishDiagnose(JSONArray history, int wins, int losses) {
        String currentRules = rulesInput.getText().toString().trim();
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item != null && currentRules.equals(item.optString("rules"))) {
                if (item.optBoolean("won")) {
                    wins++;
                } else {
                    losses++;
                }
            }
        }
        List<String> findings;
        try {
            findings = new StrategyAnalyzer().diagnose(
                    currentRules,
                    wins,
                    losses,
                    readResearch(researchInput)
            );
        } catch (IllegalArgumentException error) {
            resultView.setText(error.getMessage());
            return;
        }
        StringBuilder text = new StringBuilder("Проверка:\n");
        for (String finding : findings) {
            text.append("• ").append(finding).append('\n');
        }
        text.append("\nДля этих же правил в истории: ")
                .append(wins).append(" побед, ").append(losses).append(" поражений.");
        resultView.setText(text);
    }

    private void simulate() {
        hideKeyboard();
        try {
            List<CrewCandidate> crew = parseCandidates(crewInput.getText().toString());
            List<SimulationResult> results = new BattleSimulator().compareCrew(
                    crew,
                    readRating(attackInput),
                    readRating(defenseInput),
                    readRating(enemyAttackInput),
                    readRating(enemyDefenseInput),
                    getFeedbackByCrew()
            );
            StringBuilder text = new StringBuilder("Оценка модели (500 прогонов на вариант):\n");
            for (int i = 0; i < Math.min(5, results.size()); i++) {
                SimulationResult result = results.get(i);
                text.append(i + 1).append(". ").append(result.getCrew())
                        .append(" — ")
                        .append(String.format(Locale.getDefault(), "%.1f%%", result.getEstimatedWinRate() * 100))
                        .append(" (ваших боёв: ").append(result.getPersonalBattles()).append(")\n");
            }
            text.append("\nЭто условная оценка для сравнения введённых вариантов, не прогноз реального боя.");
            resultView.setText(text);
        } catch (IllegalArgumentException error) {
            resultView.setText(error.getMessage());
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось прочитать локальную историю боёв: " + error.getMessage());
        }
    }

    private void saveBattle() {
        hideKeyboard();
        int rating;
        try {
            rating = Integer.parseInt(ratingInput.getText().toString().trim());
            if (rating < 1 || rating > 5) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException error) {
            resultView.setText("Оценка должна быть целым числом от 1 до 5.");
            return;
        }
        boolean won = outcomeSpinner.getSelectedItemPosition() == 0;
        try {
            String playedCrew = playedCrewInput.getText().toString().trim();
            validatePlayedCrew(playedCrew, parseCandidates(crewInput.getText().toString()));
            JSONArray history = getHistory();
            JSONObject entry = new JSONObject();
            entry.put("rules", rulesInput.getText().toString().trim());
            entry.put("crew", playedCrew);
            entry.put("won", won);
            entry.put("rating", rating);
            entry.put("timestamp", System.currentTimeMillis());
            history.put(entry);
            getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .edit()
                    .putString("history", history.toString())
                    .apply();
            resultView.setText("Результат сохранён локально. Диагностика сможет учитывать историю для этих правил.");
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось сохранить результат: " + error.getMessage());
        } catch (IllegalArgumentException error) {
            resultView.setText(error.getMessage());
        }
    }

    private void saveExtractedFields() {
        hideKeyboard();
        try {
            JSONObject fields = new JSONObject(extractedFieldsInput.getText().toString());
            JSONArray imports = getVerifiedImports();
            JSONObject verifiedImport = new JSONObject();
            verifiedImport.put("fields", fields);
            verifiedImport.put("timestamp", System.currentTimeMillis());
            imports.put(verifiedImport);
            getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .edit()
                    .putString("verified_imports", imports.toString())
                    .apply();
            resultView.setText("Проверенные поля сохранены локально. Исходный скриншот не сохранялся.");
            extractionReviewPanel.setVisibility(View.GONE);
        } catch (org.json.JSONException error) {
            resultView.setText("Исправьте JSON распознанных полей перед сохранением: " + error.getMessage());
        }
    }

    private void applyExtractedFields() {
        hideKeyboard();
        try {
            JSONObject fields = new JSONObject(extractedFieldsInput.getText().toString());
            List<String> applied = new ArrayList<>();
            List<String> commandLines = new ArrayList<>();
            List<String> crewLines = new ArrayList<>();
            JSONArray commands = fields.optJSONArray("ai_commands");
            if (fields.has("ai_commands") && !fields.isNull("ai_commands") && commands == null) {
                throw new IllegalArgumentException("ai_commands должен быть JSON-массивом.");
            }
            if (commands != null && commands.length() > 0) {
                for (int i = 0; i < commands.length(); i++) {
                    JSONObject command = commands.optJSONObject(i);
                    if (command == null) {
                        throw new IllegalArgumentException("Каждая команда ИИ должна быть JSON-объектом.");
                    }
                    int conditionId = requiredInteger(command, "condition_id");
                    int actionId = requiredInteger(command, "action_id");
                    if (conditionId < 1 || actionId < 1) {
                        throw new IllegalArgumentException("ID условий и действий должны быть положительными.");
                    }
                    commandLines.add(conditionId + " -> " + actionId);
                }
                applied.add("команды ИИ");
            }

            JSONArray crew = fields.optJSONArray("crew_candidates");
            if (fields.has("crew_candidates") && !fields.isNull("crew_candidates") && crew == null) {
                throw new IllegalArgumentException("crew_candidates должен быть JSON-массивом.");
            }
            int unratedCrew = 0;
            if (crew != null) {
                for (int i = 0; i < crew.length(); i++) {
                    JSONObject member = crew.optJSONObject(i);
                    if (member == null) {
                        throw new IllegalArgumentException("Каждый кандидат экипажа должен быть JSON-объектом.");
                    }
                    String name = member.optString("name", "").trim();
                    if (name.isEmpty()) {
                        throw new IllegalArgumentException("У кандидата экипажа должно быть имя.");
                    }
                    if (!member.has("rating") || member.isNull("rating")) {
                        unratedCrew++;
                        continue;
                    }
                    int rating = requiredInteger(member, "rating");
                    CrewCandidate candidate = new CrewCandidate(name, rating);
                    crewLines.add(candidate.getName() + "=" + candidate.getRating());
                }
            }
            if (!crewLines.isEmpty()) {
                applied.add("экипаж");
            }

            Object rawBattleResult = fields.opt("battle_result");
            if (rawBattleResult != null && rawBattleResult != JSONObject.NULL
                    && !(rawBattleResult instanceof String)) {
                throw new IllegalArgumentException("battle_result должен быть строкой.");
            }
            String battleResult = fields.optString("battle_result", "unknown");
            int outcomeSelection = -1;
            if ("win".equalsIgnoreCase(battleResult)) {
                outcomeSelection = 0;
                applied.add("результат боя: победа");
            } else if ("loss".equalsIgnoreCase(battleResult)) {
                outcomeSelection = 1;
                applied.add("результат боя: поражение");
            } else if (!"unknown".equalsIgnoreCase(battleResult)) {
                throw new IllegalArgumentException("battle_result должен быть win, loss или unknown.");
            }

            if (applied.isEmpty() && unratedCrew == 0) {
                resultView.setText("В проверенных данных нет команд, оценённого экипажа или результата боя.");
                return;
            }
            if (!commandLines.isEmpty()) {
                rulesInput.setText(String.join("\n", commandLines));
            }
            if (!crewLines.isEmpty()) {
                crewInput.setText(String.join("\n", crewLines));
            }
            if (outcomeSelection >= 0) {
                outcomeSpinner.setSelection(outcomeSelection);
            }
            String message = applied.isEmpty()
                    ? "Нечего перенести в форму."
                    : "Заполнено: " + String.join(", ", applied) + ".";
            if (unratedCrew > 0) {
                message += " Кандидатов без видимой оценки пропущено: " + unratedCrew
                        + "; укажите их оценки вручную.";
            }
            message += " Данные не сохранены; проверьте форму и сохраните бой отдельно.";
            resultView.setText(message);
        } catch (org.json.JSONException error) {
            resultView.setText("Исправьте JSON распознанных полей перед применением: " + error.getMessage());
        } catch (IllegalArgumentException error) {
            resultView.setText(error.getMessage());
        }
    }

    private static int requiredInteger(JSONObject object, String key) {
        Object value = object.opt(key);
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException(key + " должен быть целым числом.");
        }
        double numericValue = ((Number) value).doubleValue();
        if (numericValue != Math.rint(numericValue)
                || numericValue < Integer.MIN_VALUE
                || numericValue > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " должен быть целым числом.");
        }
        return (int) numericValue;
    }

    private JSONArray getVerifiedImports() throws org.json.JSONException {
        String stored = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .getString("verified_imports", "[]");
        return new JSONArray(stored);
    }

    private void chooseScreenshot() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_IMAGE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_IMAGE || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri imageUri = data.getData();
        new AlertDialog.Builder(this)
                .setTitle("Отправить скриншот в Gemini?")
                .setMessage("Изображение будет передано вашему HTTPS-серверу и сервису Google Gemini для анализа.")
                .setNegativeButton("Отмена", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("Отправить", (dialog, which) -> analyzeScreenshot(imageUri))
                .show();
    }

    private void analyzeScreenshot(Uri imageUri) {
        String endpoint = endpointInput.getText().toString().trim();
        if (!endpoint.startsWith("https://")) {
            resultView.setText("Укажите HTTPS URL сервера анализа. API-ключ нельзя помещать в приложение.");
            return;
        }
        resultView.setText("Анализирую скриншот…");
        executor.execute(() -> {
            try {
                ContentResolver resolver = getContentResolver();
                String mime = resolver.getType(imageUri);
                if (!"image/jpeg".equals(mime) && !"image/png".equals(mime) && !"image/webp".equals(mime)) {
                    throw new IllegalArgumentException("Поддерживаются только JPEG, PNG и WebP.");
                }
                byte[] image = readBounded(resolver.openInputStream(imageUri));
                JSONObject payload = new JSONObject();
                payload.put("mime_type", mime);
                payload.put("image_base64", android.util.Base64.encodeToString(image, android.util.Base64.NO_WRAP));

                HttpsURLConnection connection = (HttpsURLConnection) new URL(endpoint).openConnection();
                connection.setRequestMethod("POST");
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(45_000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] requestBody = payload.toString().getBytes(StandardCharsets.UTF_8);
                try (java.io.OutputStream output = connection.getOutputStream()) {
                    output.write(requestBody);
                }
                int status = connection.getResponseCode();
                InputStream responseStream = status >= 200 && status < 300
                        ? connection.getInputStream()
                        : connection.getErrorStream();
                String response = readText(responseStream);
                connection.disconnect();
                if (status < 200 || status >= 300) {
                    throw new IllegalStateException("Сервер анализа вернул HTTP " + status + ".");
                }
                JSONObject result = new JSONObject(response);
                JSONObject extractedFields = result.optJSONObject("extracted_fields");
                if (extractedFields == null) {
                    throw new IllegalStateException("Ответ Gemini не содержит объекта extracted_fields.");
                }
                String summary = result.optString("summary", "Проверьте распознанные значения.");
                String uncertainties = result.optJSONArray("uncertainties") == null
                        ? "Не указаны"
                        : result.optJSONArray("uncertainties").toString();
                runOnUiThread(() -> {
                    extractionSummaryView.setText(
                            "Сводка: " + summary + "\nНеуверенные значения: " + uncertainties
                    );
                    extractedFieldsInput.setText(extractedFields.toString());
                    extractionReviewPanel.setVisibility(View.VISIBLE);
                    resultView.setText("Проверьте и при необходимости исправьте поля перед сохранением.");
                });
            } catch (Exception error) {
                runOnUiThread(() -> resultView.setText("Не удалось проанализировать изображение: " + error.getMessage()));
            }
        });
    }

    private static byte[] readBounded(InputStream stream) throws Exception {
        return readBounded(stream, MAX_IMAGE_BYTES);
    }

    private static byte[] readBounded(InputStream stream, int maximumBytes) throws Exception {
        if (stream == null) {
            throw new IllegalArgumentException("Не удалось открыть выбранное изображение.");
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

    private static String readText(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_RESPONSE_BYTES) {
                    throw new IllegalArgumentException("Ответ сервера превышает 1 МБ.");
                }
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private JSONArray getHistory() throws org.json.JSONException {
        String stored = getSharedPreferences(PREFERENCES, MODE_PRIVATE).getString("history", "[]");
        return new JSONArray(stored);
    }

    private Map<String, com.blacklotos0.pixelstarships.core.CrewFeedback> getFeedbackByCrew()
            throws org.json.JSONException {
        Map<String, int[]> totals = new HashMap<>();
        JSONArray history = getHistory();
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String playedCrew = item.optString("crew", "");
            if (playedCrew.isEmpty()) {
                continue;
            }
            String key = playedCrewKey(playedCrew);
            int[] values = totals.computeIfAbsent(key, ignored -> new int[3]);
            values[0]++;
            if (item.optBoolean("won")) {
                values[1]++;
            }
            values[2] += Math.max(1, Math.min(5, item.optInt("rating", 3)));
        }
        Map<String, com.blacklotos0.pixelstarships.core.CrewFeedback> feedback = new HashMap<>();
        for (Map.Entry<String, int[]> entry : totals.entrySet()) {
            int[] values = entry.getValue();
            feedback.put(entry.getKey(), new com.blacklotos0.pixelstarships.core.CrewFeedback(
                    values[0],
                    values[1],
                    values[2] / (double) values[0]
            ));
        }
        return feedback;
    }

    private static void validatePlayedCrew(String playedCrew, List<CrewCandidate> candidates) {
        String key = playedCrewKey(playedCrew);
        for (int i = 0; i < candidates.size(); i++) {
            for (int j = i + 1; j < candidates.size(); j++) {
                if (key.equals(BattleSimulator.crewKey(
                        candidates.get(i).getName(),
                        candidates.get(j).getName()
                ))) {
                    return;
                }
            }
        }
        throw new IllegalArgumentException("Указанный экипаж должен совпадать с одной из пар кандидатов.");
    }

    private static String playedCrewKey(String playedCrew) {
        String[] names = playedCrew.split("\\s*\\+\\s*", 2);
        if (names.length != 2 || names[0].trim().isEmpty() || names[1].trim().isEmpty()) {
            throw new IllegalArgumentException("Состав боя укажите как Имя + Имя.");
        }
        return BattleSimulator.crewKey(names[0], names[1]);
    }

    private static List<CrewCandidate> parseCandidates(String input) {
        List<CrewCandidate> candidates = new ArrayList<>();
        for (String line : input.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split("=", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Каждый кандидат должен быть в формате Имя=оценка.");
            }
            try {
                candidates.add(new CrewCandidate(parts[0].trim(), Integer.parseInt(parts[1].trim())));
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Оценка экипажа должна быть целым числом от 0 до 100.");
            }
        }
        return candidates;
    }

    private static int readRating(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value < 0 || value > 100) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Все оценки должны быть целыми числами от 0 до 100.");
        }
    }

    private static int readResearch(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value < 0 || value > 1000) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Уровень исследования должен быть целым числом от 0 до 1000.");
        }
    }

    private EditText addField(LinearLayout page, String label, String value) {
        return addField(page, label, value, false);
    }

    private EditText addField(LinearLayout page, String label, String value, boolean numeric) {
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextSize(14);
        caption.setPadding(0, dp(12), 0, dp(3));
        page.addView(caption);
        EditText field = new EditText(this);
        field.setText(value);
        field.setSingleLine(!label.startsWith("Команды ИИ")
                && !label.startsWith("Кандидаты")
                && !label.startsWith("Распознанные поля"));
        if (numeric) {
            field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        } else if (label.startsWith("Команды ИИ")
                || label.startsWith("Кандидаты")
                || label.startsWith("Распознанные поля")) {
            field.setMinLines(2);
            field.setGravity(android.view.Gravity.TOP);
        } else if (label.startsWith("HTTPS")) {
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        }
        page.addView(field);
        return field;
    }

    private Button addButton(LinearLayout page, String title) {
        Button button = new Button(this);
        button.setText(title);
        page.addView(button);
        return button;
    }

    private void addHeading(LinearLayout page, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextSize(18);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(18), 0, dp(6));
        page.addView(heading);
    }

    private void addText(LinearLayout page, String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setPadding(0, dp(8), 0, dp(8));
        page.addView(view);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused != null) {
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
    }
}
