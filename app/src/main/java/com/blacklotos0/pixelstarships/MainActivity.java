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
        shipBuilderButton.setOnClickListener(view -> openShipBuilder());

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

    private String activeProfile() {
        return getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                .getString("active_profile", "Мой профиль");
    }

    private static String profileKey(String profile, String key) {
        return "profile:" + profile.trim().toLowerCase(Locale.ROOT) + ":" + key;
    }

                        private void openShipBuilder() {
                AlertDialog dialog = new AlertDialog.Builder(this)
                        .setTitle("Мои корабли")
                        .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                        .create();
                ScrollView scroll = new ScrollView(this);
                LinearLayout content = new LinearLayout(this);
                content.setOrientation(LinearLayout.VERTICAL);
                int padding = dp(12);
                content.setPadding(padding, padding, padding, padding);
                scroll.addView(content);

                EditText profile = addField(content, "Локальный профиль пользователя", activeProfile());
                EditText shipName = addField(content, "Название сохранения корабля", "");

                addHeading(content, "Корпус");
                Spinner hullsSpinner = new Spinner(this);
                content.addView(hullsSpinner);
                EditText columns = addField(content, "Ширина сетки (если корпус не выбран)", "10", true);
                EditText rows = addField(content, "Высота сетки (если корпус не выбран)", "8", true);
                TextView hullNote = new TextView(this);
                content.addView(hullNote);

                addHeading(content, "Выбери отсек, затем нажми на пустую клетку");
                Spinner roomsSpinner = new Spinner(this);
                JSONArray catalog = roomCatalogController.readCachedCatalog();
                if (catalog == null) {
                    catalog = roomCatalogController.readAssetCatalog();
                }
                List<JSONObject> roomItems = roomList(catalog);
                List<String> roomLabels = new ArrayList<>();
                for (JSONObject room : roomItems) {
                    roomLabels.add(room.optString("name", "Отсек") + " • " + room.optString("type", "тип не указан"));
                }
                roomsSpinner.setAdapter(new ArrayAdapter<>(
                        this, android.R.layout.simple_spinner_dropdown_item, roomLabels
                ));
                content.addView(roomsSpinner);

                ShipLayoutView grid = new ShipLayoutView(this);
                content.addView(grid, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(340)
                ));
                TextView builderStatus = new TextView(this);
                builderStatus.setText("Схема хранится локально отдельно для выбранного профиля.");
                content.addView(builderStatus);

                Spinner savedShips = new Spinner(this);
                content.addView(savedShips);
                Button loadButton = addButton(content, "Загрузить сохранённый макет");
                Button saveButton = addButton(content, "Сохранить макет в профиль");
                Button deleteButton = addButton(content, "Удалить выбранное сохранение");
                dialog.setView(scroll);
                dialog.show();
                dialog.getWindow().setLayout(
                        (int) (getResources().getDisplayMetrics().widthPixels * 0.96),
                        (int) (getResources().getDisplayMetrics().heightPixels * 0.9)
                );

                JSONArray[] placements = {new JSONArray()};
                List<JSONObject> hullItems = new ArrayList<>();
                List<String> hullLabels = new ArrayList<>();
                hullLabels.add("Свободная сетка (геометрия корпуса неизвестна)");
                JSONObject customHull = new JSONObject();
                try {
                    customHull.put("id", "custom");
                    customHull.put("name", "Свободная сетка");
                    customHull.put("columns", 10);
                    customHull.put("rows", 8);
                    customHull.put("mask", "");
                } catch (JSONException ignored) {
                }
                hullItems.add(customHull);
                JSONArray savedHulls = readShipCatalogCache();
                if (savedHulls != null) {
                    for (int i = 0; i < savedHulls.length(); i++) {
                        JSONObject hull = savedHulls.optJSONObject(i);
                        if (hull == null) {
                            continue;
                        }
                        hullItems.add(hull);
                        hullLabels.add(hull.optString("name", "Корпус")
                                + " • ур. " + hull.optInt("level", 1)
                                + " • ID " + hull.optString("id"));
                    }
                }
                hullsSpinner.setAdapter(new ArrayAdapter<>(
                        this, android.R.layout.simple_spinner_dropdown_item, hullLabels
                ));

                final JSONObject[] selectedHull = {hullItems.get(0)};
                final String[] selectedMask = {""};
                final int[] gridSize = {10, 8};
                Runnable updateGrid = () -> {
                    int hullPosition = hullsSpinner.getSelectedItemPosition();
                    selectedHull[0] = hullPosition >= 0 && hullPosition < hullItems.size()
                            ? hullItems.get(hullPosition) : hullItems.get(0);
                    if (selectedHull[0] != null && !"custom".equals(selectedHull[0].optString("id"))) {
                        gridSize[0] = Math.max(1, selectedHull[0].optInt("columns", 10));
                        gridSize[1] = Math.max(1, selectedHull[0].optInt("rows", 8));
                        String hullMask = selectedHull[0].optString("mask", "");
                        selectedMask[0] = isUsableHullMask(hullMask, gridSize[0], gridSize[1])
                                ? hullMask : "";
                        columns.setText(String.valueOf(gridSize[0]));
                        rows.setText(String.valueOf(gridSize[1]));
                        columns.setEnabled(false);
                        rows.setEnabled(false);
                        hullNote.setText("PixyShip: " + selectedHull[0].optString("name")
                                + ", уровень " + selectedHull[0].optInt("level", 1)
                                + (selectedMask[0].isEmpty()
                                ? ". Достоверная маска корпуса отсутствует — используется сетка без проверки формы."
                                : ". Отсеки вне формы корпуса будут заблокированы."));
                    } else {
                        columns.setEnabled(true);
                        rows.setEnabled(true);
                        gridSize[0] = parseBoundedDimension(columns, 10);
                        gridSize[1] = parseBoundedDimension(rows, 8);
                        selectedMask[0] = "";
                        hullNote.setText("Без доступных данных корпуса используется свободная прямоугольная сетка.");
                    }
                    grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                };
                hullsSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                        updateGrid.run();
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                });
                android.text.TextWatcher customSizeWatcher = new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        if (hullsSpinner.getSelectedItemPosition() == 0) {
                            updateGrid.run();
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                };
                columns.addTextChangedListener(customSizeWatcher);
                rows.addTextChangedListener(customSizeWatcher);
                updateGrid.run();

                grid.setCellListener((column, row) -> {
                    int existingIndex = roomAtCell(placements[0], column, row);
                    if (existingIndex >= 0) {
                        new AlertDialog.Builder(this)
                                .setMessage("Убрать этот отсек из макета?")
                                .setNegativeButton("Оставить", null)
                                .setPositiveButton("Убрать", (alert, which) -> {
                                    JSONArray updated = new JSONArray();
                                    for (int i = 0; i < placements[0].length(); i++) {
                                        if (i != existingIndex) {
                                            updated.put(placements[0].optJSONObject(i));
                                        }
                                    }
                                    placements[0] = updated;
                                    grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                                })
                                .show();
                        return;
                    }
                    int selectedRoomIndex = roomsSpinner.getSelectedItemPosition();
                    if (selectedRoomIndex < 0 || selectedRoomIndex >= roomItems.size()) {
                        builderStatus.setText("Нет каталога отсеков для размещения.");
                        return;
                    }
                    JSONObject design = roomItems.get(selectedRoomIndex);
                    int[] dimensions = roomDimensions(design);
                    if (column + dimensions[0] > gridSize[0] || row + dimensions[1] > gridSize[1]) {
                        builderStatus.setText("Отсек не помещается внутри выбранного корпуса.");
                        return;
                    }
                    if (!placementFitsMask(column, row, dimensions[0], dimensions[1],
                            gridSize[0], selectedMask[0])) {
                        builderStatus.setText("Часть отсека находится вне формы корпуса.");
                        return;
                    }
                    if (placementsOverlap(placements[0], column, row, dimensions[0], dimensions[1])) {
                        builderStatus.setText("Отсеки не должны перекрываться.");
                        return;
                    }
                    JSONObject placement = new JSONObject();
                    try {
                        placement.put("id", design.optString("id"));
                        placement.put("name", design.optString("name", "Отсек"));
                        placement.put("type", design.optString("type", ""));
                        placement.put("x", column);
                        placement.put("y", row);
                        placement.put("width", dimensions[0]);
                        placement.put("height", dimensions[1]);
                        placement.put("color", 0xff41677f | (design.optString("name").hashCode() & 0x001f1f1f));
                        placements[0].put(placement);
                        grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                        builderStatus.setText("Добавлен " + placement.optString("name")
                                + " (" + dimensions[0] + "×" + dimensions[1] + ") в клетку "
                                + column + "," + row + ".");
                    } catch (JSONException error) {
                        builderStatus.setText("Не удалось добавить отсек: " + error.getMessage());
                    }
                });
        grid.setRoomMoveListener((roomIndex, column, row) -> {
            JSONObject room = placements[0].optJSONObject(roomIndex);
            if (room == null) {
                builderStatus.setText("Не удалось переместить отсек: он отсутствует в макете.");
                return;
            }
            int width = Math.max(1, room.optInt("width", 1));
            int height = Math.max(1, room.optInt("height", 1));
            if (column < 0 || row < 0 || column + width > gridSize[0] || row + height > gridSize[1]) {
                builderStatus.setText("Отсек не помещается внутри выбранного корпуса.");
                return;
            }
            if (!placementFitsMask(column, row, width, height, gridSize[0], selectedMask[0])) {
                builderStatus.setText("Часть отсека находится вне формы корпуса.");
                return;
            }
            if (placementsOverlap(placements[0], column, row, width, height, roomIndex)) {
                builderStatus.setText("Перемещение невозможно: отсеки не должны перекрываться.");
                return;
            }
            try {
                room.put("x", column);
                room.put("y", row);
                grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                builderStatus.setText("Отсек «" + room.optString("name")
                        + "» перемещён. Сохраните макет, чтобы закрепить изменение.");
            } catch (JSONException error) {
                builderStatus.setText("Не удалось переместить отсек: " + error.getMessage());
            }
        });

                Runnable updateSavedShips = () -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    JSONArray ships = readSavedShips(profileName);
                    List<String> names = new ArrayList<>();
                    for (int i = 0; i < ships.length(); i++) {
                        names.add(ships.optJSONObject(i).optString("name", "Корабль"));
                    }
                    savedShips.setAdapter(new ArrayAdapter<>(
                            this, android.R.layout.simple_spinner_dropdown_item, names
                    ));
                };
                updateSavedShips.run();
                profile.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        updateSavedShips.run();
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                });
                loadButton.setOnClickListener(view -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    String ship = savedShips.getSelectedItem() == null ? "" : savedShips.getSelectedItem().toString();
                    JSONObject saved = findSavedShip(profileName, ship);
                    if (saved == null) {
                        builderStatus.setText("Сохранение не найдено для этого профиля.");
                        return;
                    }
                    shipName.setText(saved.optString("name"));
                    int hullId = saved.optInt("hull_id", -1);
                    int hullIndex = findHullPosition(hullItems, hullId);
                    hullsSpinner.setSelection(hullIndex);
                    columns.setText(String.valueOf(saved.optInt("columns", 10)));
                    rows.setText(String.valueOf(saved.optInt("rows", 8)));
                    placements[0] = copyArray(saved.optJSONArray("rooms"));
                    gridSize[0] = Math.max(1, saved.optInt("columns", 10));
                    gridSize[1] = Math.max(1, saved.optInt("rows", 8));
                    String savedMask = saved.optString("mask", "");
                    selectedMask[0] = isUsableHullMask(savedMask, gridSize[0], gridSize[1])
                            ? savedMask : "";
                    grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                    builderStatus.setText("Загружен макет из профиля «" + profileName + "».");
                });
                saveButton.setOnClickListener(view -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    String name = shipName.getText().toString().trim();
                    if (name.isEmpty()) {
                        builderStatus.setText("Введите название корабля.");
                        return;
                    }
                    JSONObject hull = selectedHull[0];
                    int hullId = hull == null ? -1 : hull.optInt("id", -1);
                    JSONObject saved = new JSONObject();
                    try {
                        saved.put("name", name);
                        saved.put("hull_id", hullId);
                        saved.put("hull_name", hull == null ? "Свободная сетка" : hull.optString("name"));
                        saved.put("columns", gridSize[0]);
                        saved.put("rows", gridSize[1]);
                        saved.put("mask", selectedMask[0]);
                        saved.put("rooms", placements[0]);
                        saved.put("updated_at", System.currentTimeMillis());
                        JSONArray ships = readSavedShips(profileName);
                        JSONArray updated = new JSONArray();
                        for (int i = 0; i < ships.length(); i++) {
                            JSONObject existing = ships.optJSONObject(i);
                            if (existing != null && !name.equals(existing.optString("name"))) {
                                updated.put(existing);
                            }
                        }
                        updated.put(saved);
                        saveShipsForProfile(profileName, updated);
                        getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                                .edit().putString("active_profile", profileName).apply();
                        updateSavedShips.run();
                        aiEditor.onProfileChanged();
                        builderStatus.setText("Макет «" + name + "» сохранён только в профиле «"
                                + profileName + "» на этом устройстве.");
                    } catch (JSONException error) {
                        builderStatus.setText("Не удалось сохранить корабль: " + error.getMessage());
                    }
                });
                deleteButton.setOnClickListener(view -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    String name = savedShips.getSelectedItem() == null ? "" : savedShips.getSelectedItem().toString();
                    JSONArray ships = readSavedShips(profileName);
                    JSONArray updated = new JSONArray();
                    for (int i = 0; i < ships.length(); i++) {
                        JSONObject existing = ships.optJSONObject(i);
                        if (existing != null && !name.equals(existing.optString("name"))) {
                            updated.put(existing);
                        }
                    }
                    saveShipsForProfile(profileName, updated);
                    updateSavedShips.run();
                    builderStatus.setText("Сохранение удалено из профиля «" + profileName + "».");
                });
                fetchShipCatalog(hullsSpinner, hullItems, hullLabels, builderStatus);
    }

    private void fetchShipCatalog(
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

    private JSONArray readShipCatalogCache() {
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

    private static List<JSONObject> roomList(JSONArray rooms) {
                List<JSONObject> result = new ArrayList<>();
                if (rooms == null) {
                    return result;
                }
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null) {
                        result.add(room);
                    }
                }
                return result;
    }

    private static int[] roomDimensions(JSONObject room) {
                int width = room.optInt("width", 0);
                int height = room.optInt("height", 0);
                if (width > 0 && height > 0) {
                    return new int[]{width, height};
                }
                java.util.regex.Matcher matcher = java.util.regex.Pattern
                        .compile("Размер\\s*=\\s*(\\d+)\\s*[x×]\\s*(\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(room.optString("values", ""));
                if (matcher.find()) {
                    return new int[]{Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))};
                }
                return new int[]{1, 1};
    }

    private static int roomAtCell(JSONArray rooms, int x, int y) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null && x >= room.optInt("x") && x < room.optInt("x") + room.optInt("width", 1)
                            && y >= room.optInt("y") && y < room.optInt("y") + room.optInt("height", 1)) {
                        return i;
                    }
                }
                return -1;
    }

    private static boolean placementsOverlap(JSONArray rooms, int x, int y, int width, int height) {
                return placementsOverlap(rooms, x, y, width, height, -1);
    }

    private static boolean placementsOverlap(
                    JSONArray rooms,
                    int x,
                    int y,
                    int width,
                    int height,
                    int excludedIndex
    ) {
                for (int i = 0; i < rooms.length(); i++) {
                    if (i == excludedIndex) {
                        continue;
                    }
                    JSONObject room = rooms.optJSONObject(i);
                    if (room == null) {
                        continue;
                    }
                    boolean overlaps = x < room.optInt("x") + room.optInt("width", 1)
                            && x + width > room.optInt("x")
                            && y < room.optInt("y") + room.optInt("height", 1)
                            && y + height > room.optInt("y");
                    if (overlaps) {
                        return true;
                    }
                }
                return false;
    }

    private static boolean placementFitsMask(
                    int x,
                    int y,
                    int width,
                    int height,
                    int columns,
                    String mask
    ) {
                if (!mask.isEmpty() && (columns < 1 || mask.length() % columns != 0)) {
                    return false;
                }
                if (mask.isEmpty()) {
                    return true;
                }

                int maskRows = mask.length() / columns;
                for (int dx = 0; dx < width; dx++) {
                    for (int dy = 0; dy < height; dy++) {
                        int column = x + dx;
                        int row = y + dy;
                        if (column >= columns || row >= maskRows || mask.charAt(row * columns + column) != '1') {
                            return false;
                        }
                    }
                }
                return true;
    }

    private static boolean isUsableHullMask(String mask, int columns, int rows) {
        if (mask == null || mask.length() != columns * rows) {
            return false;
        }
        for (int i = 0; i < mask.length(); i++) {
            if (mask.charAt(i) != '0' && mask.charAt(i) != '1') {
                return false;
            }
        }
        return true;
    }

    private static int parseBoundedDimension(EditText input, int fallback) {
                try {
                    int value = Integer.parseInt(input.getText().toString().trim());
                    return Math.max(1, Math.min(30, value));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
    }

    private JSONArray readSavedShips(String profile) {
                String saved = getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                        .getString(profileKey(profile, "ships"), "[]");
                try {
                    return new JSONArray(saved);
                } catch (JSONException error) {
                    return new JSONArray();
                }
    }

    private void saveShipsForProfile(String profile, JSONArray ships) {
                getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                        .edit()
                        .putString(profileKey(profile, "ships"), ships.toString())
                        .apply();
    }

    private JSONObject findSavedShip(String profile, String name) {
                JSONArray ships = readSavedShips(profile);
                for (int i = 0; i < ships.length(); i++) {
                    JSONObject ship = ships.optJSONObject(i);
                    if (ship != null && name.equals(ship.optString("name"))) {
                        return ship;
                    }
                }
                return null;
    }

    private static int findHullPosition(List<JSONObject> hulls, int id) {
                for (int i = 0; i < hulls.size(); i++) {
                    if (hulls.get(i).optInt("id", -1) == id) {
                        return i;
                    }
                }
                return 0;
    }

    private static JSONArray copyArray(JSONArray source) {
                JSONArray copy = new JSONArray();
                if (source != null) {
                    for (int i = 0; i < source.length(); i++) {
                        JSONObject value = source.optJSONObject(i);
                        if (value != null) {
                            copy.put(value);
                        }
                    }
                }
                return copy;
    }

    private static String normalizedProfile(String value) {
                String profile = value == null ? "" : value.trim();
                return profile.isEmpty() ? "Мой профиль" : profile.substring(0, Math.min(60, profile.length()));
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
