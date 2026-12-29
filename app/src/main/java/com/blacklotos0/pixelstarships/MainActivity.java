package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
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

import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;
import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.SimulationResult;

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
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;

public final class MainActivity extends Activity {
    private static final int MAX_ROOM_CATALOG_BYTES = 8 * 1024 * 1024;
    private static final String SHIP_CATALOG_URL = "https://pixyship.com/api/ships";
    private static final String SHIP_CATALOG_CACHE = "ship_catalog.json";
    private static final String PREFERENCES = "companion";
    private static final String PROFILE_PREFERENCES = "user_ship_profiles";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private AiEditorController aiEditor;
    private RoomCatalogController roomCatalogController;
    private ShipBuilderController shipBuilderController;
    private EditText crewInput;
    private EditText playedCrewInput;
    private EditText attackInput;
    private EditText defenseInput;
    private EditText enemyAttackInput;
    private EditText enemyDefenseInput;
    private EditText ratingInput;
    private Spinner outcomeSpinner;
    private TextView resultView;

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
        addText(page, "Каталоги команд доступны офлайн. Выбирайте только пункты списка; коды C/A — индексы локального каталога, не игровые ID. Симулятор приближённый и не является точной копией игры.");

        aiEditor = new AiEditorController(this, message -> {
            if (resultView != null) resultView.setText(message);
        });
        page.addView(aiEditor.createView());
        roomCatalogController = new RoomCatalogController(this, executor);
        shipBuilderController = new ShipBuilderController(this, this, roomCatalogController, () -> aiEditor.onProfileChanged());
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
        roomCatalogButton.setOnClickListener(view -> roomCatalogController.openRoomCatalog());
        Button shipBuilderButton = addButton(page, "Мои корабли — макет и сохранения");
        shipBuilderButton.setOnClickListener(view -> shipBuilderController.openShipBuilder());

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


        resultView = new TextView(this);
        resultView.setTextSize(16);
        resultView.setPadding(0, dp(18), 0, dp(20));
        page.addView(resultView);
        return scrollView;
    }

    private void diagnose() {
        hideKeyboard();
        try {
            List<StrategyAnalyzer.Rule> rules = aiEditor.getRules();
            JSONArray storedHistory = getHistory();
            List<StrategyAnalyzer.BattleRecord> history = new ArrayList<>();
            for (int i = 0; i < storedHistory.length(); i++) {
                JSONObject item = storedHistory.optJSONObject(i);
                if (item != null) history.add(new StrategyAnalyzer.BattleRecord(
                        item.optString("rules"), item.optBoolean("won")));
            }
            StrategyAnalyzer.AnalysisResult result = new StrategyAnalyzer(aiEditor.getCatalog()).analyze(rules, history);
            StringBuilder output = new StringBuilder("Проверка:\n")
                    .append("Команд: ").append(result.getCommandCount())
                    .append(" из каталога (").append(result.getConditionCount()).append(" условий, ")
                    .append(result.getActionCount()).append(" действий).\n")
                    .append("Коды C/A — индексы каталога, не игровые ID. Совместимость команд не доказана.\n");
            for (String finding : result.getFindings()) output.append("• ").append(finding).append('\n');
            output.append("\nДля этих же правил в истории: ").append(result.getWins())
                    .append(" побед, ").append(result.getLosses()).append(" поражений.");
            resultView.setText(output.toString());
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось прочитать локальную историю боёв: " + error.getMessage());
        }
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
                        byte[] bytes = readBounded(connection.getInputStream(), MAX_ROOM_CATALOG_BYTES);
                        JSONArray ships = parseCatalogMap(bytes, "ships");
                        try (java.io.FileOutputStream output = openFileOutput(SHIP_CATALOG_CACHE, MODE_PRIVATE)) {
                            output.write(bytes);
                            output.getFD().sync();
                        }
                        runOnUiThread(() -> {
                            for (int i = 0; i < ships.length(); i++) {
                                JSONObject hull = ships.optJSONObject(i);
                                if (hull != null && !hullItems.contains(hull)) {
                                    hullItems.add(hull);
                                    hullLabels.add(hull.optString("name", "Корпус")
                                            + " • ур. " + hull.optInt("level", 1)
                                            + " • ID " + hull.optString("id"));
                                }
                            }
                            spinner.setAdapter(new ArrayAdapter<>(
                                    this, android.R.layout.simple_spinner_dropdown_item, hullLabels
                            ));
                            status.setText("Список корпусов PixyShip обновлён. Макеты сохраняются локально по профилям.");
                        });
                    } catch (Exception error) {
                        runOnUiThread(() -> status.setText("Корпуса PixyShip недоступны: "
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
                try (InputStream input = openFileInput(SHIP_CATALOG_CACHE)) {
                    return parseCatalogMap(readBounded(input, MAX_ROOM_CATALOG_BYTES), "ships");
                } catch (Exception ignored) {
                    return null;
                }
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
            entry.put("rules", aiEditor.currentScriptKey());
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

    EditText addField(LinearLayout page, String label, String value) {
        return addField(page, label, value, false);
    }

    EditText addField(LinearLayout page, String label, String value, boolean numeric) {
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextSize(14);
        caption.setPadding(0, dp(12), 0, dp(3));
        page.addView(caption);
        EditText field = new EditText(this);
        field.setText(value);
        field.setSingleLine(!label.startsWith("Команды ИИ")
                && !label.startsWith("Кандидаты"));
        if (numeric) {
            field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        } else if (label.startsWith("Команды ИИ")
                || label.startsWith("Кандидаты")) {
            field.setMinLines(2);
            field.setGravity(android.view.Gravity.TOP);
        }
        page.addView(field);
        return field;
    }

    Button addButton(LinearLayout page, String title) {
        Button button = new Button(this);
        button.setText(title);
        page.addView(button);
        return button;
    }

    void addHeading(LinearLayout page, String text) {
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

    int dp(int value) {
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
