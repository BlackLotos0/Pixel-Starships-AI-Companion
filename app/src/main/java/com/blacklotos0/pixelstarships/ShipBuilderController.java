package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.data.ai.RoomIdentity;

import android.app.Activity;
import android.app.AlertDialog;
import android.provider.MediaStore;
import android.net.Uri;
import android.graphics.Bitmap;
import android.content.Intent;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.text.InputType;
import android.view.View;

import com.blacklotos0.pixelstarships.core.RoomDimensions;
import com.blacklotos0.pixelstarships.core.ShipPlacementValidator;
import com.blacklotos0.pixelstarships.core.EnergyBalanceCalculator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

/** Owns the ship layout editor and profile-scoped saved ship operations. */
final class ShipBuilderController {
    private static final String PROFILE_PREFERENCES = "user_ship_profiles";
    private final Activity activity;
    private final MainActivity host;
    private final RoomCatalogController roomCatalog;
    private final PixyShipCatalogRepository pixyShipRepository;
    private final AppPreferencesStore preferences;
    private final Runnable onProfileChanged;
    private volatile JSONObject activeDraftSnapshot;
    private volatile String activeDraftProfile = "";

    ShipBuilderController(Activity activity, MainActivity host, RoomCatalogController roomCatalog,
                          PixyShipCatalogRepository pixyShipRepository, AppPreferencesStore preferences,
                          Runnable onProfileChanged) {
        this.activity = activity; this.host = host; this.roomCatalog = roomCatalog;
        this.pixyShipRepository = pixyShipRepository; this.preferences = preferences;
        this.onProfileChanged = onProfileChanged;
    }

JSONObject currentSnapshot() {
        JSONObject snapshot = activeDraftSnapshot;
        if (snapshot != null && activeProfile().equals(activeDraftProfile)) {
            try { return new JSONObject(snapshot.toString()); }
            catch (JSONException ignored) { return null; }
        }
        String profile = activeProfile();
        String raw = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(profile, "ship_draft"), "");
        if (!raw.isEmpty()) {
            try { return new JSONObject(raw); }
            catch (JSONException ignored) { return null; }
        }
        String selectedShip = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(profile, "active_ship_name"), "");
        if (selectedShip.isEmpty()) return null;
        JSONObject saved = findSavedShip(profile, selectedShip);
        if (saved == null) return null;
        try { return new JSONObject(saved.toString()); }
        catch (JSONException ignored) { return null; }
    }

    List<JSONObject> availableShipSnapshots() {
        List<JSONObject> result = new ArrayList<>();
        JSONObject current = currentSnapshot();
        if (current != null) result.add(current);
        JSONArray saved = readSavedShips(activeProfile());
        for (int i = 0; i < saved.length(); i++) {
            JSONObject ship = saved.optJSONObject(i);
            if (ship == null) continue;
            boolean duplicate = false;
            for (JSONObject existing : result) {
                if (existing.optString("name").equals(ship.optString("name"))) { duplicate = true; break; }
            }
            if (!duplicate) result.add(ship);
        }
        return result;
    }

    void openShipBuilder() {
                AlertDialog dialog = new AlertDialog.Builder(activity)
                        .setTitle("Мои корабли")
                        .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                        .create();
                ScrollView scroll = new ScrollView(activity);
                LinearLayout content = new LinearLayout(activity);
                content.setOrientation(LinearLayout.VERTICAL);
                int padding = host.dp(12);
                content.setPadding(padding, padding, padding, padding);
                scroll.addView(content);

                EditText profile = host.addField(content, "Локальный профиль пользователя", activeProfile());
                EditText shipName = host.addField(content, "Название сохранения корабля", "");

                host.addHeading(content, "Корпус");
                Spinner hullsSpinner = new Spinner(activity);
                content.addView(hullsSpinner);
                EditText columns = host.addField(content, "Ширина сетки (если корпус не выбран)", "10", true);
                EditText rows = host.addField(content, "Высота сетки (если корпус не выбран)", "8", true);
                TextView hullNote = new TextView(activity);
                content.addView(hullNote);

                host.addHeading(content, "Выбери отсек, затем нажми на пустую клетку");
                Spinner roomsSpinner = new Spinner(activity);
                JSONArray catalog = roomCatalog.readCachedCatalog();
                if (catalog == null) {
                    catalog = roomCatalog.readAssetCatalog();
                }
                List<JSONObject> roomItems = roomList(catalog);
                List<String> roomLabels = new ArrayList<>();
                for (JSONObject room : roomItems) {
                    roomLabels.add(room.optString("name", "Отсек") + " • " + room.optString("type", "тип не указан"));
                }
                roomsSpinner.setAdapter(new ArrayAdapter<>(
                        activity, android.R.layout.simple_spinner_dropdown_item, roomLabels
                ));
                content.addView(roomsSpinner);
                EditText roomSearch = new EditText(activity);
                roomSearch.setSingleLine(true);
                roomSearch.setHint("Поиск отсеков по названию или типу");
                content.addView(roomSearch);
                List<JSONObject> filteredRoomItems = new ArrayList<>(roomItems);
                roomSearch.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
                    @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                        String query = value.toString().trim().toLowerCase(java.util.Locale.ROOT);
                        filteredRoomItems.clear();
                        List<String> filteredLabels = new ArrayList<>();
                        for (JSONObject room : roomItems) {
                            String name = room.optString("name", "Отсек");
                            String type = room.optString("type", "тип не указан");
                            String id = room.optString("id", "");
                            String searchable = (name + " " + type + " " + id).toLowerCase(java.util.Locale.ROOT);
                            if (query.isEmpty() || searchable.contains(query)) {
                                filteredRoomItems.add(room);
                                filteredLabels.add(name + " • " + type);
                            }
                        }
                        roomsSpinner.setAdapter(new ArrayAdapter<>(activity,
                                android.R.layout.simple_spinner_dropdown_item, filteredLabels));
                    }
                    @Override public void afterTextChanged(android.text.Editable value) { }
                });


                TextView levelLabel = new TextView(activity);
                levelLabel.setText("Точный уровень отсека (для энергобаланса)");
                content.addView(levelLabel);
                Spinner roomLevelSpinner = new Spinner(activity);
                content.addView(roomLevelSpinner);
                Runnable updateRoomLevels = () -> {
                    int selected = roomsSpinner.getSelectedItemPosition();
                    List<String> levels = new ArrayList<>();
                    levels.add("Уровень не указан");
                    if (selected >= 0 && selected < filteredRoomItems.size()) {
                        for (Integer level : availableRoomLevels(filteredRoomItems.get(selected))) levels.add("Lv" + level);
                    }
                    roomLevelSpinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, levels));
                    roomLevelSpinner.setSelection(0);
                };
                roomsSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) { updateRoomLevels.run(); }
                    @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { updateRoomLevels.run(); }
                });
                updateRoomLevels.run();

                Button inventoryButton=host.addButton(content,"Инвентарь снятых отсеков: 0");
                final String[] selectedInventory={""};
                ShipLayoutView grid = new ShipLayoutView(activity);
                content.addView(grid, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        host.dp(340)
                ));
                TextView builderStatus = new TextView(activity);
                builderStatus.setText("Схема хранится локально отдельно для выбранного профиля.");
                content.addView(builderStatus);
                TextView roomLimitStatus = new TextView(activity);
                content.addView(roomLimitStatus);
                LinearLayout editActions = new LinearLayout(activity);
                editActions.setOrientation(LinearLayout.HORIZONTAL);
                content.addView(editActions);
                Button undoButton = new Button(activity);
                undoButton.setText("Отменить");
                editActions.addView(undoButton, new LinearLayout.LayoutParams(0, -2, 1f));
                Button redoButton = new Button(activity);
                redoButton.setText("Повторить");
                editActions.addView(redoButton, new LinearLayout.LayoutParams(0, -2, 1f));

                Spinner savedShips = new Spinner(activity);
                content.addView(savedShips);
                Button loadButton = host.addButton(content, "Загрузить сохранённый макет");
                Button saveButton = host.addButton(content, "Сохранить макет в профиль");
                Button deleteButton = host.addButton(content, "Удалить выбранное сохранение");
                Button copyButton = host.addButton(content, "Сохранить копию макета под новым именем");
                copyButton.setOnClickListener(view -> {
                    EditText copyName = new EditText(activity);
                    copyName.setSingleLine(true);
                    copyName.setText(shipName.getText().toString().trim() + " — копия");
                    new AlertDialog.Builder(activity).setTitle("Название копии").setView(copyName)
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Сохранить копию", (dialogInterface, which) -> {
                                String name = copyName.getText().toString().trim();
                                if (name.isEmpty()) { builderStatus.setText("Введите название копии."); return; }
                                shipName.setText(name);
                                saveButton.performClick();
                            }).show();
                });
                Button exportImageButton = host.addButton(content, "Экспортировать макет как изображение");
                exportImageButton.setOnClickListener(view -> {
                    if (grid.getWidth() <= 0 || grid.getHeight() <= 0) {
                        builderStatus.setText("Макет ещё не готов к экспорту."); return;
                    }
                    Bitmap bitmap = Bitmap.createBitmap(grid.getWidth(), grid.getHeight(), Bitmap.Config.ARGB_8888);
                    grid.draw(new android.graphics.Canvas(bitmap));
                    String imageUrl = MediaStore.Images.Media.insertImage(activity.getContentResolver(), bitmap,
                            "Pixel Starships layout " + System.currentTimeMillis(), "Макет корабля");
                    bitmap.recycle();
                    if (imageUrl == null) { builderStatus.setText("Не удалось сохранить изображение макета."); return; }
                    Intent share = new Intent(Intent.ACTION_SEND);
                    share.setType("image/*");
                    share.putExtra(Intent.EXTRA_STREAM, Uri.parse(imageUrl));
                    share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    activity.startActivity(Intent.createChooser(share, "Отправить макет"));
                });
                dialog.setView(scroll);
                dialog.show();
                dialog.getWindow().setLayout(
                        (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.96),
                        (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.9)
                );

                JSONArray[] placements = {new JSONArray()};
                JSONArray[] inventory = {new JSONArray()};
                Runnable updateInventory=()->inventoryButton.setText(selectedInventory[0].isEmpty()?"Инвентарь снятых отсеков: "+inventory[0].length():"Отсек из инвентаря выбран — нажмите пустую клетку");
                Runnable clearInventorySelection=()->{selectedInventory[0]="";updateInventory.run();};
                inventoryButton.setOnClickListener(view->{
                    if(inventory[0].length()==0){builderStatus.setText("В инвентаре нет снятых отсеков.");return;}
                    List<String> ids=new ArrayList<>(),labels=new ArrayList<>();
                    for(int j=0;j<inventory[0].length();j++){
                        JSONObject r=inventory[0].optJSONObject(j);if(r==null)continue;
                        ids.add(r.optString("instance_id"));labels.add(r.optString("name")+" Lv"+r.optInt("level")+" • "+r.optInt("width")+"×"+r.optInt("height"));
                    }
                    new AlertDialog.Builder(activity).setTitle("Снятые отсеки")
                        .setItems(labels.toArray(new String[0]),(d,w)->{selectedInventory[0]=ids.get(w);updateInventory.run();builderStatus.setText("Выбран «"+labels.get(w)+"». Нажмите пустую клетку корпуса.");})
                        .setNeutralButton("Выбрать из каталога",(d,w)->clearInventorySelection.run())
                        .setNegativeButton("Закрыть",null).show();
                });
                final String[] layoutId={RoomIdentity.newId()},originName={""},originProfile={""};
                ArrayDeque<String> undoStack = new ArrayDeque<>();
                ArrayDeque<String> redoStack = new ArrayDeque<>();
                Runnable pushUndo = () -> {
                    try{undoStack.addLast(ShipRoomInventory.capture(placements[0],inventory[0]).encode());}
                    catch(JSONException invalid){throw new IllegalStateException("Некорректный снимок инвентаря",invalid);}
                    if (undoStack.size() > 50) undoStack.removeFirst();
                    redoStack.clear();
                };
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
                JSONArray savedHulls = pixyShipRepository.readShipCatalogCache();
                if (savedHulls != null) {
                    for (int i = 0; i < savedHulls.length(); i++) {
                        JSONObject hull = savedHulls.optJSONObject(i);
                        if (hull == null) {
                            continue;
                        }
                        upsertHull(hullItems, hullLabels, hull);
                    }
                }
                hullsSpinner.setAdapter(new ArrayAdapter<>(
                        activity, android.R.layout.simple_spinner_dropdown_item, hullLabels
                ));

                final JSONObject[] selectedHull = {hullItems.get(0)};
                Runnable updateRoomLimitStatus = () -> {
                    int hullLevel = selectedHull[0] == null ? 0 : selectedHull[0].optInt("level", 0);
                    roomLimitStatus.setText(RoomLimitPolicy.summary(placements[0], hullLevel));
                };
                final String[] selectedMask = {""};
                final int[] gridSize = {10, 8};
                final JSONObject[] restoredGeometry = {null};
                final boolean[] applyingSnapshot = {false};
                final boolean[] updatingGrid = {false};
                Runnable saveDraft = () -> {
                    if (applyingSnapshot[0] || updatingGrid[0]) return;
                    try {
                        String draftProfile = normalizedProfile(profile.getText().toString());
                        ShipRoomInventory.ensureUniqueIds(placements[0],inventory[0]);
                        JSONObject draft = new JSONObject();
                        draft.put("layout_id",layoutId[0]).put("origin_saved_name",originName[0]).put("origin_saved_profile",originProfile[0]);
                        draft.put("name", shipName.getText().toString());
                        draft.put("hull_key", selectedHull[0] == null ? "custom" : selectedHull[0].optString("id", "custom"));
                        draft.put("hull_name", selectedHull[0] == null ? "" : selectedHull[0].optString("name"));
                        draft.put("hull_level", selectedHull[0] == null ? 0 : selectedHull[0].optInt("level", 0));
                        draft.put("columns", gridSize[0]);
                        draft.put("rows", gridSize[1]);
                        draft.put("mask", selectedMask[0]);
                        draft.put("rooms", copyArray(placements[0]));
                        draft.put(ShipRoomInventory.KEY,copyArray(inventory[0]));
                        draft.put("updated_at", System.currentTimeMillis());
                        activeDraftSnapshot = new JSONObject(draft.toString());
                        activeDraftProfile = draftProfile;
                        preferences.putString(PROFILE_PREFERENCES,
                                preferences.profileKey(draftProfile, "ship_draft"), draft.toString());
                    } catch (JSONException error) {
                        builderStatus.setText("Не удалось сохранить черновик: " + error.getMessage());
                    }
                };
                JSONObject restoredDraft = null;
                try {
                    String rawDraft = preferences.getString(PROFILE_PREFERENCES,
                            preferences.profileKey(normalizedProfile(profile.getText().toString()), "ship_draft"), "");
                    if (!rawDraft.isEmpty()) restoredDraft = new JSONObject(rawDraft);
                } catch (JSONException error) {
                    builderStatus.setText("Черновик повреждён и не загружен: " + error.getMessage());
                }
                if (restoredDraft != null) {
                    shipName.setText(restoredDraft.optString("name", ""));
                    columns.setText(String.valueOf(restoredDraft.optInt("columns", 10)));
                    rows.setText(String.valueOf(restoredDraft.optInt("rows", 8)));
                    placements[0] = copyArray(restoredDraft.optJSONArray("rooms"));
                    inventory[0]=copyArray(restoredDraft.optJSONArray(ShipRoomInventory.KEY));
                    clearInventorySelection.run();
                    String existingLayout=restoredDraft.optString("layout_id","");
                    if(RoomIdentity.valid(existingLayout))layoutId[0]=existingLayout;
                    originName[0]=restoredDraft.optString("origin_saved_name","");
                    originProfile[0]=restoredDraft.optString("origin_saved_profile","");
                    try{ShipRoomInventory.ensureUniqueIds(placements[0],inventory[0]);}catch(JSONException invalid){builderStatus.setText("Не удалось восстановить идентичность отсеков.");}
                }
                final JSONObject draftToRestore = restoredDraft;
                Button energyBalanceButton = host.addButton(content, "Рассчитать энергобаланс корабля");
                energyBalanceButton.setOnClickListener(view -> showEnergyBalance(placements[0], builderStatus));
                undoButton.setOnClickListener(view -> {
                    if (undoStack.isEmpty()) { builderStatus.setText("Нет действий для отмены."); return; }
                    try {
                        redoStack.addLast(ShipRoomInventory.capture(placements[0],inventory[0]).encode());
                        ShipRoomInventory state=ShipRoomInventory.read(undoStack.removeLast());
                        placements[0]=state.installed;inventory[0]=state.stored;clearInventorySelection.run();
                        grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                        updateRoomLimitStatus.run();saveDraft.run();
                        builderStatus.setText("Последнее изменение отменено.");
                    } catch (JSONException error) { builderStatus.setText("Не удалось отменить: " + error.getMessage()); }
                });
                redoButton.setOnClickListener(view -> {
                    if (redoStack.isEmpty()) { builderStatus.setText("Нет действий для повтора."); return; }
                    try {
                        undoStack.addLast(ShipRoomInventory.capture(placements[0],inventory[0]).encode());
                        ShipRoomInventory state=ShipRoomInventory.read(redoStack.removeLast());
                        placements[0]=state.installed;inventory[0]=state.stored;clearInventorySelection.run();
                        grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                        updateRoomLimitStatus.run();saveDraft.run();
                        builderStatus.setText("Изменение восстановлено.");
                    } catch (JSONException error) { builderStatus.setText("Не удалось повторить: " + error.getMessage()); }
                });
                Runnable updateGrid = () -> {
                    if (applyingSnapshot[0] || updatingGrid[0]) return;
                    updatingGrid[0] = true;
                    try {
                    int hullPosition = hullsSpinner.getSelectedItemPosition();
                    selectedHull[0] = hullPosition >= 0 && hullPosition < hullItems.size()
                            ? hullItems.get(hullPosition) : hullItems.get(0);
                    String key = selectedHull[0].optString("id", "custom");
                    JSONObject savedGeometry = restoredGeometry[0];
                    if (savedGeometry != null && !key.equals(snapshotHullKey(savedGeometry))) {
                        restoredGeometry[0] = null;
                        savedGeometry = null;
                    }
                    if (savedGeometry != null && supportedSize(savedGeometry.optInt("columns", 0), savedGeometry.optInt("rows", 0))) {
                        gridSize[0] = savedGeometry.optInt("columns");
                        gridSize[1] = savedGeometry.optInt("rows");
                        String savedMask = savedGeometry.optString("mask", "");
                        String sourceMask = selectedHull[0].optString("mask", "");
                        selectedMask[0] = isUsableHullMask(savedMask, gridSize[0], gridSize[1]) ? savedMask :
                                (selectedHull[0].optInt("columns", 0) == gridSize[0]
                                        && selectedHull[0].optInt("rows", 0) == gridSize[1]
                                        && isUsableHullMask(sourceMask, gridSize[0], gridSize[1]) ? sourceMask : "");
                        columns.setText(String.valueOf(gridSize[0]));
                        rows.setText(String.valueOf(gridSize[1]));
                        columns.setEnabled("custom".equals(key));
                        rows.setEnabled("custom".equals(key));
                        hullNote.setText("Геометрия сохранённого макета" + (selectedMask[0].isEmpty()
                                ? " — форма неизвестна, свободная сетка."
                                : " — форма известна; ограничения типов отсеков на T2 не проверены."));
                    } else if (!"custom".equals(key) && supportedSize(selectedHull[0].optInt("columns", 0), selectedHull[0].optInt("rows", 0))) {
                        gridSize[0] = selectedHull[0].optInt("columns");
                        gridSize[1] = selectedHull[0].optInt("rows");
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
                                : ". Отсеки вне формы блокируются; ограничения типов отсеков на T2 не проверены."));
                    } else {
                        columns.setEnabled(true);
                        rows.setEnabled(true);
                        gridSize[0] = parseBoundedDimension(columns, 10);
                        gridSize[1] = parseBoundedDimension(rows, 8);
                        selectedMask[0] = "";
                        hullNote.setText("Без доступных данных корпуса используется свободная прямоугольная сетка.");
                    }
                    grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                    updateRoomLimitStatus.run();
                    } finally { updatingGrid[0] = false; }
                    saveDraft.run();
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
                        if (!applyingSnapshot[0] && !updatingGrid[0] && hullsSpinner.getSelectedItemPosition() == 0) {
                            restoredGeometry[0] = null;
                            updateGrid.run();
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                };
                columns.addTextChangedListener(customSizeWatcher);
                rows.addTextChangedListener(customSizeWatcher);
                if (draftToRestore != null) {
                    applyingSnapshot[0] = true;
                    try {
                        restoredGeometry[0] = draftToRestore;
                        int index = restoreHullPosition(hullItems, hullLabels, draftToRestore);
                        ((ArrayAdapter<?>) hullsSpinner.getAdapter()).notifyDataSetChanged();
                        hullsSpinner.setSelection(index);
                    } finally { applyingSnapshot[0] = false; }
                }
                updateGrid.run();
                updateRoomLimitStatus.run();
                shipName.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
                    @Override public void onTextChanged(CharSequence value, int start, int before, int count) { saveDraft.run(); }
                    @Override public void afterTextChanged(android.text.Editable value) { }
                });
                dialog.setOnDismissListener(ignored -> saveDraft.run());

                grid.setCellListener((column, row) -> {
                    int existingIndex = roomAtCell(placements[0], column, row);
                    if (existingIndex >= 0) {
                        JSONObject existingRoom = placements[0].optJSONObject(existingIndex);
                        LinearLayout settings = new LinearLayout(activity);
                        settings.setOrientation(LinearLayout.VERTICAL);
                        settings.setPadding(host.dp(20), host.dp(8), host.dp(20), host.dp(4));
                        EditText power = new EditText(activity); power.setSingleLine(true); power.setInputType(InputType.TYPE_CLASS_NUMBER);
                        power.setHint("Запрошенный Power (пусто = неизвестно)"); power.setText(existingRoom.has("power") ? String.valueOf(existingRoom.optInt("power")) : ""); settings.addView(power);
                        Spinner energyRole=new Spinner(activity);
                        energyRole.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,
                            new String[]{"Мощность из каталога","Измеренное максимальное потребление","Измеренная генерация реактора"}));
                        EditText nominalPower=new EditText(activity);nominalPower.setSingleLine(true);nominalPower.setInputType(InputType.TYPE_CLASS_NUMBER);
                        nominalPower.setHint("Измеренная мощность 0–50, на этом уровне");
                        JSONObject priorEnergy=existingRoom.optJSONObject(RoomEnergyEvidence.KEY);
                        if(priorEnergy!=null){
                            String priorRole=priorEnergy.optString("role","");
                            energyRole.setSelection("consumer".equals(priorRole)?1:"generator".equals(priorRole)?2:0);
                            nominalPower.setText(priorEnergy.optString("power",""));
                        }
                        settings.addView(energyRole);settings.addView(nominalPower);
                        EditText priority = new EditText(activity); priority.setSingleLine(true); priority.setInputType(InputType.TYPE_CLASS_NUMBER);
                        priority.setHint("Priority 1–50 (пусто = неизвестно)"); priority.setText(existingRoom.has("priority") ? String.valueOf(existingRoom.optInt("priority")) : ""); settings.addView(priority);
                        EditText hp = new EditText(activity); hp.setSingleLine(true); hp.setInputType(InputType.TYPE_CLASS_NUMBER);
                        hp.setHint("HP отсека (0 = разрушен, пусто = неизвестно)"); hp.setText(existingRoom.has("hp") ? String.valueOf(existingRoom.optInt("hp")) : ""); settings.addView(hp);
                        EditText maxHp = new EditText(activity); maxHp.setSingleLine(true); maxHp.setInputType(InputType.TYPE_CLASS_NUMBER);
                        maxHp.setHint("Максимальный HP отсека (если известен)"); maxHp.setText(existingRoom.has("max_hp") ? String.valueOf(existingRoom.optInt("max_hp")) : ""); settings.addView(maxHp);
                        EditText reload = new EditText(activity); reload.setSingleLine(true); reload.setInputType(InputType.TYPE_CLASS_NUMBER);
                        reload.setHint("Reload ticks (точное значение) "); reload.setText(existingRoom.has("reload_ticks") ? String.valueOf(existingRoom.optInt("reload_ticks")) : ""); settings.addView(reload);
                        EditText cooling = new EditText(activity); cooling.setSingleLine(true); cooling.setInputType(InputType.TYPE_CLASS_NUMBER);
                        cooling.setHint("Cooling ticks (0 если нет)"); cooling.setText(existingRoom.has("cooldown_ticks") ? String.valueOf(existingRoom.optInt("cooldown_ticks")) : ""); settings.addView(cooling);
                        EditText initialReload = new EditText(activity); initialReload.setSingleLine(true); initialReload.setInputType(InputType.TYPE_CLASS_NUMBER);
                        initialReload.setHint("Остаток reload при старте (0 = готово)"); initialReload.setText(existingRoom.has("initial_reload_ticks") ? String.valueOf(existingRoom.optInt("initial_reload_ticks")) : ""); settings.addView(initialReload);
                        final boolean androidFacility=com.blacklotos0.pixelstarships.core.EnergyManager.androidFacility(existingRoom.optString("name"));
                        EditText androidCapacity=new EditText(activity),androidOccupied=new EditText(activity);
                        Spinner androidRole=new Spinner(activity);
                        if(androidFacility){
                            androidCapacity.setSingleLine(true);androidCapacity.setInputType(InputType.TYPE_CLASS_NUMBER);
                            androidCapacity.setHint("Мест на сторону = ширина отсека");androidCapacity.setEnabled(false);
                            androidCapacity.setText(CrewRoomPlacement.capacity(existingRoom)>0?String.valueOf(CrewRoomPlacement.capacity(existingRoom)):"");settings.addView(androidCapacity);
                            androidOccupied.setSingleLine(true);androidOccupied.setInputType(InputType.TYPE_CLASS_NUMBER);
                            androidOccupied.setHint("Занято мест в Android Room");androidOccupied.setText(existingRoom.has("android_occupied")?String.valueOf(existingRoom.optInt("android_occupied")):"");settings.addView(androidOccupied);
                            androidRole.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,
                                new String[]{"Роль неизвестна","Медик","Ремонтный","Абордажник","Антиабордажник"}));
                            try{androidRole.setSelection(com.blacklotos0.pixelstarships.core.EnergyManager.AndroidRole.valueOf(existingRoom.optString("android_role","UNKNOWN")).ordinal());}catch(Exception ignored){}
                            settings.addView(androidRole);
                        }
                        final boolean shieldFacility=com.blacklotos0.pixelstarships.core.EnergyManager.shieldFacility(existingRoom.optString("name"));
                        EditText shieldRestore=new EditText(activity),shieldContribution=new EditText(activity),shieldThreshold=new EditText(activity);
                        Spinner shieldCapacityType=new Spinner(activity);
                        if(shieldFacility){
                            shieldRestore.setSingleLine(true);shieldRestore.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
                            shieldRestore.setHint("Генерация щита за цикл, HP (0 = не восстанавливает)");
                            shieldRestore.setText(existingRoom.has("shield_restore_per_cycle")?String.valueOf(existingRoom.optDouble("shield_restore_per_cycle")):"");
                            settings.addView(shieldRestore);
                            shieldContribution.setSingleLine(true);shieldContribution.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
                            shieldContribution.setHint("Вклад в максимальный запас щита (0 = только восстановление)");
                            shieldContribution.setText(existingRoom.has("shield_capacity_contribution")?String.valueOf(existingRoom.optDouble("shield_capacity_contribution")):"");settings.addView(shieldContribution);
                            shieldCapacityType.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,
                                new String[]{"Влияние питания на ёмкость неизвестно","Основной/большой: вклад только при питании","Пассивный +1: всегда пока цел"}));
                            if(existingRoom.has("shield_capacity_needs_power"))shieldCapacityType.setSelection(existingRoom.optBoolean("shield_capacity_needs_power")?1:2);
                            settings.addView(shieldCapacityType);
                            shieldThreshold.setSingleLine(true);shieldThreshold.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
                            shieldThreshold.setHint("Порог восстановления общего щита, % (обычно 100)");
                            shieldThreshold.setText(String.valueOf(existingRoom.optDouble("shield_activation_threshold",100.0)));settings.addView(shieldThreshold);
                        }
                        final boolean engineFacility=com.blacklotos0.pixelstarships.core.EnergyManager.engineFacility(existingRoom.optString("name"));
                        EditText engineContribution=new EditText(activity),engineRecovery=new EditText(activity);
                        if(engineFacility){
                            engineContribution.setSingleLine(true);engineContribution.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
                            engineContribution.setHint("Вклад двигателя в максимум уклонения, % (если известен)");
                            engineContribution.setText(existingRoom.has("engine_evasion_pct")?String.valueOf(existingRoom.optDouble("engine_evasion_pct")):"");settings.addView(engineContribution);
                            engineRecovery.setSingleLine(true);engineRecovery.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
                            engineRecovery.setHint("Восстановление уклонения за цикл, процентные пункты");
                            engineRecovery.setText(existingRoom.has("engine_recovery_pct")?String.valueOf(existingRoom.optDouble("engine_recovery_pct")):"");settings.addView(engineRecovery);
                        }
                        EditText repairStats=new EditText(activity);repairStats.setSingleLine(true);
                        repairStats.setHint("Repair своих членов экипажа в отсеке (через ;)");
                        JSONArray prevStats=existingRoom.optJSONArray("repair_stats");StringBuilder prev=new StringBuilder();
                        if(prevStats!=null)for(int ri=0;ri<prevStats.length();ri++){if(ri>0)prev.append(";");prev.append(prevStats.optDouble(ri));}
                        repairStats.setText(prev.toString());settings.addView(repairStats);
                        final JSONArray[] selectedCrew={existingRoom.optJSONArray(CrewRoomPlacement.KEY)};
                        Button chooseCrew=new Button(activity);
                        Runnable updateCrewLabel=()->{
                            boolean assigned=selectedCrew[0]!=null;
                            chooseCrew.setText(assigned?"Назначенный экипаж: "+selectedCrew[0].length()+"/"+CrewRoomPlacement.capacity(existingRoom)+" — изменить":"Выбрать индивидуальный экипаж");
                            repairStats.setEnabled(!assigned);
                        };
                        updateCrewLabel.run();settings.addView(chooseCrew);
                        chooseCrew.setOnClickListener(view->{
                            try{
                                com.blacklotos0.pixelstarships.data.ai.CrewAiStore roster=new com.blacklotos0.pixelstarships.data.ai.CrewAiStore(new com.blacklotos0.pixelstarships.data.ai.CrewAiStore.Backend(){
                                    public String read(String p){return preferences.getString(PROFILE_PREFERENCES,preferences.profileKey(p,"individual_crew_ai"),"");}
                                    public void write(String p,String document){throw new UnsupportedOperationException();}
                                });
                                List<com.blacklotos0.pixelstarships.data.ai.CrewAiStore.Member> candidates=new ArrayList<>();
                                java.util.Set<String> occupied=CrewRoomPlacement.occupiedElsewhere(placements[0],existingIndex);
                                for(com.blacklotos0.pixelstarships.data.ai.CrewAiStore.Member member:roster.list(activeProfile()))
                                    if(!occupied.contains(member.instanceId))candidates.add(member);
                                if(candidates.isEmpty()){new AlertDialog.Builder(activity).setMessage("Нет свободных экземпляров. Добавьте экипаж в каталоге или освободите его в другом отсеке.").setNegativeButton("Закрыть",null).setNeutralButton("Ручной Repair",(d,w)->{selectedCrew[0]=null;updateCrewLabel.run();}).setPositiveButton("Очистить назначение",(d,w)->{selectedCrew[0]=new JSONArray();updateCrewLabel.run();}).show();return;}
                                java.util.Set<String> oldIds=new java.util.HashSet<>();
                                if(selectedCrew[0]!=null)for(int q=0;q<selectedCrew[0].length();q++){JSONObject m=selectedCrew[0].optJSONObject(q);if(m!=null)oldIds.add(m.optString("instance_id"));}
                                String[] labels=new String[candidates.size()];boolean[] chosen=new boolean[candidates.size()];
                                for(int q=0;q<candidates.size();q++){com.blacklotos0.pixelstarships.data.ai.CrewAiStore.Member m=candidates.get(q);labels[q]=m.alias+" • Repair "+(m.repairStat==null?"?":m.repairStat);chosen[q]=oldIds.contains(m.instanceId);}
                                new AlertDialog.Builder(activity).setTitle("Экипаж в отсеке на старте")
                                    .setMultiChoiceItems(labels,chosen,(d,w,c)->chosen[w]=c)
                                    .setNegativeButton("Отмена",null).setNeutralButton("Ручной Repair",(d,w)->{selectedCrew[0]=null;updateCrewLabel.run();})
                                    .setPositiveButton("Применить",(d,w)->{
                                        try{JSONArray output=new JSONArray();for(int q=0;q<chosen.length;q++)if(chosen[q])output.put(CrewRoomPlacement.snapshot(candidates.get(q)));
                                            CrewRoomPlacement.validateCapacity(existingRoom,output.length(),0);selectedCrew[0]=output;updateCrewLabel.run();}
                                        catch(Exception error){builderStatus.setText("Экипаж не изменён: "+error.getMessage());}
                                    }).show();
                            }catch(Exception error){builderStatus.setText("Не удалось открыть экипаж: "+error.getMessage());}
                        });
                        EditText crewReloadStat=new EditText(activity);crewReloadStat.setSingleLine(true);crewReloadStat.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
                        crewReloadStat.setHint("Суммарный Weapon/Science/Pilot/Engineering стоящего экипажа (если известен)");
                        crewReloadStat.setText(existingRoom.has("crew_reload_stat_sum")?existingRoom.optString("crew_reload_stat_sum"):"");settings.addView(crewReloadStat);
                        EditText repairCoef=new EditText(activity);repairCoef.setSingleLine(true);repairCoef.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
                        repairCoef.setHint("HP/тик на 1 Repair (если измерено)");
                        repairCoef.setText(existingRoom.has("repair_hp_per_tick_per_stat")?String.valueOf(existingRoom.optDouble("repair_hp_per_tick_per_stat")):"");settings.addView(repairCoef);
                        EditText apDamage = new EditText(activity); apDamage.setSingleLine(true); apDamage.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                        apDamage.setHint("AP Damage (armor bypass)"); apDamage.setText(existingRoom.has("ap_damage") ? String.valueOf(existingRoom.optDouble("ap_damage")) : ""); settings.addView(apDamage);
                        EditText shieldDamage = new EditText(activity); shieldDamage.setSingleLine(true); shieldDamage.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                        shieldDamage.setHint("Shield Damage (если известен)"); shieldDamage.setText(existingRoom.has("shield_damage") ? String.valueOf(existingRoom.optDouble("shield_damage")) : ""); settings.addView(shieldDamage);
                        Spinner bypassShield = new Spinner(activity);
                        ArrayAdapter<String> bypassAdapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, new String[]{"Обычное попадание: щит блокирует", "Игнорирует щит"});
                        bypassAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); bypassShield.setAdapter(bypassAdapter);
                        bypassShield.setSelection(existingRoom.optBoolean("bypass_shield",false)?1:0); settings.addView(bypassShield);
                        EditText hullDamage = new EditText(activity); hullDamage.setSingleLine(true); hullDamage.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                        hullDamage.setHint("Direct Hull Damage (только подтверждённое значение)"); hullDamage.setText(existingRoom.has("hull_damage") ? String.valueOf(existingRoom.optDouble("hull_damage")) : ""); settings.addView(hullDamage);
                        EditText damage = new EditText(activity); damage.setSingleLine(true); damage.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                        damage.setHint("Урон оружия (только подтверждённое значение)"); damage.setText(existingRoom.has("weapon_damage") ? String.valueOf(existingRoom.optDouble("weapon_damage")) : ""); settings.addView(damage);
                        EditText travel = new EditText(activity); travel.setSingleLine(true); travel.setInputType(InputType.TYPE_CLASS_NUMBER);
                        travel.setHint("Время полёта снаряда, ticks (пусто = неизвестно)"); travel.setText(existingRoom.has("projectile_travel_ticks") ? String.valueOf(existingRoom.optInt("projectile_travel_ticks")) : ""); settings.addView(travel);
                        EditText hitChance = new EditText(activity); hitChance.setSingleLine(true); hitChance.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                        hitChance.setHint("Вероятность попадания 0–1 (пусто = неизвестно)"); hitChance.setText(existingRoom.has("hit_chance") ? String.valueOf(existingRoom.optDouble("hit_chance")) : ""); settings.addView(hitChance);
                        Spinner target = new Spinner(activity); List<String> targetLabels = new ArrayList<>(); List<String> targetIds = new ArrayList<>();
                        targetLabels.add("Цель не выбрана"); targetIds.add(""); int targetSelection = 0;
                        for (int ri = 0; ri < placements[0].length(); ri++) {
                            JSONObject candidate = placements[0].optJSONObject(ri); if (candidate == null || ri == existingIndex) continue;
                            String targetId = candidate.optString("id", candidate.optString("name")) + "@" + candidate.optInt("x", 0) + "," + candidate.optInt("y", 0);
                            targetIds.add(targetId); targetLabels.add(candidate.optString("name", "Отсек") + " @" + candidate.optInt("x", 0) + "," + candidate.optInt("y", 0));
                            if (targetId.equals(existingRoom.optString("target_room_id"))) targetSelection = targetIds.size() - 1;
                        }
                        target.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, targetLabels));
                        target.setSelection(targetSelection); settings.addView(target);
                        android.widget.ScrollView parameterScroll=new android.widget.ScrollView(activity);parameterScroll.addView(settings);
                        new AlertDialog.Builder(activity).setTitle("Боевые параметры: " + existingRoom.optString("name"))
                                .setView(parameterScroll)
                                .setNegativeButton("Отмена", null)
                                .setNeutralButton("Убрать отсек", (alert, which) -> {
                                    try{ShipRoomInventory state=ShipRoomInventory.remove(placements[0],inventory[0],existingIndex);
                                        pushUndo.run();placements[0]=state.installed;inventory[0]=state.stored;clearInventorySelection.run();
                                        grid.setLayout(gridSize[0],gridSize[1],selectedMask[0],placements[0]);updateRoomLimitStatus.run();saveDraft.run();
                                        builderStatus.setText("Отсек сохранён в инвентаре со своими параметрами.");
                                    }catch(Exception invalid){builderStatus.setText("Не удалось убрать отсек: "+invalid.getMessage());}
                                })
                                .setPositiveButton("Сохранить параметры", (alert, which) -> {
                                    try {
                                        String powerValue = power.getText().toString().trim(), priorityValue = priority.getText().toString().trim();
                                        String hpValue = hp.getText().toString().trim(), maxHpValue = maxHp.getText().toString().trim();
                                        String damageValue = damage.getText().toString().trim();
                                        String hullDamageValue = hullDamage.getText().toString().trim();
                                        String shieldDamageValue = shieldDamage.getText().toString().trim();
                                        String apDamageValue = apDamage.getText().toString().trim();
                                        String travelValue = travel.getText().toString().trim(), hitValue = hitChance.getText().toString().trim();
                                        String reloadValue = reload.getText().toString().trim(), coolingValue = cooling.getText().toString().trim();
                                        String initialReloadValue = initialReload.getText().toString().trim();
                                        int energySelection=energyRole.getSelectedItemPosition();
                                        String manualRole=energySelection==1?"consumer":energySelection==2?"generator":"";
                                        JSONObject manualEnergy=energySelection==0?null:RoomEnergyEvidence.create(existingRoom,manualRole,nominalPower.getText().toString().trim());
                                        if (!powerValue.isEmpty() && (Integer.parseInt(powerValue) < 0 || Integer.parseInt(powerValue) > RoomEnergyEvidence.MAX_INPUT)) throw new IllegalArgumentException("Power должен быть от 0 до 50.");
                                        if(manualEnergy!=null&&"consumer".equals(manualRole)&&!powerValue.isEmpty()&&Integer.parseInt(powerValue)>manualEnergy.getInt("power"))throw new IllegalArgumentException("Запрошенная мощность больше измеренного максимума.");
                                        if (!priorityValue.isEmpty() && (Integer.parseInt(priorityValue) < 1 || Integer.parseInt(priorityValue) > 50)) throw new IllegalArgumentException("Priority должен быть от 1 до 50.");
                                        if (!hpValue.isEmpty() && Integer.parseInt(hpValue) < 0) throw new IllegalArgumentException("HP не может быть отрицательным.");
                                        if (!maxHpValue.isEmpty() && Integer.parseInt(maxHpValue) <= 0) throw new IllegalArgumentException("Max HP должен быть положительным.");
                                        if (!hpValue.isEmpty() && !maxHpValue.isEmpty() && Integer.parseInt(hpValue) > Integer.parseInt(maxHpValue)) throw new IllegalArgumentException("Current HP не может превышать Max HP.");
                                        if (!damageValue.isEmpty() && Double.parseDouble(damageValue.replace(',', '.')) < 0) throw new IllegalArgumentException("Урон не может быть отрицательным.");
                                        if (!hullDamageValue.isEmpty() && Double.parseDouble(hullDamageValue.replace(',', '.')) < 0) throw new IllegalArgumentException("Hull Damage не может быть отрицательным.");
                                        if (!shieldDamageValue.isEmpty() && Double.parseDouble(shieldDamageValue.replace(',', '.')) < 0) throw new IllegalArgumentException("Shield Damage не может быть отрицательным.");
                                        if (!apDamageValue.isEmpty() && Double.parseDouble(apDamageValue.replace(',', '.')) < 0) throw new IllegalArgumentException("AP Damage не может быть отрицательным.");
                                        if (!reloadValue.isEmpty() && Integer.parseInt(reloadValue) <= 0) throw new IllegalArgumentException("Reload ticks должен быть положительным.");
                                        if (!coolingValue.isEmpty() && Integer.parseInt(coolingValue) < 0) throw new IllegalArgumentException("Cooling ticks не может быть отрицательным.");
                                        if (!initialReloadValue.isEmpty() && (reloadValue.isEmpty() || Integer.parseInt(initialReloadValue) < 0 || Integer.parseInt(initialReloadValue) > Integer.parseInt(reloadValue))) throw new IllegalArgumentException("Initial reload должен быть от 0 до Reload ticks.");
                                        String capacityValue=androidCapacity.getText().toString().trim(),occupiedValue=androidOccupied.getText().toString().trim();
                                        if(androidFacility&&!occupiedValue.isEmpty()){
                                            if(capacityValue.isEmpty()||occupiedValue.isEmpty()||reloadValue.isEmpty()||initialReloadValue.isEmpty())
                                                throw new IllegalArgumentException("Для симуляции андроидов задайте вместимость, занятые места, Reload и остаток Reload.");
                                            new com.blacklotos0.pixelstarships.core.BattleShipModel.AndroidConfig(Integer.parseInt(capacityValue),Integer.parseInt(occupiedValue),
                                                Integer.parseInt(reloadValue),Integer.parseInt(initialReloadValue));
                                        }
                                        String restoreValue=shieldRestore.getText().toString().trim(),contributionValue=shieldContribution.getText().toString().trim();
                                        int shieldKind=shieldCapacityType.getSelectedItemPosition();
                                        Double shieldRestoreValue=restoreValue.isEmpty()?null:Double.parseDouble(restoreValue.replace(',','.'));
                                        Double shieldContributionValue=contributionValue.isEmpty()?null:Double.parseDouble(contributionValue.replace(',','.'));
                                        Boolean shieldNeedsPower=null;
                                        double shieldThresholdValue=shieldThreshold.getText().toString().trim().isEmpty()?100:Double.parseDouble(shieldThreshold.getText().toString().trim().replace(',','.'));
                                        if(shieldFacility&&(!Double.isFinite(shieldThresholdValue)||shieldThresholdValue<0||shieldThresholdValue>100))
                                            throw new IllegalArgumentException("Порог щита должен быть от 0 до 100.");
                                        if(shieldFacility&&shieldKind==1)shieldNeedsPower=true;
                                        if(shieldFacility&&shieldKind==2){shieldNeedsPower=false;shieldContributionValue=1.0;shieldRestoreValue=0.0;}
                                        if(shieldFacility&&(shieldRestoreValue!=null||shieldContributionValue!=null)){
                                            boolean regen=shieldRestoreValue!=null&&shieldRestoreValue>0;
                                            if(regen&&(reloadValue.isEmpty()||initialReloadValue.isEmpty()))throw new IllegalArgumentException("Для восстановления щита задайте Reload и остаток Reload.");
                                            new com.blacklotos0.pixelstarships.core.BattleShipModel.ShieldConfig(shieldRestoreValue,
                                                regen?Integer.parseInt(reloadValue):0,regen?Integer.parseInt(initialReloadValue):0,shieldContributionValue,shieldNeedsPower,shieldThresholdValue);
                                        }
                                        String engineContributionText=engineContribution.getText().toString().trim(),engineRecoveryText=engineRecovery.getText().toString().trim();
                                        Double engineContributionValue=engineContributionText.isEmpty()?null:Double.parseDouble(engineContributionText.replace(',','.'));
                                        Double engineRecoveryValue=engineRecoveryText.isEmpty()?null:Double.parseDouble(engineRecoveryText.replace(',','.'));
                                        if(engineFacility&&(engineContributionValue!=null||engineRecoveryValue!=null)){
                                            boolean regen=engineRecoveryValue!=null&&engineRecoveryValue>0;
                                            if(regen&&(reloadValue.isEmpty()||initialReloadValue.isEmpty()))throw new IllegalArgumentException("Для восстановления уклонения задайте Reload и остаток Reload.");
                                            new com.blacklotos0.pixelstarships.core.BattleShipModel.EngineConfig(engineContributionValue==null?null:engineContributionValue/100,
                                                engineRecoveryValue==null?null:engineRecoveryValue/100,regen?Integer.parseInt(reloadValue):0,regen?Integer.parseInt(initialReloadValue):0);
                                        }
                                        String repairText=repairStats.getText().toString().trim(),coefText=repairCoef.getText().toString().trim();
                                        JSONArray statsJson=null;Double coef=null;
                                        String bonusText=crewReloadStat.getText().toString().trim().replace(',','.');
                                        Double bonusStat=bonusText.isEmpty()?null:Double.parseDouble(bonusText);
                                        if(bonusStat!=null)com.blacklotos0.pixelstarships.core.EnergyManager.crewReloadMultiplier(bonusStat);
                                        if(selectedCrew[0]!=null){
                                            CrewRoomPlacement.validateCapacity(existingRoom,selectedCrew[0].length(),0);
                                            if(selectedCrew[0].length()==0&&bonusStat!=null&&bonusStat>0)throw new IllegalArgumentException("Положительный бонус требует присутствующего экипажа.");
                                            if(androidFacility&&!occupiedValue.isEmpty()&&selectedCrew[0].length()>Integer.parseInt(occupiedValue))throw new IllegalArgumentException("Занятые места должны включать назначенный экипаж.");
                                            if(!coefText.isEmpty())coef=Double.parseDouble(coefText.replace(',','.'));
                                            if(coef!=null&&(!Double.isFinite(coef)||coef<0))throw new IllegalArgumentException("Коэффициент ремонта должен быть неотрицательным числом.");
                                        }else if(!coefText.isEmpty()&&repairText.isEmpty())throw new IllegalArgumentException("Сначала задайте показатели Repair присутствующего экипажа.");
                                        if(selectedCrew[0]==null&&!repairText.isEmpty()){
                                            String[] items=repairText.split(";",-1);CrewRoomPlacement.validateCapacity(existingRoom,items.length,0);double[] stats=new double[items.length];statsJson=new JSONArray();
                                            for(int j=0;j<items.length;j++){stats[j]=Double.parseDouble(items[j].trim().replace(',','.'));statsJson.put(stats[j]);}
                                            coef=coefText.isEmpty()?null:Double.parseDouble(coefText.replace(',','.'));
                                            new com.blacklotos0.pixelstarships.core.BattleShipModel.RepairConfig(stats,coef);
                                        }
                                        if (!travelValue.isEmpty() && Integer.parseInt(travelValue) < 0) throw new IllegalArgumentException("Время полёта не может быть отрицательным.");
                                        if (!hitValue.isEmpty() && (Double.parseDouble(hitValue.replace(',', '.')) < 0 || Double.parseDouble(hitValue.replace(',', '.')) > 1)) throw new IllegalArgumentException("Вероятность попадания должна быть от 0 до 1.");
                                        pushUndo.run();
                                        if (powerValue.isEmpty()) existingRoom.remove("power"); else existingRoom.put("power", Integer.parseInt(powerValue));
                                        if(manualEnergy==null)existingRoom.remove(RoomEnergyEvidence.KEY);else existingRoom.put(RoomEnergyEvidence.KEY,manualEnergy);
                                        if (priorityValue.isEmpty()) existingRoom.remove("priority"); else existingRoom.put("priority", Integer.parseInt(priorityValue));
                                        if (hpValue.isEmpty()) existingRoom.remove("hp"); else existingRoom.put("hp", Integer.parseInt(hpValue));
                                        if (maxHpValue.isEmpty()) existingRoom.remove("max_hp"); else existingRoom.put("max_hp", Integer.parseInt(maxHpValue));
                                        if (damageValue.isEmpty()) existingRoom.remove("weapon_damage"); else existingRoom.put("weapon_damage", Double.parseDouble(damageValue.replace(',', '.')));
                                        if (hullDamageValue.isEmpty()) existingRoom.remove("hull_damage"); else existingRoom.put("hull_damage", Double.parseDouble(hullDamageValue.replace(',', '.')));
                                        if (shieldDamageValue.isEmpty()) existingRoom.remove("shield_damage"); else existingRoom.put("shield_damage", Double.parseDouble(shieldDamageValue.replace(',', '.')));
                                        if (apDamageValue.isEmpty()) existingRoom.remove("ap_damage"); else existingRoom.put("ap_damage", Double.parseDouble(apDamageValue.replace(',', '.')));
                                        existingRoom.put("bypass_shield", bypassShield.getSelectedItemPosition() == 1);
                                        if (reloadValue.isEmpty()) existingRoom.remove("reload_ticks"); else existingRoom.put("reload_ticks", Integer.parseInt(reloadValue));
                                        if (coolingValue.isEmpty()) existingRoom.remove("cooldown_ticks"); else existingRoom.put("cooldown_ticks", Integer.parseInt(coolingValue));
                                        if (initialReloadValue.isEmpty()) existingRoom.remove("initial_reload_ticks"); else existingRoom.put("initial_reload_ticks", Integer.parseInt(initialReloadValue));
                                        if(androidFacility){
                                            if(capacityValue.isEmpty())existingRoom.remove("android_capacity");else existingRoom.put("android_capacity",Integer.parseInt(capacityValue));
                                            if(occupiedValue.isEmpty())existingRoom.remove("android_occupied");else existingRoom.put("android_occupied",Integer.parseInt(occupiedValue));
                                            existingRoom.put("android_role",com.blacklotos0.pixelstarships.core.EnergyManager.AndroidRole.values()[Math.max(0,androidRole.getSelectedItemPosition())].name());
                                        }
                                        if(shieldFacility){
                                            if(shieldRestoreValue==null)existingRoom.remove("shield_restore_per_cycle");else existingRoom.put("shield_restore_per_cycle",shieldRestoreValue);
                                            if(shieldContributionValue==null)existingRoom.remove("shield_capacity_contribution");else existingRoom.put("shield_capacity_contribution",shieldContributionValue);
                                            if(shieldNeedsPower==null)existingRoom.remove("shield_capacity_needs_power");else existingRoom.put("shield_capacity_needs_power",shieldNeedsPower);
                                            existingRoom.put("shield_activation_threshold",shieldThresholdValue);
                                        }
                                        if(engineFacility){
                                            if(engineContributionValue==null)existingRoom.remove("engine_evasion_pct");else existingRoom.put("engine_evasion_pct",engineContributionValue);
                                            if(engineRecoveryValue==null)existingRoom.remove("engine_recovery_pct");else existingRoom.put("engine_recovery_pct",engineRecoveryValue);
                                        }
                                        if(selectedCrew[0]==null)existingRoom.remove(CrewRoomPlacement.KEY);else existingRoom.put(CrewRoomPlacement.KEY,selectedCrew[0]);
                                        if(statsJson==null)existingRoom.remove("repair_stats");else existingRoom.put("repair_stats",statsJson);
                                        if(bonusStat==null)existingRoom.remove("crew_reload_stat_sum");else existingRoom.put("crew_reload_stat_sum",bonusStat);
                                        if(coef==null)existingRoom.remove("repair_hp_per_tick_per_stat");else existingRoom.put("repair_hp_per_tick_per_stat",coef);
                                        if (travelValue.isEmpty()) existingRoom.remove("projectile_travel_ticks"); else existingRoom.put("projectile_travel_ticks", Integer.parseInt(travelValue));
                                        if (hitValue.isEmpty()) existingRoom.remove("hit_chance"); else existingRoom.put("hit_chance", Double.parseDouble(hitValue.replace(',', '.')));
                                        String targetId = targetIds.get(target.getSelectedItemPosition());
                                        if (targetId.isEmpty()) existingRoom.remove("target_room_id"); else existingRoom.put("target_room_id", targetId);
                                        saveDraft.run(); builderStatus.setText("Боевые параметры сохранены. Пустые значения остаются неизвестными для симулятора.");
                                    } catch (Exception error) { builderStatus.setText("Параметры не сохранены: " + error.getMessage()); }
                                }).show();
                        return;
                    }
                    if(!selectedInventory[0].isEmpty()){
                        try{
                            ShipRoomInventory state=ShipRoomInventory.place(placements[0],inventory[0],selectedInventory[0],column,row,
                                selectedHull[0]==null?0:selectedHull[0].optInt("level",0),gridSize[0],gridSize[1],selectedMask[0]);
                            pushUndo.run();placements[0]=state.installed;inventory[0]=state.stored;clearInventorySelection.run();
                            grid.setLayout(gridSize[0],gridSize[1],selectedMask[0],placements[0]);updateRoomLimitStatus.run();saveDraft.run();
                            builderStatus.setText("Отсек установлен из инвентаря с прежними параметрами и ИИ.");
                        }catch(Exception invalid){builderStatus.setText("Не удалось установить: "+invalid.getMessage());}
                        return;
                    }
                    int selectedRoomIndex = roomsSpinner.getSelectedItemPosition();
                    if (selectedRoomIndex < 0 || selectedRoomIndex >= filteredRoomItems.size()) {
                        builderStatus.setText("Нет каталога отсеков для размещения.");
                        return;
                    }
                    JSONObject design = filteredRoomItems.get(selectedRoomIndex);
                    int activeHullLevel = selectedHull[0] == null ? 0 : selectedHull[0].optInt("level", 0);
                    String roomLimitError = RoomLimitPolicy.violation(placements[0], activeHullLevel,
                            design.optString("name", ""));
                    if (roomLimitError != null) {
                        builderStatus.setText(roomLimitError);
                        return;
                    }
                    int[] dimensions = roomDimensions(design);
                    if (dimensions[0] <= 0 || dimensions[1] <= 0) {
                        builderStatus.setText("Размер этого отсека неизвестен в проверенном каталоге. Размещение заблокировано.");
                        return;
                    }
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
                        placement.put("instance_id",RoomIdentity.newId());
                        placement.put("name", design.optString("name", "Отсек"));
                        placement.put("type", design.optString("type", ""));
                        int selectedLevel = parseLevelSelection(roomLevelSpinner.getSelectedItem());
                        if (selectedLevel > 0) placement.put("level", selectedLevel);
                        placement.put("x", column);
                        placement.put("y", row);
                        placement.put("width", dimensions[0]);
                        placement.put("height", dimensions[1]);
                        placement.put("color", 0xff41677f | (design.optString("name").hashCode() & 0x001f1f1f));
                        pushUndo.run();
                        placements[0].put(placement);
                        grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                        updateRoomLimitStatus.run();
                        saveDraft.run();
                        builderStatus.setText("Добавлен " + placement.optString("name")
                                + " (" + dimensions[0] + "×" + dimensions[1] + ") в клетку "
                                + column + "," + row + "."
                                + (hasUnknownPlacementFootprint(placements[0])
                                ? " В макете есть старые отсеки с неизвестным размером: проверка пересечений для них ограничена их сохранённой клеткой. Проверьте расположение вручную."
                                : ""));
                    } catch (JSONException error) {
                        builderStatus.setText("Не удалось добавить отсек: " + error.getMessage());
                    }
                });
        grid.setRoomMoveListener((roomIndex, column, row, returnToInventory) -> {
            JSONObject room = placements[0].optJSONObject(roomIndex);
            if (room == null) {
                builderStatus.setText("Не удалось переместить отсек: он отсутствует в макете.");
                return;
            }
            if(returnToInventory){
                try{
                    ShipRoomInventory state=ShipRoomInventory.remove(placements[0],inventory[0],roomIndex);
                    pushUndo.run();placements[0]=state.installed;inventory[0]=state.stored;clearInventorySelection.run();
                    grid.setLayout(gridSize[0],gridSize[1],selectedMask[0],placements[0]);
                    updateRoomLimitStatus.run();saveDraft.run();
                    builderStatus.setText("Отсек «"+room.optString("name")+"» возвращён в инвентарь с параметрами и ИИ.");
                }catch(Exception invalid){builderStatus.setText("Не удалось вернуть отсек: "+invalid.getMessage());}
                return;
            }
            int width = room.optInt("width", 0);
            int height = room.optInt("height", 0);
            if (width <= 0 || height <= 0) {
                builderStatus.setText("Размер старого сохранённого отсека неизвестен. Перемещение заблокировано; удалите его и выберите отсек с подтверждённым размером.");
                return;
            }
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
                pushUndo.run();
                room.put("x", column);
                room.put("y", row);
                grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                saveDraft.run();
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
                            activity, android.R.layout.simple_spinner_dropdown_item, names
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
                        saveDraft.run();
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
                    preferences.putString(PROFILE_PREFERENCES, "active_profile", profileName);
                    preferences.putString(PROFILE_PREFERENCES, preferences.profileKey(profileName, "active_ship_name"), ship);
                    undoStack.clear();redoStack.clear();
                    applyingSnapshot[0] = true;
                    try {
                        restoredGeometry[0] = saved;
                        shipName.setText(saved.optString("name"));
                        int index = restoreHullPosition(hullItems, hullLabels, saved);
                        ((ArrayAdapter<?>) hullsSpinner.getAdapter()).notifyDataSetChanged();
                        hullsSpinner.setSelection(index);
                        columns.setText(String.valueOf(saved.optInt("columns", 10)));
                        rows.setText(String.valueOf(saved.optInt("rows", 8)));
                        placements[0] = copyArray(saved.optJSONArray("rooms"));
                        inventory[0]=copyArray(saved.optJSONArray(ShipRoomInventory.KEY));clearInventorySelection.run();
                        String existingLayout=saved.optString("layout_id","");
                        layoutId[0]=RoomIdentity.valid(existingLayout)?existingLayout:RoomIdentity.newId();
                        originName[0]=saved.optString("name","");originProfile[0]=profileName;
                        try{ShipRoomInventory.ensureUniqueIds(placements[0],inventory[0]);}catch(JSONException invalid){builderStatus.setText("Не удалось восстановить идентичность отсеков.");}
                        resolveLegacyPlacementDimensions(placements[0], roomItems);
                    } finally { applyingSnapshot[0] = false; }
                    updateGrid.run();
                    onProfileChanged.run();
                    builderStatus.setText("Загружен макет из профиля «" + profileName + "».");
                });
                final boolean[] overwriteConfirmed = {false};
                saveButton.setOnClickListener(view -> {
                    int activeHullLevel = selectedHull[0] == null ? 0 : selectedHull[0].optInt("level", 0);
                    String roomLimitViolation = RoomLimitPolicy.firstViolation(placements[0], activeHullLevel);
                    if (roomLimitViolation != null) {
                        builderStatus.setText("Сохранение заблокировано: " + roomLimitViolation);
                        return;
                    }
                    String profileName = normalizedProfile(profile.getText().toString());
                    String name = shipName.getText().toString().trim();
                    if (name.isEmpty()) {
                        builderStatus.setText("Введите название корабля.");
                        return;
                    }
                    JSONArray existingShips = readSavedShips(profileName);
                    boolean alreadyExists = false;
                    for (int i = 0; i < existingShips.length(); i++) {
                        JSONObject existing = existingShips.optJSONObject(i);
                        if (existing != null && name.equals(existing.optString("name"))) { alreadyExists = true; break; }
                    }
                    if (alreadyExists && !overwriteConfirmed[0]) {
                        new AlertDialog.Builder(activity).setTitle("Перезаписать макет?")
                                .setMessage("Сохранение «" + name + "» уже существует. Заменить его текущей схемой?")
                                .setNegativeButton("Отмена", null)
                                .setPositiveButton("Перезаписать", (dialogInterface, which) -> {
                                    overwriteConfirmed[0] = true;
                                    saveButton.performClick();
                                }).show();
                        return;
                    }
                    overwriteConfirmed[0] = false;
                    JSONObject hull = selectedHull[0];
                    int hullId = hull == null ? -1 : hull.optInt("id", -1);
                    JSONObject saved = new JSONObject();
                    try {
                        ShipRoomInventory.ensureUniqueIds(placements[0],inventory[0]);
                        boolean newScope=!originName[0].isEmpty()&&(!originName[0].equals(name)||!originProfile[0].equals(profileName));
                        String savedLayout=newScope?RoomIdentity.newId():layoutId[0];
                        saved.put("layout_id",savedLayout);
                        saved.put("name", name);
                        saved.put("hull_id", hullId);
                        saved.put("hull_key", hull == null ? "custom" : hull.optString("id", "custom"));
                        saved.put("hull_level", hull == null ? 0 : hull.optInt("level", 0));
                        saved.put("hull_name", hull == null ? "Свободная сетка" : hull.optString("name"));
                        saved.put("columns", gridSize[0]);
                        saved.put("rows", gridSize[1]);
                        saved.put("mask", selectedMask[0]);
                        saved.put("rooms", placements[0]);
                        saved.put(ShipRoomInventory.KEY,copyArray(inventory[0]));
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
                        layoutId[0]=savedLayout;originName[0]=name;originProfile[0]=profileName;
                        if(newScope){undoStack.clear();redoStack.clear();}
                        preferences.putString(PROFILE_PREFERENCES, preferences.profileKey(profileName, "active_ship_name"), name);
                        activeDraftSnapshot = new JSONObject(saved.toString());
                        activeDraftProfile = profileName;
                        preferences.putString(PROFILE_PREFERENCES, "active_profile", profileName);
                        saveDraft.run();
                        updateSavedShips.run();
                        onProfileChanged.run();
                        builderStatus.setText("Макет «" + name + "» сохранён только в профиле «"
                                + profileName + "» на этом устройстве.");
                    } catch (JSONException error) {
                        builderStatus.setText("Не удалось сохранить корабль: " + error.getMessage());
                    }
                });
                deleteButton.setOnClickListener(view -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    String name = savedShips.getSelectedItem() == null ? "" : savedShips.getSelectedItem().toString();
                    if (name.isEmpty()) { builderStatus.setText("Выберите сохранённый макет."); return; }
                    new AlertDialog.Builder(activity).setTitle("Удалить макет?")
                            .setMessage("Макет «" + name + "» будет удалён из профиля «" + profileName + "».")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Удалить", (dialogInterface, which) -> {
                                JSONArray ships = readSavedShips(profileName);
                                JSONArray updated = new JSONArray();
                                for (int i = 0; i < ships.length(); i++) {
                                    JSONObject existing = ships.optJSONObject(i);
                                    if (existing != null && !name.equals(existing.optString("name"))) updated.put(existing);
                                }
                                saveShipsForProfile(profileName, updated);
                                String activeShip = preferences.getString(PROFILE_PREFERENCES,
                                        preferences.profileKey(profileName, "active_ship_name"), "");
                                if (name.equals(activeShip)) preferences.putString(PROFILE_PREFERENCES,
                                        preferences.profileKey(profileName, "active_ship_name"), "");
                                updateSavedShips.run();
                                builderStatus.setText("Сохранение удалено из профиля «" + profileName + "».");
                            }).show();
                });
                pixyShipRepository.fetchShipCatalog(hullsSpinner, hullItems, hullLabels, builderStatus);
    }

private String activeProfile() {
        return preferences.getString(PROFILE_PREFERENCES, "active_profile", "Мой профиль");
    }

private static List<JSONObject> roomList(JSONArray rooms) {
                List<JSONObject> result = new ArrayList<>();
                if (rooms == null) {
                    return result;
                }
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null) {
                        try {
                            JSONObject normalized = new JSONObject(room.toString());
                            if (!normalized.has("name") || normalized.optString("name").trim().isEmpty())
                                normalized.put("name", normalized.optString("room", "Отсек"));
                            if (!normalized.has("type") || normalized.optString("type").trim().isEmpty())
                                normalized.put("type", normalized.optString("section", "тип не указан"));
                            result.add(normalized);
                        } catch (JSONException ignored) {
                            result.add(room);
                        }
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
                return RoomDimensions.parse(room.optString("values", ""));
    }

private static void resolveLegacyPlacementDimensions(JSONArray placements, List<JSONObject> catalog) {
        for (int i = 0; i < placements.length(); i++) {
            JSONObject placement = placements.optJSONObject(i);
            if (placement == null || (placement.optInt("width", 0) > 0 && placement.optInt("height", 0) > 0)) {
                continue;
            }
            String id = placement.optString("id", "");
            String name = placement.optString("name", "");
            JSONObject match = null;
            for (JSONObject design : catalog) {
                if (design == null) continue;
                if (!id.isEmpty() && id.equals(design.optString("id"))) {
                    match = design;
                    break;
                }
                if (!name.isEmpty() && name.equals(design.optString("name"))) {
                    match = design;
                }
            }
            if (match != null) {
                int[] dimensions = roomDimensions(match);
                if (dimensions[0] > 0 && dimensions[1] > 0) {
                    try { placement.put("width", dimensions[0]); placement.put("height", dimensions[1]); }
                    catch (JSONException ignored) { }
                }
            }
        }
    }

private static int roomAtCell(JSONArray rooms, int x, int y) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null && ((room.optInt("width", 0) <= 0 || room.optInt("height", 0) <= 0)
                            ? x == room.optInt("x") && y == room.optInt("y")
                            : x >= room.optInt("x") && x < room.optInt("x") + room.optInt("width")
                            && y >= room.optInt("y") && y < room.optInt("y") + room.optInt("height"))) {
                        return i;
                    }
                }
                return -1;
    }

private static boolean placementsOverlap(JSONArray rooms, int x, int y, int width, int height) {
                return placementsOverlap(rooms, x, y, width, height, -1);
    }

private static boolean placementFitsMask(int x, int y, int width, int height, int columns, String mask) {
                 return ShipPlacementValidator.fitsMask(x, y, width, height, columns, mask);
     }

private static boolean isUsableHullMask(String mask, int columns, int rows) {
                 return ShipPlacementValidator.isValidMask(mask, columns, rows);
     }

private static int parseBoundedDimension(EditText input, int fallback) {
                try {
                    int value = Integer.parseInt(input.getText().toString().trim());
                    return Math.max(1, Math.min(100, value));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
    }

private JSONArray readSavedShips(String profile) {
                String saved = preferences.getString(PROFILE_PREFERENCES, preferences.profileKey(profile, "ships"), "[]");
                try {
                    return new JSONArray(saved);
                } catch (JSONException error) {
                    return new JSONArray();
                }
    }

private void saveShipsForProfile(String profile, JSONArray ships) {
                preferences.putString(PROFILE_PREFERENCES, preferences.profileKey(profile, "ships"), ships.toString());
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

private static List<Integer> availableRoomLevels(JSONObject room) {
                 List<Integer> levels = new ArrayList<>();
                 if (room == null) return levels;
                 String values = room.optString("values", "");
                 java.util.regex.Matcher levelMatcher = java.util.regex.Pattern.compile("Уровень\\s*=\\s*([^;]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(values);
                 if (levelMatcher.find()) {
                     java.util.regex.Matcher numbers = java.util.regex.Pattern.compile("\\d+").matcher(levelMatcher.group(1));
                     while (numbers.find()) try { int value = Integer.parseInt(numbers.group()); if (value > 0 && !levels.contains(value)) levels.add(value); } catch (NumberFormatException ignored) { }
                 }
                 int explicit = room.optInt("level", 0);
                 if (explicit > 0 && !levels.contains(explicit)) levels.add(explicit);
                 java.util.Collections.sort(levels);
                 return levels;
     }

 private static int parseLevelSelection(Object selected) {
                 if (selected == null) return 0;
                 java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d+)").matcher(selected.toString());
                 if (!matcher.find()) return 0;
                 try { return Integer.parseInt(matcher.group(1)); } catch (NumberFormatException ignored) { return 0; }
     }

 private void showEnergyBalance(JSONArray placements, TextView status) {
                 try {
                     StringBuilder source = new StringBuilder();
                     try (java.io.InputStream input = activity.getAssets().open("room-energy-snapshot.json")) {
                         byte[] buffer = new byte[4096]; int count;
                         while ((count = input.read(buffer)) != -1) source.append(new String(buffer, 0, count, java.nio.charset.StandardCharsets.UTF_8));
                     }
                     JSONObject root = new JSONObject(source.toString());
                     JSONArray rows = root.getJSONArray("records");
                     List<EnergyBalanceCalculator.EnergyRecord> snapshot = new ArrayList<>();
                     for (int i = 0; i < rows.length(); i++) {
                         JSONObject row = rows.getJSONObject(i);
                         JSONArray levelsJson = row.optJSONArray("levels");
                         int[] levels = new int[levelsJson == null ? 0 : levelsJson.length()];
                         for (int j = 0; j < levels.length; j++) levels[j] = levelsJson.optInt(j);
                         snapshot.add(new EnergyBalanceCalculator.EnergyRecord(row.optString("name"), row.optInt("power"), levels,
                                 "generator".equals(row.optString("role")), row.optString("source")));
                     }
                     List<EnergyBalanceCalculator.InstalledRoom> installed = new ArrayList<>();
                     for (int i = 0; i < placements.length(); i++) {
                         JSONObject room = placements.optJSONObject(i);
                         if (room != null) installed.add(new EnergyBalanceCalculator.InstalledRoom(room.optString("name", "Отсек"), room.optInt("level", 0)));
                     }
                     EnergyBalanceCalculator.Result result = EnergyBalanceCalculator.calculate(installed, snapshot);
                     StringBuilder message = new StringBuilder();
                     message.append("Известная генерация: ").append(result.generation).append("\n")
                             .append("Известное максимальное потребление: ").append(result.consumption).append("\n")
                             .append("Разница по известным данным: ").append(result.knownDifference()).append("\n")
                             .append("Учтено отсеков: ").append(result.matchedRooms).append(" из ").append(result.totalRooms).append("\n\n");
                     if (result.isComplete()) message.append("Полный баланс для этого макета рассчитан по точным совпадениям имени и уровня.");
                     else {
                         message.append("Полный баланс не подтверждён. Неизвестные данные:\n");
                         for (String unknown : result.unknownRooms) message.append("• ").append(unknown).append("\n");
                     }
                     message.append("\nИсточник — частичный снимок проверенных значений. Учитывается максимальное потребление/генерация, а не фактически выделенная мощность.");
                     status.setText("Энергобаланс: учтено " + result.matchedRooms + " из " + result.totalRooms + " отсеков.");
                     new AlertDialog.Builder(activity).setTitle("Энергобаланс корабля").setMessage(message.toString()).setPositiveButton("Закрыть", null).show();
                 } catch (Exception error) { status.setText("Не удалось рассчитать энергобаланс: " + error.getMessage()); }
     }

private static String snapshotHullKey(JSONObject snapshot) {
    String key = snapshot.optString("hull_key", snapshot.optString("hull_id", "custom")).trim();
    return key.isEmpty() || "-1".equals(key) ? "custom" : key;
}

private static boolean supportedSize(int c, int r) { return c >= 1 && c <= 100 && r >= 1 && r <= 100; }

private static int restoreHullPosition(List<JSONObject> hulls, List<String> labels, JSONObject snapshot) {
    String key = snapshotHullKey(snapshot);
    int position = findHullPositionByKey(hulls, key);
    if (position > 0 || "custom".equals(key)) return position;
    try {
        JSONObject unavailable = new JSONObject();
        unavailable.put("id", key);
        unavailable.put("name", snapshot.optString("hull_name", "Сохранённый корпус"));
        unavailable.put("level", snapshot.optInt("hull_level", 0));
        unavailable.put("columns", snapshot.optInt("columns", 0));
        unavailable.put("rows", snapshot.optInt("rows", 0));
        unavailable.put("mask", snapshot.optString("mask", ""));
        upsertHull(hulls, labels, unavailable);
        return findHullPositionByKey(hulls, key);
    } catch (JSONException error) { return 0; }
}

private static int findHullPositionByKey(List<JSONObject> hulls, String key) {
                 for (int i = 0; i < hulls.size(); i++) {
                     JSONObject hull = hulls.get(i);
                     if (hull != null && key.equals(hull.optString("id", "custom"))) return i;
                 }
                 return 0;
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

private static boolean hasUnknownPlacementFootprint(JSONArray rooms) {
                 for (int i = 0; i < rooms.length(); i++) {
                     JSONObject room = rooms.optJSONObject(i);
                     if (room != null && (room.optInt("width", 0) <= 0
                             || room.optInt("height", 0) <= 0)) return true;
                 }
                 return false;
     }

private static boolean placementsOverlap(JSONArray rooms, int x, int y, int width, int height, int excludedIndex) {
                 List<ShipPlacementValidator.Placement> existing = new ArrayList<>();
                 for (int i = 0; i < rooms.length(); i++) {
                     JSONObject room = rooms.optJSONObject(i);
                     if (room == null) existing.add(null);
                     else existing.add(new ShipPlacementValidator.Placement(
                             room.optInt("x"), room.optInt("y"), room.optInt("width", 0), room.optInt("height", 0)));
                 }
                 return ShipPlacementValidator.overlaps(existing, x, y, width, height, excludedIndex);
     }

}
