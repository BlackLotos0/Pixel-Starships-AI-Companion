package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.LinearLayout;
import android.view.Gravity;
import android.widget.TextView;

import com.blacklotos0.pixelstarships.core.AiRuleCatalog;
import com.blacklotos0.pixelstarships.core.AiSchedulePreview;
import com.blacklotos0.pixelstarships.core.AiVariantOptimizer;
import com.blacklotos0.pixelstarships.core.AiObjectiveEstimator;
import com.blacklotos0.pixelstarships.core.AiConditionCoverage;
import com.blacklotos0.pixelstarships.core.AiScenarioMatrix;
import com.blacklotos0.pixelstarships.core.AiEvolutionSearch;
import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;
import com.blacklotos0.pixelstarships.data.ai.AiCatalogRepository;
import com.blacklotos0.pixelstarships.data.ai.AiScenarioTools;
import com.blacklotos0.pixelstarships.data.ai.AiBulkTextImport;
import com.blacklotos0.pixelstarships.data.ai.ShipAiPlanner;
import com.blacklotos0.pixelstarships.data.ai.RoomIdentity;
import com.blacklotos0.pixelstarships.data.ai.BattleEvidenceStore;
import com.blacklotos0.pixelstarships.data.ai.ShipAiCoordination;
import com.blacklotos0.pixelstarships.core.CrossRoomAiAudit;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Owns the AI rule editor UI and its existing profile-backed script format. */
final class AiEditorController {
    private static final String ASSET = "ai-command-reference.json";
    private static final String PROFILE_PREFERENCES = "user_ship_profiles";
    private final Activity activity;
    private final Consumer<String> status;
    private final AppPreferencesStore preferences;
    private final Map<String, JSONObject> conditionEntries = new LinkedHashMap<>();
    private final Map<String, JSONObject> actionEntries = new LinkedHashMap<>();
    private AutoCompleteTextView conditionSelector;
    private AutoCompleteTextView actionSelector;
    private TextView rulesSummary;
    private LinearLayout commandList;
    private Spinner scenarioSelector;
    private final List<Scenario> scenarios = new ArrayList<>();
    private String activeScenarioId = "default";
    private boolean refreshingScenarioSelector;
    private Spinner templateSelector;
    private final List<AiTemplate> templates = buildTemplates();
    private final Set<String> availableResearch = new HashSet<>();
    private final Set<String> researchOptions = new java.util.TreeSet<>();
    private boolean researchFilterActive;
    private String selectedRoomContext = "",selectedLayoutId="",selectedRoomInstanceId="";
    private int selectedRoomLevel = 0;
    private JSONArray currentScript = new JSONArray();
    private AiRuleCatalog catalog = new AiRuleCatalog(Collections.emptyList());
    private String catalogLoadError;
    private java.util.function.Supplier<JSONObject> shipSnapshotSupplier;
    void setShipSnapshotSupplier(java.util.function.Supplier<JSONObject> supplier){shipSnapshotSupplier=supplier;}

    AiEditorController(Activity activity, AppPreferencesStore preferences, Consumer<String> status) {
        this.activity = activity; this.preferences = preferences; this.status = status;
    }

    LinearLayout createView() {
        LinearLayout page = new LinearLayout(activity); page.setOrientation(LinearLayout.VERTICAL);
        addHeading(page, "Конструктор ИИ");
        LinearLayout scenarioRow = new LinearLayout(activity);
        scenarioRow.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(scenarioRow);
        scenarioSelector = new Spinner(activity);
        scenarioRow.addView(scenarioSelector, new LinearLayout.LayoutParams(0, -2, 1f));
        Button newScenario = new Button(activity);
        newScenario.setText("+ Сценарий");
        scenarioRow.addView(newScenario, new LinearLayout.LayoutParams(-2, -2));
        scenarioSelector.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) {
                if (refreshingScenarioSelector || position < 0 || position >= scenarios.size()) return;
                Scenario selected = scenarios.get(position);
                if (selected.id.equals(activeScenarioId)) return;
                activeScenarioId = selected.id;
                preferences.putString(PROFILE_PREFERENCES, preferences.profileKey(activeProfile(), "active_ai_scenario"), activeScenarioId);
                loadAiScript(); renderAiScript();
                status.accept("Открыт сценарий «" + selected.name + "».");
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        newScenario.setOnClickListener(view -> promptCreateScenario());
        LinearLayout templateRow = new LinearLayout(activity);
        templateRow.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(templateRow);
        templateSelector = new Spinner(activity);
        List<String> templateLabels = new ArrayList<>();
        for (AiTemplate template : templates) templateLabels.add(template.name + " — " + template.room + " Lv" + template.level);
        templateSelector.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, templateLabels));
        templateRow.addView(templateSelector, new LinearLayout.LayoutParams(0, -2, 1f));
        Button applyTemplate = new Button(activity);
        applyTemplate.setText("Шаблон");
        templateRow.addView(applyTemplate, new LinearLayout.LayoutParams(-2, -2));
        applyTemplate.setOnClickListener(view -> applySelectedTemplate());
        Button researchFilterButton = addButton(page, "Фильтр команд по доступным исследованиям");
        researchFilterButton.setOnClickListener(view -> openResearchFilterDialog());
        addButton(page,"Импорт сценария ИИ").setOnClickListener(view->showBulkPaste());
        conditionSelector = addAutocomplete(page, "Условие из каталога игры");
        actionSelector = addAutocomplete(page, "Действие из каталога игры");
        Button append = addButton(page, "Добавить выбранную команду");
        append.setOnClickListener(view -> appendAiCommand());
        rulesSummary = new TextView(activity); rulesSummary.setPadding(dp(12), dp(8), dp(12), dp(8));
        rulesSummary.setTextColor(UiStyle.ACCENT);
        rulesSummary.setBackground(UiStyle.rounded(rulesSummary, UiStyle.SURFACE, UiStyle.BORDER));
        page.addView(rulesSummary);
        addButton(page,"Проверить выполнение по тикам (сценарий)").setOnClickListener(view -> showSchedulePreview());
        addButton(page,"Расширенный анализ условий и конфликтов").setOnClickListener(view -> showExpandedAudit());
        addButton(page,"Автооптимизатор вариантов ИИ").setOnClickListener(view -> chooseOptimizerPool());
        addButton(page,"Подобрать ИИ для моего корабля").setOnClickListener(view -> chooseShipAiRoom());
        addButton(page,"Совместная проверка ИИ отсеков").setOnClickListener(view -> chooseCrossRoomScripts());
        addButton(page,"Лаборатория ИИ — эксперименты").setOnClickListener(view ->
            new AiResearchController(activity,preferences,this::activeProfile,this::currentScriptSnapshot,status).show());
        addButton(page,"Копировать сценарий").setOnClickListener(view -> copyScript());
        addButton(page,"Сохранить отдельную копию сценария").setOnClickListener(view ->
                promptSaveNewScenario(activeScenarioName()+" — копия",currentScriptSnapshot(),null));
        addButton(page,"Сравнить сценарии по строкам").setOnClickListener(view -> showScenarioDiff());
        commandList = new LinearLayout(activity); commandList.setOrientation(LinearLayout.VERTICAL); page.addView(commandList);
        Button clear = addButton(page, "Очистить сценарий ИИ");
        clear.setOnClickListener(view -> new AlertDialog.Builder(activity).setTitle("Очистить текущий сценарий?").setMessage("Все строки этого сценария будут удалены. Другие сценарии сохранятся.").setNegativeButton("Отмена", null).setPositiveButton("Очистить", (dialog,which) -> clearAiScript()).show());
        loadScenarioList();
        loadAiCatalog(); loadAiScript(); renderAiScript();
        return page;
    }

    AiRuleCatalog getCatalog() { return catalog; }
    String getCatalogLoadError() { return catalogLoadError; }

    Map<String, JSONObject> conditionEntriesSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(conditionEntries));
    }

    Map<String, JSONObject> actionEntriesSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(actionEntries));
    }

    Set<String> selectedResearchFilter(){return researchFilterActive?availableResearchSnapshot():null;}
    Set<String> availableResearchSnapshot() {
        return Collections.unmodifiableSet(new HashSet<>(availableResearch));
    }

    void onProfileChanged() { loadScenarioList(); loadResearchFilter(); updateCommandSuggestions(); loadAiScript(); renderAiScript(); }

    List<StrategyAnalyzer.Rule> getRules() {
        List<StrategyAnalyzer.Rule> rules = new ArrayList<>();
        for (int i = 0; i < currentScript.length(); i++) {
            JSONObject command = currentScript.optJSONObject(i);
            if (command != null) rules.add(new StrategyAnalyzer.Rule(
                    command.optString("condition_code"), command.optString("condition_name_ru", command.optString("condition_name")),
                    command.optString("action_code"), command.optString("action_name_ru", command.optString("action_name"))));
        }
        return rules;
    }

    String activeScenarioIdForHistory() { return activeScenarioId; }
    String activeProfileForHistory() { return activeProfile(); }

    JSONArray currentScriptSnapshot() {
        try { return new JSONArray(currentScript.toString()); }
        catch (JSONException error) { return new JSONArray(); }
    }

    String currentScriptKey() {return exactScenarioKey(activeProfile(),activeScenarioId,currentScript);}
    private String exactScenarioKey(String profile,String id,JSONArray rows){
        String base="default".equals(id)?StrategyAnalyzer.scenarioKey(rulesFromScript(rows)):
                StrategyAnalyzer.namedScenarioKey(profile,id,rulesFromScript(rows));
        for(int i=0;i<rows.length();i++)if(RoomIdentity.hasBinding(rows.optJSONObject(i))){
            try{return base+"|"+BattleEvidenceStore.scriptVersion(rows);}
            catch(Exception invalid){return base+"|invalid-instance-context";}
        }
        return base;
    }

    private AutoCompleteTextView addAutocomplete(LinearLayout page, String label) {
        TextView caption = new TextView(activity); caption.setText(label);
        caption.setPadding(0, dp(8), 0, dp(2)); page.addView(caption);
        AutoCompleteTextView field = new AutoCompleteTextView(activity);
        field.setThreshold(1); field.setSingleLine(true); field.setHint("Начните вводить название");
        page.addView(field); return field;
    }

    private void loadAiCatalog() {
        conditionEntries.clear();
        actionEntries.clear();
        researchOptions.clear();
        catalogLoadError = null;
        try (InputStream input = activity.getAssets().open(ASSET)) {
            AiCatalogRepository.CatalogSnapshot snapshot = new AiCatalogRepository().load(input);
            conditionEntries.putAll(snapshot.getConditions());
            actionEntries.putAll(snapshot.getActions());
            catalog = snapshot.getAnalyzerCatalog();
            for (AiRuleCatalog.Entry entry : catalog.entries()) {
                String required = entry.getRequiredResearch().trim();
                if (!required.isEmpty() && !"-".equals(required)) researchOptions.add(required);
            }
            conditionSelector.setEnabled(true);
            actionSelector.setEnabled(true);
            loadResearchFilter();
            updateCommandSuggestions();
        } catch (Exception error) {
            conditionEntries.clear(); actionEntries.clear(); researchOptions.clear();
            catalog = new AiRuleCatalog(Collections.emptyList());
            catalogLoadError = "Не удалось загрузить встроенный каталог ИИ: " + error.getMessage();
            conditionSelector.setEnabled(false); actionSelector.setEnabled(false);
            updateCommandSuggestions();
        }
    }

    private void loadResearchFilter() {
        availableResearch.clear();
        researchFilterActive = "true".equals(preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(activeProfile(), "research_filter_active"), "false"));
        String raw = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(activeProfile(), "available_research"), "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) availableResearch.add(array.getString(i));
        } catch (JSONException error) {
            status.accept("Не удалось прочитать список исследований: " + error.getMessage());
        }
    }

    private void updateCommandSuggestions() {
        List<String> conditions = new ArrayList<>();
        List<String> actions = new ArrayList<>();
        for (Map.Entry<String, JSONObject> entry : conditionEntries.entrySet()) {
            if (isResearchAvailable(entry.getValue())) conditions.add(entry.getKey());
        }
        for (Map.Entry<String, JSONObject> entry : actionEntries.entrySet()) {
            if (isResearchAvailable(entry.getValue())) actions.add(entry.getKey());
        }
        if (conditionSelector != null) conditionSelector.setAdapter(new ArrayAdapter<>(activity,
                android.R.layout.simple_dropdown_item_1line, conditions));
        if (actionSelector != null) actionSelector.setAdapter(new ArrayAdapter<>(activity,
                android.R.layout.simple_dropdown_item_1line, actions));
    }

    private boolean isResearchAvailable(JSONObject entry) {
        if (!researchFilterActive) return true;
        String required = entry.optString("required_research_ru", "-").trim();
        return required.isEmpty() || "-".equals(required) || availableResearch.contains(required);
    }

    private void openResearchFilterDialog() {
        if (researchOptions.isEmpty()) { status.accept("В каталоге нет данных о требованиях к исследованиям."); return; }
        String[] options = researchOptions.toArray(new String[0]);
        boolean[] checked = new boolean[options.length];
        for (int i = 0; i < options.length; i++) checked[i] = availableResearch.contains(options[i]);
        new AlertDialog.Builder(activity).setTitle("Завершённые исследования")
                .setMultiChoiceItems(options, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setNegativeButton("Отмена", null)
                .setNeutralButton("Показывать все", (dialog, which) -> {
                    researchFilterActive = false;
                    preferences.putString(PROFILE_PREFERENCES,
                            preferences.profileKey(activeProfile(), "research_filter_active"), "false");
                    updateCommandSuggestions();
                    status.accept("Фильтр исследований отключён.");
                })
                .setPositiveButton("Сохранить фильтр", (dialog, which) -> {
                    availableResearch.clear();
                    JSONArray saved = new JSONArray();
                    for (int i = 0; i < options.length; i++) if (checked[i]) {
                        availableResearch.add(options[i]); saved.put(options[i]);
                    }
                    researchFilterActive = true;
                    preferences.putString(PROFILE_PREFERENCES,
                            preferences.profileKey(activeProfile(), "available_research"), saved.toString());
                    preferences.putString(PROFILE_PREFERENCES,
                            preferences.profileKey(activeProfile(), "research_filter_active"), "true");
                    updateCommandSuggestions();
                    status.accept("Фильтр применён: выбрано исследований — " + availableResearch.size() + ".");
                }).show();
    }

    private void loadAiScript() {
        String profile = activeProfile();
        String serialized = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(profile, activeScriptStorageKey()), "[]");
        try { currentScript = new JSONArray(serialized); }
        catch (JSONException error) {
            currentScript = new JSONArray(); status.accept("Не удалось прочитать сценарий ИИ профиля «" + profile + "»: " + error.getMessage());
        }
        selectedRoomContext = "";selectedLayoutId="";selectedRoomInstanceId="";
        selectedRoomLevel = 0;
        if (currentScript.length() > 0) {
            JSONObject first = currentScript.optJSONObject(0);
            String candidateRoom = first == null ? "" : first.optString("room_name", "").trim();
            int candidateLevel = first == null ? 0 : first.optInt("room_level", 0);
            boolean sameContext = !candidateRoom.isEmpty() && candidateLevel > 0 &&
                    (!RoomIdentity.hasBinding(first)||RoomIdentity.validBinding(first));
            for (int i = 1; sameContext && i < currentScript.length(); i++) {
                JSONObject row = currentScript.optJSONObject(i);
                sameContext = row != null && candidateRoom.equalsIgnoreCase(row.optString("room_name", "").trim())
                        && candidateLevel == row.optInt("room_level", 0) && RoomIdentity.bindingKey(first).equals(RoomIdentity.bindingKey(row));
            }
            if (sameContext) { selectedRoomContext = candidateRoom; selectedRoomLevel = candidateLevel;
                if(RoomIdentity.validBinding(first)){selectedLayoutId=first.optString("room_layout_id");selectedRoomInstanceId=first.optString("room_instance_id");}
            }
        }
    }

    private List<AiTemplate> buildTemplates() {
        List<AiTemplate> result = new ArrayList<>();
        // Exact row order transcribed from user-provided in-game screenshots on 2026-12-22.
        result.add(new AiTemplate("Тактическая ядерная установка", "Tactical Nuke Launcher", 1, new String[][]{
                {"Current Room Has Friendly Crew", "Set Power To 1"},
                {"None", "Set Zero Power"},
                {"Friendly Room Has Enemy Crew", "Target Enemy Teleport Room"},
                {"Target Room Has No Enemy Crew", "Target Another Room"},
                {"Enemy Teleport Room HP > 0%", "Target Condition Room"},
                {"Enemy Hangar HP > 0%", "Target Condition Room"}}));
        result.add(new AiTemplate("Тактический ангар", "Tactical Hangar", 2, new String[][]{
                {"None", "Set Maximum Power"},
                {"None", "Set Cheapest Items"},
                {"Target Room HP < 100%", "Continue Current Job"},
                {"None", "Target Enemy Radar"},
                {"None", "Target Enemy Engine"},
                {"None", "Target Enemy Medical Room"}}));
        result.add(new AiTemplate("Фотонный фазер — без отключённой строки", "Photon Phaser", 5, new String[][]{
                {"None", "Set Maximum Power"},
                {"Target Room HP < 100%", "Continue Current Job"},
                {"None", "Target Enemy Radar"},
                {"None", "Target Enemy Engine"},
                {"None", "Target Enemy Medical Room"}},
                "Строка 2 исключена: на исходном скриншоте она помечена INVALID / DISABLED / IGNORED."));
        result.add(new AiTemplate("Фотонный фазер", "Photon Phaser", 8, new String[][]{
                {"None", "Increase Power By 1"},
                {"Enemy Ship no Active Shields", "Set No Target"},
                {"None", "Target Enemy Cloaking Room"},
                {"None", "Target Enemy Shield Room"},
                {"None", "Target Enemy Reactor"}}));
        return result;
    }

    private void applySelectedTemplate() {
        if (catalogLoadError != null) { status.accept(catalogLoadError); return; }
        if(!selectedRoomInstanceId.isEmpty()){status.accept("Создайте отдельный сценарий перед добавлением группового шаблона.");return;}
        int position = templateSelector == null ? -1 : templateSelector.getSelectedItemPosition();
        if (position < 0 || position >= templates.size()) return;
        AiTemplate template = templates.get(position);
        if (currentScript.length() + template.rows.length > AiSchedulePreview.MAX_ROWS) {
            status.accept("Шаблон превысит лимит 50 строк. Освободите место или создайте отдельный сценарий."); return;
        }
        new AlertDialog.Builder(activity).setTitle("Применить шаблон?")
                .setMessage("Источник: пользовательская расшифровка игрового скриншота. Шаблон относится только к "
                        + template.room + " Lv" + template.level + ". Совместимость на других отсеках и уровнях не подтверждена. "
                        + (template.note.isEmpty() ? "" : template.note + " ")
                        + "Строки будут добавлены в конец текущего сценария.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Добавить строки", (dialog, which) -> {
                    if (currentScript.length() + template.rows.length > AiSchedulePreview.MAX_ROWS) {
                        status.accept("Лимит 50 строк будет превышен."); return;
                    }
                    // Validate the entire template before changing current scenario context.
                    for (String[] row : template.rows) {
                        JSONObject condition = findCatalogEntry(conditionEntries, row[0]);
                        JSONObject action = findCatalogEntry(actionEntries, row[1]);
                        if (condition == null || action == null || !isResearchAvailable(condition) || !isResearchAvailable(action)) {
                            status.accept("Шаблон не добавлен: отсутствующая, неоднозначная команда или недоступное исследование."); return;
                        }
                    }
                    selectedRoomContext = template.room;
                    selectedRoomLevel = template.level;
                    JSONArray additions = new JSONArray();
                    for (String[] row : template.rows) {
                        JSONObject condition = findCatalogEntry(conditionEntries, row[0]);
                        JSONObject action = findCatalogEntry(actionEntries, row[1]);
                        if (condition == null || action == null) {
                            status.accept("Шаблон не добавлен: команда не найдена в каталоге — "
                                    + (condition == null ? row[0] : row[1]));
                            return;
                        }
                        if (!isResearchAvailable(condition) || !isResearchAvailable(action)) {
                            status.accept("Шаблон не добавлен: не выполнены исследования из фильтра текущего профиля.");
                            return;
                        }
                        try { additions.put(createAiCommand(condition, action)); }
                        catch (JSONException error) { status.accept("Ошибка шаблона: " + error.getMessage()); return; }
                    }
                    for (int i = 0; i < additions.length(); i++) currentScript.put(additions.optJSONObject(i));
                    persistAiScript(); renderAiScript();
                    status.accept("Добавлен шаблон «" + template.name + "» для " + template.room + " Lv" + template.level
                            + ". Это транскрипция скриншота, а не универсальная рекомендация.");
                }).show();
    }

    private JSONObject findCatalogEntry(Map<String, JSONObject> entries, String englishName) {
        // Template labels are not stable identifiers. Refuse ambiguous labels.
        return AiCatalogRepository.findUniqueByName(entries, englishName);
    }

    private static final class AiTemplate {
        final String name; final String room; final int level; final String[][] rows; final String note;
        AiTemplate(String name, String room, int level, String[][] rows) {
            this(name, room, level, rows, "");
        }
        AiTemplate(String name, String room, int level, String[][] rows, String note) {
            this.name = name; this.room = room; this.level = level; this.rows = rows; this.note = note;
        }
    }

    private void appendAiCommand() {
        if (currentScript.length() >= AiSchedulePreview.MAX_ROWS) {
            status.accept("Достигнут лимит 50 строк. Удалите строку или создайте новый сценарий."); return;
        }
        if (catalogLoadError != null) { status.accept(catalogLoadError); return; }
        JSONObject condition = conditionEntries.get(conditionSelector.getText().toString());
        JSONObject action = actionEntries.get(actionSelector.getText().toString());
        if (condition == null || action == null) { status.accept("Выберите условие и действие из предложенного каталога."); return; }
        if (!isResearchAvailable(condition) || !isResearchAvailable(action)) {
            status.accept("Команда требует исследования, которого нет в фильтре текущего профиля."); return;
        }
        try {
            currentScript.put(createAiCommand(condition, action)); persistAiScript(); renderAiScript();
            conditionSelector.setText(""); actionSelector.setText("");
            status.accept("Команда добавлена в сценарий профиля «" + activeProfile() + "».");
        } catch (JSONException error) { status.accept("Не удалось добавить команду: " + error.getMessage()); }
    }

    private String candidateKey(JSONObject row){
        return row.optString("condition_code")+"|"+row.optString("action_code")+"|"+
                row.optString("room_name","")+"|"+row.optInt("room_level",0)+"|"+RoomIdentity.bindingKey(row);
    }

    private void chooseOptimizerPool(){
        if(catalogLoadError!=null){status.accept(catalogLoadError);return;}
        final JSONArray source=currentScriptSnapshot();
        if(source.length()==0){status.accept("Сначала добавьте в сценарий предложенные условия и действия. Оптимизатор использует их как набор кандидатов.");return;}
        if(source.length()>50){status.accept("Пул ограничен 50 исходными строками; сократите сценарий.");return;}
        new AlertDialog.Builder(activity).setTitle("Автоматический поиск вариантов")
                .setMessage("Перебирает до 500 последовательностей из предложенных команд. Можно также создать новые сочетания условий и действий в одинаковом контексте отсека. Оценка основана на заданных вами сценариях, а не на выдуманной игровой физике.")
                .setNegativeButton("Отмена",null)
                .setNeutralButton("Только готовые пары",(d,w)->showOptimizerInputs(source,false))
                .setPositiveButton("Перекомбинировать",(d,w)->showOptimizerInputs(source,true)).show();
    }

    private void chooseShipAiRoom(){
        if(catalogLoadError!=null){status.accept(catalogLoadError);return;}
        JSONObject ship=shipSnapshotSupplier==null?null:shipSnapshotSupplier.get();
        if(ship==null){status.accept("Сначала создайте корабль и добавьте отсеки в конструкторе.");return;}
        JSONObject energy=null;
        try(InputStream input=activity.getAssets().open("room-energy-snapshot.json")){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] bytes=new byte[4096];int n,total=0;
            while((n=input.read(bytes))!=-1){total+=n;if(total>512*1024)throw new java.io.IOException("Energy snapshot too large");out.write(bytes,0,n);}
            energy=new JSONObject(new String(out.toByteArray(),java.nio.charset.StandardCharsets.UTF_8));
        }catch(Exception ignored){/* Missing energy data remains unknown. */}
        ShipAiPlanner.Context context=ShipAiPlanner.inspect(ship,energy);
        if(context.rooms.isEmpty()){status.accept("В макете нет отсеков с известным названием и уровнем.");return;}
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);
        LinearLayout page=new LinearLayout(activity);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(14),dp(8),dp(14),dp(8));scroll.addView(page);
        TextView hint=new TextView(activity);hint.setText(context.budget()+"\nВыберите отдельный отсек по клетке или явно группу одинаковых отсеков. Для старых макетов откройте конструктор и сохраните макет, чтобы получить отдельные экземпляры. Совместимость команд не доказана.");
        page.addView(hint);
        List<ShipAiPlanner.RoomGroup> selectable=new ArrayList<>(context.individualRooms);selectable.addAll(context.rooms);
        String[] labels=new String[selectable.size()];for(int n=0;n<labels.length;n++)labels[n]=
            (selectable.get(n).instanceId.isEmpty()?"Группа: ":"Отдельный: ")+selectable.get(n).label();
        Spinner room=goalSpinner(page,"Отсек из текущего макета",labels);
        Spinner purpose=goalSpinner(page,"Цель перебора",new String[]{"Управление мощностью","Проверка мощности при изменении щитов","Выбор цели (гипотеза)","Спецспособность (гипотеза)"});
        new AlertDialog.Builder(activity).setTitle("Подбор ИИ по кораблю").setView(scroll).setNegativeButton("Отмена",null)
            .setPositiveButton("Подготовить варианты",(d,w)->{
                try{
                    ShipAiPlanner.RoomGroup group=selectable.get(room.getSelectedItemPosition());
                    JSONArray proposed=ShipAiPlanner.propose(group,ShipAiPlanner.Purpose.values()[purpose.getSelectedItemPosition()],conditionEntries,actionEntries,
                            researchFilterActive?availableResearchSnapshot():null);
                    if(proposed.length()==0){status.accept("Нет подходящих каталожных кандидатов для выбранного отсека/цели. Выберите другую цель или проверьте исследования.");return;}
                    showOptimizerInputs(proposed,false);
                }catch(Exception failure){status.accept("Не удалось подготовить варианты по кораблю: "+failure.getMessage());}
            }).show();
    }

    private void chooseCrossRoomScripts(){
        JSONObject ship=shipSnapshotSupplier==null?null:shipSnapshotSupplier.get();
        if(ship==null){status.accept("Сначала создайте макет корабля.");return;}
        String profile=activeProfile();
        List<Scenario> options=new ArrayList<>(scenarios);String[] names=new String[options.size()];boolean[] chosen=new boolean[names.length];
        for(int i=0;i<names.length;i++){names[i]=options.get(i).name;chosen[i]=options.get(i).id.equals(activeScenarioId);}
        new AlertDialog.Builder(activity).setTitle("Выберите до 12 предложенных сценариев")
            .setMultiChoiceItems(names,chosen,(d,i,checked)->chosen[i]=checked).setNegativeButton("Отмена",null)
            .setPositiveButton("Продолжить",(d,w)->{
                Map<String,JSONArray> sources=new LinkedHashMap<>();
                for(int i=0;i<chosen.length;i++)if(chosen[i])sources.put(options.get(i).name,readScenarioScript(profile,options.get(i).id));
                if(sources.isEmpty()||sources.size()>12){status.accept("Выберите от 1 до 12 сценариев.");return;}
                configureCrossRoom(ship,sources);
            }).show();
    }
    private void configureCrossRoom(JSONObject ship,Map<String,JSONArray> sources){
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);
        LinearLayout page=new LinearLayout(activity);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(14),0,dp(14),dp(8));scroll.addView(page);
        TextView note=new TextView(activity);note.setText("Сравнение до 100 наборов уже предложенных сценариев по известному максимуму энергии. Нет прогноза победы или реального распределения. Состояние цели каждого отсека неизвестно.");page.addView(note);
        String[] tri={"Неизвестно","Нет","Да"};
        Spinner own=goalSpinner(page,"Свои активные щиты",tri),enemy=goalSpinner(page,"Щиты противника",tri),special=goalSpinner(page,"Спецспособность доступна",tri);
        android.widget.CheckBox assumed=new android.widget.CheckBox(activity);assumed.setText("В этой гипотезе считать выбранные пары допустимыми");page.addView(assumed);
        EditText ticks=new EditText(activity);ticks.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);ticks.setText("20");ticks.setHint("Тики (1–100)");page.addView(ticks);
        AlertDialog config=new AlertDialog.Builder(activity).setTitle("Совместная проверка").setView(scroll)
            .setNegativeButton("Отмена",null).setPositiveButton("Сравнить",null).create();
        config.setOnShowListener(ignored->config.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int total;
            try{total=Integer.parseInt(ticks.getText().toString());if(total<1||total>100)throw new NumberFormatException();}
            catch(NumberFormatException e){ticks.setError("1–100");return;}
            final CrossRoomAiAudit.Phase phase=new CrossRoomAiAudit.Phase(total,GoalInputs.tri(own),GoalInputs.tri(enemy),GoalInputs.tri(special),Collections.emptyMap());
            boolean validity=assumed.isChecked();Map<String,JSONObject> c=conditionEntriesSnapshot(),a=actionEntriesSnapshot();
            Set<String> research=researchFilterActive?availableResearchSnapshot():null;
            config.dismiss();
            AlertDialog running=new AlertDialog.Builder(activity).setTitle("Сравнение сценариев").setMessage("Проверка общих ограничений…").setNegativeButton("Отмена",null).create();
            java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
            Thread worker=new Thread(()->{
                try{
                    JSONObject energy=null;
                    try(InputStream in=activity.getAssets().open("room-energy-snapshot.json")){
                        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] bytes=new byte[4096];int n,count=0;
                        while((n=in.read(bytes))!=-1){count+=n;if(count>512*1024)throw new java.io.IOException();out.write(bytes,0,n);}
                        energy=new JSONObject(new String(out.toByteArray(),java.nio.charset.StandardCharsets.UTF_8));
                    }catch(Exception unknown){}
                    ShipAiCoordination.Report report=ShipAiCoordination.compare(ship,energy,sources,c,a,research,phase,validity);
                    activity.runOnUiThread(()->{if(cancelled.get()||activity.isDestroyed()||activity.isFinishing())return;running.dismiss();
                        StringBuilder text=new StringBuilder("Проверено наборов: "+report.evaluated+(report.truncated?" (ограниченный поиск)":"")+"\nРейтинг только по известным энергетическим ограничениям; меньшая мощность не означает более сильный ИИ. UNKNOWN не подтверждает безопасность.\n");
                        int rank=1;for(ShipAiCoordination.Variant option:report.top){text.append("\n#").append(rank++).append(" — известный пик ").append(option.peak).append(" / ").append(option.capacity)
                            .append("\nПерегрузка: ").append(option.over).append(" тиков; частичное превышение: ").append(option.partial).append("; неизвестно: ").append(option.unknown)
                            .append("; неразрешённые запросы: ").append(option.unresolved).append("\nОдновременные спецдействия: ").append(option.special).append("; общий фокус: ").append(option.focus).append("\n");
                            for(String assignment:option.assignments)text.append("• ").append(assignment).append('\n');}
                        text.append("\nЗамечания:\n");for(String warning:report.warnings)text.append("• ").append(warning).append('\n');
                        new AlertDialog.Builder(activity).setTitle("Совместная проверка ИИ").setMessage(text.toString()).setPositiveButton("Закрыть",null).show();
                    });
                }catch(java.util.concurrent.CancellationException stopped){}
                catch(Exception failure){activity.runOnUiThread(()->{if(!cancelled.get()&&!activity.isDestroyed()&&!activity.isFinishing()){running.dismiss();status.accept("Проверка не выполнена: "+failure.getMessage());}});}
            },"ship-ai-coordination");
            running.setOnCancelListener(d->{cancelled.set(true);worker.interrupt();});
            running.setOnShowListener(d->running.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(b->{cancelled.set(true);worker.interrupt();running.dismiss();}));
            running.show();worker.start();
        }));
        config.show();
    }

    private void showOptimizerInputs(JSONArray source,boolean recombine){
        final AiScenarioTools.OptimizerPool prepared;
        try{prepared=AiScenarioTools.buildOptimizerPool(source,conditionEntries,actionEntries,
                researchFilterActive?availableResearchSnapshot():null,recombine);}
        catch(JSONException|IllegalArgumentException error){status.accept("Не удалось подготовить варианты ИИ.");return;}
        final List<JSONObject> pool=prepared.rows;
        int skipped=prepared.skipped;boolean clipped=prepared.clipped;
        if(pool.isEmpty()){status.accept("Нет допустимых структурных пар в каталоге для оптимизатора.");return;}
        if(prepared.mixedContext){
            status.accept("В пуле разные отсеки или уровни. Создайте отдельный сценарий для каждого отсека, чтобы не смешивать их планировщики.");return;
        }
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);
        LinearLayout page=new LinearLayout(activity);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(14),dp(8),dp(14),dp(14));scroll.addView(page);
        TextView hint=new TextView(activity);
        hint.setText("Кандидатов: "+pool.size()+(skipped>0?" • нераспознано/отфильтровано "+skipped:"")+(clipped?" • пул ограничен 50":"")
                +"\nЗадайте предположения для двух ситуаций (например обычная и критическая). Неизвестно = −0,25; не срабатывает = 0; полезно = +1; очень полезно = +2; мешает = −1; недопустимо = −2. Это ваша шкала, не прогноз победы. Новые сочетания остаются неизвестными до вашей оценки.");
        page.addView(hint);
        EditText ticks=new EditText(activity),limit=new EditText(activity);
        ticks.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);ticks.setText("20");ticks.setHint("Количество тиков (1–500)");
        limit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);limit.setText(String.valueOf(Math.min(5,pool.size())));limit.setHint("Максимум строк варианта");
        TextView ticksLabel=new TextView(activity);ticksLabel.setText("Горизонт каждого независимого сценария (тики)");page.addView(ticksLabel);page.addView(ticks);
        android.widget.CheckBox timeline=new android.widget.CheckBox(activity);
        timeline.setText("Переход A → B без сброса указателя строк");page.addView(timeline);
        EditText phase=new EditText(activity);phase.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        phase.setHint("Длительность первой фазы A");phase.setText("10");phase.setVisibility(android.view.View.GONE);page.addView(phase);
        timeline.setOnCheckedChangeListener((button,checked)->{
            phase.setVisibility(checked?android.view.View.VISIBLE:android.view.View.GONE);
            ticksLabel.setText(checked?"Общий горизонт A + B (тики)":"Горизонт каждого независимого сценария (тики)");
        });
        android.widget.CheckBox robust=new android.widget.CheckBox(activity);
        robust.setText("Сначала лучший результат в худшей ситуации");page.addView(robust);
        TextView limitLabel=new TextView(activity);limitLabel.setText("Максимальная длина нового сценария");page.addView(limitLabel);page.addView(limit);
        List<Spinner> aInputs=new ArrayList<>(),bInputs=new ArrayList<>();
        Button autoScore=addButton(page,"Автоматически оценить по целям и состояниям");
        autoScore.setOnClickListener(view->showObjectiveScoring(pool,aInputs,bInputs));
        Button matrixButton=addButton(page,"Автоматическая проверка 32 ситуаций");
        // Bind after the parent dialog is created so successful search closes it.
        String[] labels={"Неизвестно","Не срабатывает","Полезно +1","Очень полезно +2","Мешает −1","Недопустимо −2"};
        for(int i=0;i<pool.size();i++){
            TextView name=new TextView(activity);name.setText((i+1)+". "+AiScenarioTools.label(pool.get(i)));name.setPadding(0,dp(10),0,dp(3));page.addView(name);
            LinearLayout fields=new LinearLayout(activity);
            Spinner a=new Spinner(activity),b=new Spinner(activity);
            a.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,labels));
            b.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,labels));
            a.setContentDescription("Сценарий A: "+(i+1));b.setContentDescription("Сценарий B: "+(i+1));
            a.setPrompt("Ситуация A");b.setPrompt("Ситуация B");
            fields.addView(a,new LinearLayout.LayoutParams(0,-2,1));fields.addView(b,new LinearLayout.LayoutParams(0,-2,1));page.addView(fields);
            aInputs.add(a);bInputs.add(b);
        }
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("A — обычная • B — критическая").setView(scroll)
                .setNegativeButton("Отмена",null).setPositiveButton("Перебрать",null).create();
        matrixButton.setOnClickListener(view->showMatrixSetup(pool,dialog));
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
            int horizon,maxRows;
            try{horizon=Integer.parseInt(ticks.getText().toString());if(horizon<1||horizon>500)throw new NumberFormatException();}
            catch(NumberFormatException e){ticks.setError("1–500");return;}
            try{maxRows=Integer.parseInt(limit.getText().toString());if(maxRows<1||maxRows>pool.size())throw new NumberFormatException();}
            catch(NumberFormatException e){limit.setError("1–"+pool.size());return;}
            if(horizon<maxRows){ticks.setError("Горизонт должен охватывать весь вариант: минимум "+maxRows+" тиков.");return;}
            int firstPhase=0;
            if(timeline.isChecked()){
                try{firstPhase=Integer.parseInt(phase.getText().toString());if(firstPhase<1||firstPhase>=horizon)throw new NumberFormatException();}
                catch(NumberFormatException e){phase.setError("1–"+(horizon-1));return;}
            }
            List<AiVariantOptimizer.Candidate> candidates=new ArrayList<>();
            for(int i=0;i<pool.size();i++)candidates.add(new AiVariantOptimizer.Candidate(candidateKey(pool.get(i)),java.util.Arrays.asList(
                    AiVariantOptimizer.Evaluation.values()[aInputs.get(i).getSelectedItemPosition()],
                    AiVariantOptimizer.Evaluation.values()[bInputs.get(i).getSelectedItemPosition()])));
            AiVariantOptimizer.Result result=AiVariantOptimizer.search(candidates,horizon,maxRows,500,firstPhase,robust.isChecked());
            if(!result.hasKnownInput){new AlertDialog.Builder(activity).setMessage("Все оценки неизвестны. Добавьте хотя бы одну фактическую или гипотетическую оценку; иначе выбрать качественный вариант невозможно.").setPositiveButton("OK",null).show();return;}
            dialog.dismiss();
            showOptimizerResults(pool,result);
        }));
        dialog.show();
    }

    private static final class GoalInputs {
        Spinner action,ownShield,enemyShield,special,targetDestroyed;
        Spinner targetExists,currentEnemy,currentFriendly,targetEnemy,targetFriendly,ownCloak,enemyCloak,currentDestroyed,currentStatus,targetStatus,reloadFull,cooldown;
        EditText hp,currentHp,ownHullHp,enemyHullHp;
        android.widget.CheckBox detailed;
        static Double percent(EditText field){
            String value=field.getText().toString().trim().replace(',','.');
            return value.isEmpty()?null:Double.parseDouble(value);
        }
        AiObjectiveEstimator.State state(){
            Double targetHp=percent(hp);
            if(detailed==null||!detailed.isChecked())return new AiObjectiveEstimator.State(tri(ownShield),tri(enemyShield),tri(special),tri(targetDestroyed),targetHp);
            Boolean target=tri(targetExists);
            if(Boolean.FALSE.equals(target)&&(targetHp!=null||tri(targetDestroyed)!=null||tri(targetEnemy)!=null||tri(targetFriendly)!=null||tri(targetStatus)!=null))
                throw new IllegalArgumentException("Нельзя задавать HP/состояние несуществующей текущей цели");
            return new AiObjectiveEstimator.State(tri(ownShield),tri(enemyShield),tri(special),tri(targetDestroyed),targetHp,
                new AiObjectiveEstimator.Details(target,tri(currentEnemy),tri(currentFriendly),tri(targetEnemy),tri(targetFriendly),tri(ownCloak),tri(enemyCloak),
                    percent(currentHp),tri(currentDestroyed),tri(currentStatus),tri(targetStatus),tri(reloadFull),tri(cooldown),percent(ownHullHp),percent(enemyHullHp)));
        }
        static Boolean tri(Spinner input){return input==null||input.getSelectedItemPosition()==0?null:input.getSelectedItemPosition()==2;}
    }

    private Spinner goalSpinner(LinearLayout page,String caption,String[] choices){
        TextView label=new TextView(activity);label.setText(caption);label.setPadding(0,dp(8),0,0);page.addView(label);
        Spinner field=new Spinner(activity);
        field.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,choices));
        page.addView(field);return field;
    }
    private GoalInputs goalInputs(LinearLayout page,String title,String[] actionLabels){
        addHeading(page,title);
        GoalInputs input=new GoalInputs();
        if(actionLabels!=null)input.action=goalSpinner(page,"Желаемое действие",actionLabels);
        String[] tri={"Неизвестно","Нет","Да"};
        input.ownShield=goalSpinner(page,"Свои активные щиты",tri);
        input.enemyShield=goalSpinner(page,"Активные щиты противника",tri);
        input.special=goalSpinner(page,"Спецспособность доступна",tri);
        input.targetDestroyed=goalSpinner(page,"Текущая цель разрушена",tri);
        // Distinct accessibility labels for the two matching goal forms.
        if(input.action!=null)input.action.setContentDescription(title+": желаемое действие");
        input.ownShield.setContentDescription(title+": свои активные щиты");
        input.enemyShield.setContentDescription(title+": активные щиты противника");
        input.special.setContentDescription(title+": спецспособность доступна");
        input.targetDestroyed.setContentDescription(title+": текущая цель разрушена");
        input.hp=new EditText(activity);input.hp.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.hp.setHint("HP текущей цели 0–100%, пусто = неизвестно");page.addView(input.hp);
        input.detailed=new android.widget.CheckBox(activity);input.detailed.setText("Дополнительные состояния: "+title);page.addView(input.detailed);
        LinearLayout extra=new LinearLayout(activity);extra.setOrientation(LinearLayout.VERTICAL);extra.setVisibility(android.view.View.GONE);page.addView(extra);
        input.detailed.setOnCheckedChangeListener((button,value)->extra.setVisibility(value?android.view.View.VISIBLE:android.view.View.GONE));
        TextView info=new TextView(activity);info.setText("Укажите существование текущей цели отдельно. Если оно неизвестно, новые условия цели остаются неизвестными.");extra.addView(info);
        input.targetExists=goalSpinner(extra,"Текущая цель существует",tri);
        input.currentEnemy=goalSpinner(extra,"В текущем отсеке есть противник-экипаж",tri);
        input.currentFriendly=goalSpinner(extra,"В текущем отсеке есть свой экипаж",tri);
        input.targetEnemy=goalSpinner(extra,"В целевом отсеке есть противник-экипаж",tri);
        input.targetFriendly=goalSpinner(extra,"В целевом отсеке есть свой экипаж",tri);
        input.ownCloak=goalSpinner(extra,"Своя активная маскировка",tri);
        input.enemyCloak=goalSpinner(extra,"Активная маскировка противника",tri);
        input.currentDestroyed=goalSpinner(extra,"Текущий отсек разрушен",tri);
        input.currentStatus=goalSpinner(extra,"Текущий отсек имеет статус-эффект",tri);
        input.targetStatus=goalSpinner(extra,"Целевой отсек имеет статус-эффект",tri);
        input.reloadFull=goalSpinner(extra,"Перезарядка текущего отсека полная",tri);
        input.cooldown=goalSpinner(extra,"Текущий отсек на cooldown",tri);
        input.currentHp=auditPercentField(extra,"HP текущего отсека, 0–100%");
        input.ownHullHp=auditPercentField(extra,"HP своего корпуса, 0–100%");
        input.enemyHullHp=auditPercentField(extra,"HP корпуса противника, 0–100%");
        return input;
    }
    private EditText auditPercentField(LinearLayout page,String hint){
        EditText field=new EditText(activity);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);field.setHint(hint);page.addView(field);return field;
    }

    private void showExpandedAudit(){
        JSONArray raw=currentScriptSnapshot();
        if(raw.length()==0||raw.length()>50){status.accept("Для диагностики необходимо от 1 до 50 строк текущего сценария.");return;}
        List<JSONObject> source=new ArrayList<>();
        for(int i=0;i<raw.length();i++){JSONObject row=raw.optJSONObject(i);if(row==null){status.accept("Строка "+(i+1)+" повреждена.");return;}source.add(row);}
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);
        LinearLayout page=new LinearLayout(activity);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(14),dp(8),dp(14),dp(8));scroll.addView(page);
        TextView note=new TextView(activity);note.setText("61 точное условие по заданным состояниям. Проверка условий отдельно от тиков. Конфликт означает возможные противоположные запросы в заданной ситуации, не доказанный сбой в игре.");page.addView(note);
        Spinner mode=goalSpinner(page,"Набор состояний",new String[]{"Два состояния вручную","32 состояния щитов/способности/HP цели","32 состояния маскировки/экипажа/HP отсека","32 состояния HP корпусов"});
        LinearLayout manual=new LinearLayout(activity);manual.setOrientation(LinearLayout.VERTICAL);page.addView(manual);
        GoalInputs a=goalInputs(manual,"Ситуация A",null),b=goalInputs(manual,"Ситуация B",null);
        mode.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View v,int position,long id){manual.setVisibility(position==0?android.view.View.VISIBLE:android.view.View.GONE);}
            public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });
        EditText ticks=auditPercentField(page,"Тики на каждое состояние (1–500)");ticks.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);ticks.setText("50");
        EditText power=auditPercentField(page,"Макс. мощность одного отсека (необязательно)");power.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        android.widget.CheckBox assume=new android.widget.CheckBox(activity);assume.setText("Считать пары допустимыми для этой гипотезы");page.addView(assume);
        android.widget.CheckBox scope=new android.widget.CheckBox(activity);scope.setText("Считать непривязанные строки одним отсеком (гипотеза)");page.addView(scope);
        AlertDialog setup=new AlertDialog.Builder(activity).setTitle("Расширенный анализ ИИ").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Анализировать",null).create();
        setup.setOnShowListener(d->setup.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                int horizon=Integer.parseInt(ticks.getText().toString());if(horizon<1||horizon>500)throw new IllegalArgumentException("Тики: 1–500");
                String maxRaw=power.getText().toString().trim();Integer max=maxRaw.isEmpty()?null:Integer.parseInt(maxRaw);
                if(max!=null&&(max<0||max>1000))throw new IllegalArgumentException("Мощность: 0–1000");
                List<AiConditionCoverage.Scenario> states=new ArrayList<>();
                if(mode.getSelectedItemPosition()==0){states.add(new AiConditionCoverage.Scenario("A",a.state()));states.add(new AiConditionCoverage.Scenario("B",b.state()));}
                else if(mode.getSelectedItemPosition()==1){
                    for(AiScenarioMatrix.Scenario scenario:AiScenarioMatrix.build(AiScenarioMatrix.Axis.OWN_SHIELD,"diagnostic","diagnostic"))
                        states.add(new AiConditionCoverage.Scenario(scenario.label,scenario.state));
                }else{
                    AiScenarioMatrix.Axis axis=mode.getSelectedItemPosition()==2?AiScenarioMatrix.Axis.OWN_CLOAK_ACTIVE:AiScenarioMatrix.Axis.OWN_HULL_ABOVE_HALF;
                    for(AiScenarioMatrix.Scenario scenario:AiScenarioMatrix.build(axis,"diagnostic","diagnostic"))
                        states.add(new AiConditionCoverage.Scenario(scenario.label,scenario.state));
                }
                List<String> scopes=new ArrayList<>();Set<String> distinct=new HashSet<>();
                for(JSONObject row:source){
                    String name=row.optString("room_name","").trim();int level=row.optInt("room_level",0);String key=null;
                    if(!name.isEmpty()&&level>0&&(!RoomIdentity.hasBinding(row)||RoomIdentity.validBinding(row)))
                        key=name.toLowerCase(java.util.Locale.ROOT)+"|"+level+"|"+RoomIdentity.bindingKey(row);
                    else if(!RoomIdentity.hasBinding(row)&&scope.isChecked())key="explicit-unbound-room-hypothesis";
                    scopes.add(key);if(key!=null)distinct.add(key);
                }
                if(max!=null&&distinct.size()>1)throw new IllegalArgumentException("Общая максимальная мощность допустима только для одного контекста отсека.");
                List<AiConditionCoverage.Row> rows=new ArrayList<>();
                for(int i=0;i<source.size();i++){
                    JSONObject row=source.get(i);
                    rows.add(new AiConditionCoverage.Row(row.optString("condition_code"),row.optString("condition_name"),row.optString("action_code"),row.optString("action_name"),
                        assume.isChecked()?AiSchedulePreview.Validity.VALID:AiSchedulePreview.Validity.UNKNOWN,scopes.get(i),scopes.get(i)==null?null:max));
                }
                AiConditionCoverage.Result result=AiConditionCoverage.audit(rows,states,horizon);
                setup.dismiss();showExpandedAuditResults(source,states,result);
            }catch(Exception error){ticks.setError(error.getMessage()==null?"Проверьте заданные состояния":error.getMessage());}
        }));setup.show();
    }
    private void showExpandedAuditResults(List<JSONObject> rows,List<AiConditionCoverage.Scenario> states,AiConditionCoverage.Result result){
        StringBuilder text=new StringBuilder("Состояний: "+result.scenarioCount+"; тиков на каждое: "+result.ticks+
            ". Строки проверяются по кругу, каждая ситуация начинается отдельно. FALSE/UNKNOWN не означает недостижимость в игре.\n");
        if(result.mixedScope)text.append("Разные контексты: подсчёт чтений относится к совокупному списку, а не к отдельным параллельным планировщикам.\n");
        for(AiConditionCoverage.RowCoverage c:result.rows){
            text.append("\n").append(c.index+1).append(". ").append(AiScenarioTools.label(rows.get(c.index)));
            text.append("\nУсловие TRUE/FALSE/UNKNOWN: ").append(c.trueStates).append("/").append(c.falseStates).append("/").append(c.unknownStates);
            text.append(" • чтений ").append(c.visits).append(" • условие TRUE на чтении ").append(c.trueVisits)
                .append(" • FALSE/UNKNOWN на чтении ").append(c.falseVisits).append("/").append(c.unknownVisits)
                .append(" • модельных выполнений ").append(c.wouldExecuteVisits).append(" • действие недопустимо/неизвестно ").append(c.invalidVisits).append("/").append(c.actionUnknownVisits);
            if(c.trueStates==0)text.append(" • в заданных состояниях TRUE не наблюдалось");
            if(c.visits==0)text.append(" • строка вне выбранного горизонта");
            text.append('\n');
        }
        text.append("\nПотенциальные противоречия: ").append(result.conflicts.size()+result.omittedConflictCount).append("\n");
        int shown=0;for(AiConditionCoverage.Conflict c:result.conflicts){
            if(shown++>=40)break;
            String label=c.kind==AiConditionCoverage.ConflictKind.ALTERNATING_POWER_INTENT?"противоположные запросы мощности":
                c.kind==AiConditionCoverage.ConflictKind.ALTERNATING_TARGET_INTENT?"противоположные запросы цели":
                c.kind==AiConditionCoverage.ConflictKind.OVERLAPPING_PREDICATES_ONLY?"пересечение условий":"неопределённый запрос";
            text.append(c.firstIndex+1).append(" / ").append(c.secondIndex+1).append(": ").append(label)
                .append(" (").append(c.scenarioIndexes.size()).append(" состояний)\n");
        }
        if(result.conflicts.size()+result.omittedConflictCount>40)text.append("Показаны первые 40 замечаний.\n");
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);TextView report=new TextView(activity);report.setText(text);report.setTextIsSelectable(true);
        report.setPadding(dp(14),dp(8),dp(14),dp(8));scroll.addView(report);
        new AlertDialog.Builder(activity).setTitle("Покрытие условий и конфликты").setView(scroll).setNegativeButton("Закрыть",null)
            .setNeutralButton("Строки",(d,w)->showAuditRowPicker(rows,states,result))
            .setPositiveButton("Копировать",(d,w)->copyText("AI coverage",text.toString())).show();
    }
    private void showAuditRowPicker(List<JSONObject> rows,List<AiConditionCoverage.Scenario> states,AiConditionCoverage.Result result){
        String[] labels=new String[rows.size()];for(int i=0;i<labels.length;i++)labels[i]=(i+1)+". "+AiScenarioTools.label(rows.get(i));
        new AlertDialog.Builder(activity).setTitle("Разбор по строкам").setItems(labels,(d,index)->{
            AiConditionCoverage.RowCoverage c=result.rows.get(index);StringBuilder explanation=new StringBuilder(labels[index]+"\n");
            for(AiConditionCoverage.ScenarioCoverage state:c.scenarios){
                String outcome;
                switch(state.outcome){
                    case CONDITION_FALSE: outcome="условие ложно";break;
                    case CONDITION_UNKNOWN: outcome="условие неизвестно";break;
                    case ACTION_INVALID: outcome="действие недопустимо по допущению";break;
                    case ACTION_UNKNOWN: outcome="действие не подтверждено";break;
                    case WOULD_EXECUTE: outcome="условное выполнение";break;
                    default: outcome=state.outcome.name();
                }
                explanation.append("\n").append(states.get(state.scenarioIndex).label).append(" • ").append(outcome)
                    .append(" • чтений: ").append(state.visits);
            }
            new AlertDialog.Builder(activity).setTitle("Покрытие строки "+(index+1)).setMessage(explanation.toString())
                .setNegativeButton("Назад",(x,w)->showAuditRowPicker(rows,states,result)).setPositiveButton("Закрыть",null).show();
        }).setNegativeButton("Назад",(d,w)->showExpandedAuditResults(rows,states,result)).show();
    }

    /** Calculate score suggestions from explicit inputs and a small, exact predicate subset. */
    private void showObjectiveScoring(List<JSONObject> pool,List<Spinner> aInputs,List<Spinner> bInputs){
        Map<String,String> actions=new LinkedHashMap<>();
        for(JSONObject row:pool){
            String code=row.optString("action_code");
            actions.putIfAbsent(code,row.optString("action_name_ru",row.optString("action_name")));
        }
        List<String> actionCodes=new ArrayList<>(actions.keySet());
        String[] actionLabels=actions.values().toArray(new String[0]);
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);
        LinearLayout page=new LinearLayout(activity);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16),0,dp(16),dp(12));scroll.addView(page);
        TextView hint=new TextView(activity);
        hint.setText("Укажите требуемое действие и наблюдаемые состояния в двух ситуациях. Поддерживаются точные условия None, щитов, способности, HP, маскировки, наличия экипажа, статуса и перезарядки при явных данных. Остальные остаются неизвестными. Это автоматическая оценка по вашей цели, не реальная симуляция.");
        page.addView(hint);
        GoalInputs A=goalInputs(page,"Ситуация A",actionLabels),B=goalInputs(page,"Ситуация B",actionLabels);
        android.widget.CheckBox assumption=new android.widget.CheckBox(activity);
        assumption.setText("В этой условной проверке считать пары допустимыми (совместимость в игре всё ещё не доказана)");
        page.addView(assumption);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Цели и состояния").setView(scroll)
                .setNegativeButton("Отмена",null).setPositiveButton("Заполнить оценки",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                AiObjectiveEstimator.State a=A.state(),b=B.state();
                int desiredA=A.action.getSelectedItemPosition(),desiredB=B.action.getSelectedItemPosition();
                int known=0;
                for(int i=0;i<pool.size();i++){
                    JSONObject row=pool.get(i);
                    AiVariantOptimizer.Evaluation ea=AiObjectiveEstimator.estimate(row.optString("condition_code"),row.optString("condition_name"),row.optString("action_code"),actionCodes.get(desiredA),a,assumption.isChecked());
                    AiVariantOptimizer.Evaluation eb=AiObjectiveEstimator.estimate(row.optString("condition_code"),row.optString("condition_name"),row.optString("action_code"),actionCodes.get(desiredB),b,assumption.isChecked());
                    aInputs.get(i).setSelection(ea.ordinal());bInputs.get(i).setSelection(eb.ordinal());
                    if(ea!=AiVariantOptimizer.Evaluation.UNKNOWN)known++;
                    if(eb!=AiVariantOptimizer.Evaluation.UNKNOWN)known++;
                }
                dialog.dismiss();
                android.widget.Toast.makeText(activity,"Заполнено "+known+" из "+(pool.size()*2)+" оценок. Их можно проверить и изменить.",android.widget.Toast.LENGTH_LONG).show();
            }catch(Exception error){new AlertDialog.Builder(activity).setMessage("Не удалось оценить: укажите HP от 0 до 100 или оставьте поле пустым.").setPositiveButton("OK",null).show();}
        }));
        dialog.show();
    }

    private void showMatrixSetup(List<JSONObject> pool,AlertDialog parent){
        Map<String,String> actions=new LinkedHashMap<>();
        for(JSONObject row:pool)actions.putIfAbsent(row.optString("action_code"),row.optString("action_name_ru",row.optString("action_name")));
        List<String> codes=new ArrayList<>(actions.keySet());
        String[] names=actions.values().toArray(new String[0]);
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);
        LinearLayout page=new LinearLayout(activity);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(14),dp(8),dp(14),dp(8));scroll.addView(page);
        TextView hint=new TextView(activity);hint.setText("32 гипотезы для выбранной оси: щиты/способность/HP цели, маскировка/экипаж/HP отсека или HP корпусов. Остальные факты неизвестны. Успех проверяется по указанным целям, не по результату реального боя.");page.addView(hint);
        Spinner axis=goalSpinner(page,"Условие выбора цели",new String[]{"Свои щиты активны","Щиты противника активны","Спецспособность доступна","HP цели выше 50%","Цель разрушена","Своя маскировка активна","Маскировка противника активна","В текущем отсеке есть враг","В целевом отсеке есть враг","HP текущего отсека > 50%","HP своего корпуса > 50%","HP корпуса противника > 50%"});
        Spinner yes=goalSpinner(page,"Действие, когда верно",names),no=goalSpinner(page,"Действие, когда неверно",names);
        if(codes.size()>1)no.setSelection(1);
        android.widget.CheckBox valid=new android.widget.CheckBox(activity);
        valid.setText("Считать пары допустимыми только в этой гипотезе (не подтверждение совместимости)");page.addView(valid);
        android.widget.CheckBox robust=new android.widget.CheckBox(activity);
        robust.setText("Устойчивость: сначала худший результат");robust.setChecked(true);page.addView(robust);
        android.widget.CheckBox evolution=new android.widget.CheckBox(activity);
        evolution.setText("Эволюционный многоцелевой поиск (мутации и скрещивание)");page.addView(evolution);
        TextView objectiveNote=new TextView(activity);objectiveNote.setText("Цели эволюции: средняя и худшая условная оценка, доля неизвестных, длина. Урон, выживаемость и перезарядка не оцениваются без модели/доказательств.");page.addView(objectiveNote);
        EditText ticks=new EditText(activity),rows=new EditText(activity);
        ticks.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);ticks.setText("20");ticks.setHint("Тиков на ситуацию");page.addView(ticks);
        rows.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);rows.setText(String.valueOf(Math.min(5,pool.size())));rows.setHint("Макс. строк");page.addView(rows);
        AlertDialog setup=new AlertDialog.Builder(activity).setTitle("Матрица целей — 32 ситуации").setView(scroll)
                .setNegativeButton("Отмена",null).setPositiveButton("Перебрать",null).create();
        setup.setOnShowListener(ignored->setup.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int horizon,maxRows;
            try{horizon=Integer.parseInt(ticks.getText().toString());if(horizon<1||horizon>500)throw new NumberFormatException();}
            catch(NumberFormatException e){ticks.setError("1–500");return;}
            try{maxRows=Integer.parseInt(rows.getText().toString());if(maxRows<1||maxRows>pool.size()||maxRows>horizon)throw new NumberFormatException();}
            catch(NumberFormatException e){rows.setError("1–"+Math.min(pool.size(),horizon));return;}
            if(!valid.isChecked()){valid.setError("Подтвердите допущение для этой гипотезы");return;}
            List<AiScenarioMatrix.Scenario> matrix=AiScenarioMatrix.build(AiScenarioMatrix.Axis.values()[axis.getSelectedItemPosition()],
                    codes.get(yes.getSelectedItemPosition()),codes.get(no.getSelectedItemPosition()));
            List<AiVariantOptimizer.Candidate> candidates=new ArrayList<>();List<String> labels=new ArrayList<>();
            for(AiScenarioMatrix.Scenario scenario:matrix)labels.add(scenario.label);
            for(JSONObject row:pool)candidates.add(new AiVariantOptimizer.Candidate(candidateKey(row),
                    AiScenarioMatrix.evaluate(matrix,row.optString("condition_code"),row.optString("condition_name"),row.optString("action_code"),true)));
            boolean worst=robust.isChecked(),useEvolution=evolution.isChecked();
            setup.dismiss();parent.dismiss();
            AlertDialog running=new AlertDialog.Builder(activity).setTitle("Проверка 32 ситуаций")
                    .setMessage("Выполняется ограниченный перебор до 500 вариантов…").setNegativeButton("Отмена",null).create();
            final java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
            Thread worker=new Thread(()->{
                try{
                    if(useEvolution){
                        boolean anyKnown=false;List<String> keys=new ArrayList<>();
                        for(AiVariantOptimizer.Candidate candidate:candidates){keys.add(candidate.key);for(AiVariantOptimizer.Evaluation e:candidate.states)if(e!=AiVariantOptimizer.Evaluation.UNKNOWN)anyKnown=true;}
                        if(!anyKnown){activity.runOnUiThread(()->{if(!cancelled.get()&&!activity.isFinishing()&&!activity.isDestroyed()){running.dismiss();status.accept("Все оценки неизвестны.");}});return;}
                        List<AiEvolutionSearch.Objective> objectives=java.util.Arrays.asList(
                            new AiEvolutionSearch.Objective("Средняя полезность",AiEvolutionSearch.Direction.MAXIMIZE,worst?1:3),
                            new AiEvolutionSearch.Objective("Худшая ситуация",AiEvolutionSearch.Direction.MAXIMIZE,worst?3:1),
                            new AiEvolutionSearch.Objective("Доля неизвестных",AiEvolutionSearch.Direction.MINIMIZE,1),
                            new AiEvolutionSearch.Objective("Доля длины",AiEvolutionSearch.Direction.MINIMIZE,0.1));
                        List<Integer> seed=new ArrayList<>();for(int i=0;i<maxRows;i++)seed.add(i);
                        AiEvolutionSearch.Result evolved=AiEvolutionSearch.search(keys,Collections.singletonList(seed),objectives,
                            new AiEvolutionSearch.Config(20270102L,24,25,500,maxRows),ordered->{
                                AiVariantOptimizer.Variant score=AiVariantOptimizer.evaluateVariant(candidates,ordered,horizon);
                                return java.util.Arrays.asList(score.score,score.worstScenarioScore,
                                        score.unknown/(double)(horizon*matrix.size()),ordered.size()/(double)maxRows);
                            });
                        activity.runOnUiThread(()->{if(cancelled.get()||activity.isFinishing()||activity.isDestroyed())return;
                            running.dismiss();showEvolutionResults(pool,evolved,maxRows);});
                        return;
                    }
                    AiVariantOptimizer.Result result=AiVariantOptimizer.search(candidates,horizon,maxRows,500,0,worst);
                    activity.runOnUiThread(()->{
                        if(cancelled.get()||activity.isFinishing()||activity.isDestroyed())return;
                        running.dismiss();
                        if(!result.hasKnownInput){status.accept("Все оценки неизвестны. Уточните список условий и цель.");return;}
                        showOptimizerResults(pool,result,labels);
                    });
                }catch(java.util.concurrent.CancellationException cancelledSearch){}
                catch(Exception error){activity.runOnUiThread(()->{if(!cancelled.get()&&!activity.isFinishing()&&!activity.isDestroyed()){running.dismiss();status.accept("Не удалось проверить матрицу.");}});}
            },"ai-matrix-search");
            running.setOnCancelListener(d->{cancelled.set(true);worker.interrupt();});
            running.setOnShowListener(d->running.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(b->{cancelled.set(true);worker.interrupt();running.dismiss();}));
            running.show();worker.start();
        }));
        setup.show();
    }

    private void showEvolutionResults(List<JSONObject> pool,AiEvolutionSearch.Result result,int maxRows){
        List<AiEvolutionSearch.Variant> choices=new ArrayList<>(result.paretoFront);
        choices.sort((a,b)->b.weightedScore.compareTo(a.weightedScore));
        if(choices.isEmpty()){status.accept("Нет вариантов с полными заданными метриками.");return;}
        int shown=Math.min(20,choices.size());choices=new ArrayList<>(choices.subList(0,shown));
        final List<AiEvolutionSearch.Variant> selectedChoices=choices;
        String[] labels=new String[shown];for(int i=0;i<shown;i++){
            AiEvolutionSearch.Variant x=choices.get(i);
            labels[i]=(i==0?"Рекомендован по весам":"Парето "+(i+1))+" • "+String.format(java.util.Locale.ROOT,"%.2f / %.2f",x.values.get(0),x.values.get(1))+" • "+x.rows.size()+" строк";
        }
        new AlertDialog.Builder(activity).setTitle("Эволюция: "+result.evaluations+" вариантов, "+result.generationsRun+" поколений")
            .setItems(labels,(d,pos)->{
                AiEvolutionSearch.Variant x=selectedChoices.get(pos);JSONArray output=new JSONArray();
                StringBuilder report=new StringBuilder("Фронт Парето: "+result.paretoFront.size()+", показано "+shown+"; неизвестные игровые эффекты не заменяются прогнозом победы.\n"+
                    "В найденном наборе ни один вариант не улучшает все четыре метрики одновременно. Взвешенный балл "+x.weightedScore.toPlainString()+"; веса: ");
                for(int j=0;j<result.objectives.size();j++){AiEvolutionSearch.Objective goal=result.objectives.get(j);
                    report.append("\n").append(goal.name).append(": ").append(String.format(java.util.Locale.ROOT,"%.3f",x.values.get(j))).append(" (вес ").append(goal.weight).append(")");}
                report.append("\nПоколение ").append(x.generation).append("; seed ").append(result.seed).append("; поиск ограничен ").append(result.budgetReached?"бюджетом":"поколениями/стагнацией").append("\n\n");
                int n=1;for(int row:x.rows){JSONObject command=pool.get(row);output.put(command);report.append(n++).append(". ").append(AiScenarioTools.label(command)).append('\n');}
                new AlertDialog.Builder(activity).setTitle("Почему выбран этот вариант").setMessage(report.toString())
                    .setNegativeButton("Назад",(back,w)->showEvolutionResults(pool,result,maxRows))
                    .setPositiveButton("Сохранить отдельным",(save,w)->promptSaveNewScenario(activeScenarioName()+" — эволюция",output,null)).show();
            }).setNegativeButton("Закрыть",null).show();
    }

    private void showOptimizerResults(List<JSONObject> pool,AiVariantOptimizer.Result result){showOptimizerResults(pool,result,null);}
    private void showOptimizerResults(List<JSONObject> pool,AiVariantOptimizer.Result result,List<String> matrixLabels){
        List<AiVariantOptimizer.Variant> choices=new ArrayList<>(result.top);
        Set<List<Integer>> seen=new HashSet<>();
        for(AiVariantOptimizer.Variant v:choices)seen.add(v.rows);
        for(AiVariantOptimizer.Variant v:result.bestByLength)if(seen.add(v.rows))choices.add(v);
        String[] labels=new String[choices.size()];
        for(int i=0;i<labels.length;i++){
            AiVariantOptimizer.Variant v=choices.get(i);
            String prefix=i<result.top.size()?"TOP "+(i+1):"Лучший найденный для "+v.rows.size()+" строк";
            labels[i]=prefix+" · "+String.format(java.util.Locale.ROOT,"%.2f",result.prioritizeWorst?v.worstScenarioScore:v.score)+" • строк "+v.rows.size()+" • неизвестно "+v.unknown;
        }
        new AlertDialog.Builder(activity).setTitle("Лучшие варианты ("+result.evaluated+" проверок"+(result.truncated?", поиск ограничен":"")+")")
                .setItems(labels,(d,index)->{
                    AiVariantOptimizer.Variant v=choices.get(index);
                    JSONArray selected=new JSONArray();StringBuilder text=new StringBuilder("Средняя условная полезность: "+String.format(java.util.Locale.ROOT,"%.2f",v.score)
                            +"\nХудшая ситуация: "+String.format(java.util.Locale.ROOT,"%.2f",v.worstScenarioScore)
                            +"\nРежим: "+(matrixLabels!=null?matrixLabels.size()+" независимых ситуаций, по "+result.ticks+" тиков":result.firstPhaseTicks>0?"A "+result.firstPhaseTicks+" → B "+(result.ticks-result.firstPhaseTicks)+" тиков (непрерывно)":"A и B независимо, по "+result.ticks+" тиков")
                            +" • "+(result.prioritizeWorst?"максимин":"средняя оценка")
                            +(matrixLabels==null?"\nA: "+String.format(java.util.Locale.ROOT,"%.2f",v.scenarioScores.get(0))+" • B: "+String.format(java.util.Locale.ROOT,"%.2f",v.scenarioScores.get(1)):"")
                            +"\nПолезно "+v.useful+" • не срабатывает "+v.inactive+" • неизвестно "+v.unknown+" • мешает "+v.harmful+" • недопустимо "+v.invalid
                            +"\nЭто лучший найденный вариант по вашим предположениям. "+(result.truncated?"Глобальный оптимум не доказан.":"Пул перебран в заданных границах.")+"\n\n");
                    if(matrixLabels!=null){for(int j=0;j<matrixLabels.size();j++)text.append(j+1).append(". ").append(matrixLabels.get(j)).append(" → ").append(String.format(java.util.Locale.ROOT,"%.2f",v.scenarioScores.get(j))).append('\n');text.append('\n');}
                    int line=1;for(int row:v.rows){JSONObject command=pool.get(row);selected.put(command);text.append(line++).append(". ").append(AiScenarioTools.label(command)).append('\n');}
                    new AlertDialog.Builder(activity).setTitle("Вариант AI").setMessage(text.toString())
                            .setNegativeButton("Назад",(back,w)->showOptimizerResults(pool,result,matrixLabels))
                            .setPositiveButton("Сохранить отдельным",(save,w)->promptSaveNewScenario(activeScenarioName()+" — оптимизация",selected,null)).show();
                }).setNegativeButton("Закрыть",null).show();
    }

    private void showScenarioDiff() {
        List<Scenario> alternatives=new ArrayList<>();
        for(Scenario scenario:scenarios)if(!scenario.id.equals(activeScenarioId))alternatives.add(scenario);
        if(alternatives.isEmpty()){status.accept("Создайте ещё один сценарий для сравнения.");return;}
        final String profile=activeProfile();
        final JSONArray before=currentScriptSnapshot();
        final String beforeName=activeScenarioName();
        String[] labels=new String[alternatives.size()];
        for(int i=0;i<labels.length;i++)labels[i]=alternatives.get(i).name;
        new AlertDialog.Builder(activity).setTitle("Сравнить с сохранённым сценарием").setItems(labels,(d,index)->{
            try{
                if(!profile.equals(activeProfile()))throw new IllegalStateException("Профиль изменился; начните сравнение снова.");
                Scenario other=alternatives.get(index);
                String storageKey="default".equals(other.id)?"ai_script":"ai_scenario_"+other.id;
                JSONArray after=new JSONArray(preferences.getString(PROFILE_PREFERENCES,preferences.profileKey(profile,storageKey),"[]"));
                List<AiScenarioTools.Change> changes=AiScenarioTools.compare(before,after);
                int same=0,added=0,removed=0;
                StringBuilder diff=new StringBuilder();
                for(AiScenarioTools.Change change:changes){
                    switch(change.kind){
                        case MATCH:same++;diff.append("= ").append(change.before).append(" → ").append(change.after);break;
                        case ADDED:added++;diff.append("+ ").append(change.after);break;
                        default:removed++;diff.append("− ").append(change.before);
                    }
                    diff.append(": ").append(change.label).append('\n');
                }
                String result=beforeName+" → "+other.name+"\nСовпало по порядку: "+same+" • Добавлено: "+added+" • Убрано: "+removed
                        +"\nПерестановка может отображаться как удаление и добавление. Это структурное сравнение, не оценка эффективности.\n\n"+diff;
                new AlertDialog.Builder(activity).setTitle("Различия сценариев").setMessage(result)
                        .setNegativeButton("Закрыть",null).setPositiveButton("Копировать",(dialog,which)->copyText("Сравнение AI",result)).show();
            }catch(Exception error){status.accept("Не удалось сравнить: "+error.getMessage());}
        }).setNegativeButton("Отмена",null).show();
    }

    private void showBulkPaste(){
        if(catalogLoadError!=null){status.accept(catalogLoadError);return;}
        final String profile=activeProfile(),scenario=activeScenarioId;
        LinearLayout root=new LinearLayout(activity);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(14),dp(6),dp(14),dp(8));
        TextView hint=new TextView(activity);hint.setText("Вставьте весь ИИ: None → Set Maximum Power, C001 A035, таблицу или проверенный JSON. Строки сохраняются по порядку. Максимум 50 в одном сценарии.");root.addView(hint);
        EditText input=new EditText(activity);input.setHint("Вставьте весь текст ИИ");input.setContentDescription("Текст ИИ для пакетного импорта");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setMinLines(4);input.setMaxLines(8);root.addView(input);
        Button paste=addButton(root,"Прочитать буфер обмена");
        Spinner roomChoice=new Spinner(activity);
        List<JSONObject> contexts=new ArrayList<>();List<String> labels=new ArrayList<>();
        contexts.add(null);labels.add("Без привязки к отсеку");
        JSONObject snapshot=shipSnapshotSupplier==null?null:shipSnapshotSupplier.get();
        JSONArray placed=snapshot==null?null:snapshot.optJSONArray("rooms");
        String layout=snapshot==null?"":snapshot.optString("layout_id","");
        Map<String,Integer> counts=RoomIdentity.counts(placed);
        Set<String> groupKeys=new HashSet<>();
        if(placed!=null)for(int i=0;i<placed.length();i++){
            JSONObject room=placed.optJSONObject(i);if(room==null||room.optInt("level",0)<1||room.optString("name").isEmpty())continue;
            try{
                String name=room.optString("name");int level=room.optInt("level");String instance=room.optString("instance_id","");
                JSONObject context=new JSONObject().put("room_name",name).put("room_level",level);
                String groupKey=name.toLowerCase(java.util.Locale.ROOT)+"|"+level;
                if(groupKeys.add(groupKey)){
                    contexts.add(new JSONObject(context.toString()));labels.add(name+" Lv"+level+" — все однотипные");
                }
                if(RoomIdentity.valid(layout)&&RoomIdentity.valid(instance)&&counts.getOrDefault(instance,0)==1){
                    context.put("room_layout_id",layout).put("room_instance_id",instance);
                    contexts.add(context);labels.add(name+" Lv"+level+" ("+room.optInt("x")+","+room.optInt("y")+")");
                }
            }catch(JSONException invalid){/* malformed context is not fabricated */}
        }
        roomChoice.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,labels));
        if(!selectedRoomContext.isEmpty()&&selectedRoomLevel>0)for(int j=1;j<contexts.size();j++){
            JSONObject c=contexts.get(j);if(c.optString("room_name").equalsIgnoreCase(selectedRoomContext)&&c.optInt("room_level")==selectedRoomLevel&&
                (selectedRoomInstanceId.isEmpty()?!RoomIdentity.hasBinding(c):selectedRoomInstanceId.equals(c.optString("room_instance_id"))&&selectedLayoutId.equals(c.optString("room_layout_id")))){roomChoice.setSelection(j);break;}
        }
        root.addView(roomChoice);
        TextView preview=new TextView(activity);preview.setTextIsSelectable(true);root.addView(preview);
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);scroll.addView(root);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Импорт сценария из текста").setView(scroll).setNegativeButton("Закрыть",null)
            .setNeutralButton("Новый сценарий",null).setPositiveButton("Добавить все",null).create();
        final AiBulkTextImport.Result[] parsed={null};
        Runnable refresh=()->{
            parsed[0]=AiBulkTextImport.parse(input.getText().toString(),conditionEntries,actionEntries,researchFilterActive?availableResearchSnapshot():null);
            StringBuilder text=new StringBuilder();
            if(parsed[0].complete()){
                text.append("Распознано: ").append(parsed[0].rows.length()).append(" строк.\n");
                Set<String> prior=new HashSet<>();Map<String,Set<String>> byCondition=new LinkedHashMap<>();int repeated=0;for(int i=0;i<parsed[0].rows.length();i++){
                    JSONObject row=parsed[0].rows.optJSONObject(i);if(!prior.add(row.optString("condition_code")+"|"+row.optString("action_code")))repeated++;
                    byCondition.computeIfAbsent(row.optString("condition_code"),unused->new HashSet<>()).add(row.optString("action_code"));
                    text.append(i+1).append(". ").append(AiScenarioTools.label(row)).append('\n');
                }
                long multiple=byCondition.values().stream().filter(a->a.size()>1).count();if(multiple>0)text.append("Условий с разными действиями: ").append(multiple).append(" (проверьте порядок).\n");
                if(repeated>0)text.append("Повторяющихся пар: ").append(repeated).append(" (порядок сохранён).\n");
                text.append("Проверены точные имена и исследования; совместимость в бою отдельно.");
                if(currentScript.length()+parsed[0].rows.length()>AiScenarioTools.MAX_IMPORT_ROWS)text.append("\nВ текущем сценарии не хватает места — создайте отдельный.");
            }else{
                text.append("Исправьте ошибки; ничего не будет добавлено.\n");
                for(String error:parsed[0].errors)text.append("• ").append(error).append('\n');
            }
            preview.setText(text.toString());
            if(dialog.isShowing()){
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(parsed[0].complete()&&currentScript.length()+parsed[0].rows.length()<=AiScenarioTools.MAX_IMPORT_ROWS);
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(parsed[0].complete());
            }
        };
        android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int before,int c){handler.removeCallbacks(refresh);handler.postDelayed(refresh,150);}
            public void afterTextChanged(android.text.Editable e){}
        });
        Runnable readClipboard=()->{
            try{android.content.ClipboardManager clipboard=(android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                android.content.ClipData clip=clipboard==null?null:clipboard.getPrimaryClip();
                CharSequence text=clip==null||clip.getItemCount()==0?null:clip.getItemAt(0).getText();
                if(text!=null){if(text.length()>AiBulkTextImport.MAX_CHARS){preview.setText("Текст слишком большой.");return;}input.setText(text);}
                else preview.setText("Буфер не содержит текст — вставьте ИИ в поле.");
            }catch(Exception invalid){preview.setText("Вставьте текст вручную.");}
        };
        paste.setOnClickListener(v->readClipboard.run());
        java.util.function.Function<JSONArray,JSONArray> bind=rows->{
            try{
                JSONArray copy=new JSONArray(rows.toString());JSONObject context=contexts.get(roomChoice.getSelectedItemPosition());
                if(context!=null)for(int j=0;j<copy.length();j++){JSONObject row=copy.getJSONObject(j);
                    row.put("room_name",context.optString("room_name")).put("room_level",context.optInt("room_level"));
                    if(RoomIdentity.validBinding(context))row.put("room_layout_id",context.optString("room_layout_id")).put("room_instance_id",context.optString("room_instance_id"));
                }
                return copy;
            }catch(JSONException e){throw new IllegalArgumentException(e);}
        };
        dialog.setOnDismissListener(d->handler.removeCallbacks(refresh));
        dialog.setOnShowListener(d->{
            refresh.run();readClipboard.run();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    refresh.run();
                    if(!profile.equals(activeProfile())||!scenario.equals(activeScenarioId)){preview.setText("Профиль или сценарий изменился; откройте импорт заново.");return;}
                    if(!parsed[0].complete()||currentScript.length()+parsed[0].rows.length()>AiScenarioTools.MAX_IMPORT_ROWS)return;
                    JSONArray all=new JSONArray(currentScript.toString());JSONArray imported=bind.apply(parsed[0].rows);
                    for(int i=0;i<imported.length();i++)all.put(imported.getJSONObject(i));
                    currentScript=all;persistAiScript();renderAiScript();dialog.dismiss();status.accept("Добавлено сразу "+imported.length()+" строк ИИ.");
                }catch(Exception error){preview.setText("Не удалось сохранить: "+error.getMessage());}
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                try{
                    refresh.run();if(!profile.equals(activeProfile())||!parsed[0].complete())return;
                    JSONArray imported=bind.apply(parsed[0].rows);
                    String base="Импорт ИИ — "+imported.length()+" строк",name=base;
                    Set<String> used=new HashSet<>();for(Scenario existing:scenarios)used.add(existing.name.toLowerCase(java.util.Locale.ROOT));
                    for(int j=2;used.contains(name.toLowerCase(java.util.Locale.ROOT));j++)name=base+" ("+j+")";
                    dialog.dismiss();promptSaveNewScenario(name,imported,null);
                }catch(Exception error){preview.setText("Не удалось создать сценарий: "+error.getMessage());}
            });
        });
        dialog.show();
    }

    void importReviewedJson(String raw,Runnable onCreated) {
        if(catalogLoadError!=null){status.accept(catalogLoadError);return;}
        final String profile=activeProfile();
        try{
            JSONArray prepared=AiScenarioTools.prepareImport(raw,conditionEntries,actionEntries,
                    researchFilterActive?availableResearchSnapshot():null);
            StringBuilder preview=new StringBuilder("Будет создан отдельный сценарий из "+prepared.length()+" строк. Проверьте соответствие скриншоту. Старые сценарии не будут изменены. Контекст комнаты и игровое поведение не подтверждаются.\n\n");
            for(int i=0;i<prepared.length();i++)preview.append(i+1).append(". ").append(AiScenarioTools.label(prepared.optJSONObject(i))).append('\n');
            new AlertDialog.Builder(activity).setTitle("Проверить импорт AI").setMessage(preview.toString())
                    .setNegativeButton("Отмена",null).setPositiveButton("Создать сценарий",(d,w)->{
                        if(!profile.equals(activeProfile())){status.accept("Профиль изменился. Проверьте данные заново.");return;}
                        promptSaveNewScenario("Скриншот AI",prepared,onCreated);
                    }).show();
        }catch(Exception error){status.accept("Импорт не выполнен: "+error.getMessage());}
    }

    /** Save selected modeled variants under new names/IDs without changing the original or active selection. */
    void saveSearchSelections(Map<String,JSONArray> choices)throws JSONException{
        if(choices==null||choices.isEmpty()||choices.size()>10)throw new IllegalArgumentException("Выберите 1–10 вариантов.");
        String profile=activeProfile();Set<String> used=new HashSet<>();
        for(Scenario existing:scenarios)used.add(existing.name.toLowerCase(java.util.Locale.ROOT));
        Map<String,JSONArray> prepared=new LinkedHashMap<>();
        for(Map.Entry<String,JSONArray> entry:choices.entrySet()){
            JSONArray rows=entry.getValue();
            if(rows==null||rows.length()<1||rows.length()>AiScenarioTools.MAX_IMPORT_ROWS)throw new IllegalArgumentException("Неверный размер сценария.");
            String root=entry.getKey(),name=root;int suffix=2;
            while(!used.add(name.toLowerCase(java.util.Locale.ROOT)))name=root+" ("+(suffix++)+")";
            prepared.put(name,new JSONArray(rows.toString()));
        }
        for(Map.Entry<String,JSONArray> entry:prepared.entrySet()){
            String id=UUID.randomUUID().toString();
            preferences.putString(PROFILE_PREFERENCES,preferences.profileKey(profile,"ai_scenario_"+id),entry.getValue().toString());
            scenarios.add(new Scenario(id,entry.getKey()));
        }
        persistScenarioList();refreshScenarioSelector();
        status.accept("Сохранено отдельных вариантов: "+prepared.size()+". Исходный сценарий не изменён.");
    }

    private void promptSaveNewScenario(String proposedName,JSONArray rows,Runnable onCreated){
        final String profile=activeProfile();
        if(rows.length()>AiScenarioTools.MAX_IMPORT_ROWS){status.accept("Сценарий превышает 50 строк. Сократите его перед копированием.");return;}
        EditText name=new EditText(activity);name.setSingleLine(true);name.setText(proposedName);name.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Новый сценарий, "+rows.length()+" строк")
                .setView(name).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String title=name.getText().toString().trim();
            if(!profile.equals(activeProfile())){dialog.dismiss();status.accept("Профиль изменился.");return;}
            if(title.isEmpty()){name.setError("Укажите название");return;}
            for(Scenario scenario:scenarios)if(scenario.name.equalsIgnoreCase(title)){name.setError("Сценарий с таким названием существует");return;}
            try{
                JSONArray savedRows=new JSONArray(rows.toString());
                String id=UUID.randomUUID().toString();
                // Persist under a fresh UUID. The previous script remains untouched.
                preferences.putString(PROFILE_PREFERENCES,preferences.profileKey(profile,"ai_scenario_"+id),savedRows.toString());
                scenarios.add(new Scenario(id,title));
                persistScenarioList();
                activeScenarioId=id;
                currentScript=savedRows;selectedRoomContext="";selectedRoomLevel=0;selectedLayoutId="";selectedRoomInstanceId="";
                preferences.putString(PROFILE_PREFERENCES,preferences.profileKey(profile,"active_ai_scenario"),id);
                loadAiScript();refreshScenarioSelector();renderAiScript();dialog.dismiss();
                status.accept("Создан отдельный сценарий «"+title+"».");
                if(onCreated!=null)onCreated.run();
            }catch(Exception error){name.setError("Не удалось сохранить: "+error.getMessage());}
        }));
        dialog.show();
    }

    private void copyScript() {
        StringBuilder content = new StringBuilder();
        for (int i=0;i<currentScript.length();i++) {
            JSONObject row = currentScript.optJSONObject(i);
            if (row == null) { content.append(i+1).append(". [повреждённая строка]\n"); continue; }
            content.append(i+1).append(". ").append(row.optString("condition_name", row.optString("condition_name_ru","?")))
                    .append(" -> ").append(row.optString("action_name",row.optString("action_name_ru","?"))).append('\n');
        }
        copyText("Сценарий AI", content.toString());
        status.accept("Сценарий скопирован без внутренних идентификаторов.");
    }

    private void copyText(String title, String text) {
        android.content.ClipboardManager clipboard=(android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText(title,text));
    }

    /** An explicit thought experiment: no game-state inference, no effects. */
    private void showSchedulePreview() {
        final JSONArray script = currentScriptSnapshot();
        if (script.length()==0 || script.length()>AiSchedulePreview.MAX_ROWS) {
            status.accept("Для проверки по тикам нужен сценарий от 1 до 50 строк."); return;
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16),dp(8),dp(16),dp(16));
        scroll.addView(page);
        TextView hint = new TextView(activity);
        hint.setText("Модель по наблюдениям пользователя: одна строка за тик, затем следующая, по кругу. Задайте истинность условия и допустимость действия вручную; состояния фиксированы на весь прогон. Это не эмулятор игры, урон и последствия действий не рассчитываются.");
        hint.setTextColor(UiStyle.MUTED);
        page.addView(hint);
        EditText tickInput = new EditText(activity);
        tickInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        tickInput.setText(String.valueOf(Math.min(500,script.length()*3)));
        tickInput.setHint("Число тиков 1–500");
        page.addView(tickInput);
        List<Spinner> truths=new ArrayList<>(), validities=new ArrayList<>();
        for(int i=0;i<script.length();i++){
            JSONObject row=script.optJSONObject(i);
            TextView label=new TextView(activity);
            label.setText((i+1)+". "+(row==null?"Повреждённая строка":row.optString("condition_name_ru",row.optString("condition_name"))+" → "+row.optString("action_name_ru",row.optString("action_name"))));
            label.setPadding(0,dp(10),0,dp(3)); page.addView(label);
            LinearLayout controls=new LinearLayout(activity);
            Spinner truth=new Spinner(activity),validity=new Spinner(activity);
            truth.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,new String[]{"Условие: неизвестно","Ложь","Истина"}));
            validity.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,new String[]{"Действие: неизвестно","Недопустимо","Допустимо"}));
            if(row==null){truth.setEnabled(false);validity.setEnabled(false);}
            controls.addView(truth,new LinearLayout.LayoutParams(0,-2,1));
            controls.addView(validity,new LinearLayout.LayoutParams(0,-2,1));
            page.addView(controls);truths.add(truth);validities.add(validity);
        }
        AlertDialog dialog=new AlertDialog.Builder(activity)
                .setTitle("Предварительная проверка тиков")
                .setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Проверить",null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final int ticks;
            try { ticks=Integer.parseInt(tickInput.getText().toString()); if(ticks<1||ticks>AiSchedulePreview.MAX_TICKS)throw new NumberFormatException(); }
            catch (NumberFormatException error){tickInput.setError("Введите 1–500");return;}
            List<AiSchedulePreview.Row> assumptionRows=new ArrayList<>();
            for(int i=0;i<script.length();i++) assumptionRows.add(new AiSchedulePreview.Row(
                    AiSchedulePreview.Truth.values()[truths.get(i).getSelectedItemPosition()],
                    AiSchedulePreview.Validity.values()[validities.get(i).getSelectedItemPosition()]));
            List<AiSchedulePreview.Step> steps=AiSchedulePreview.run(assumptionRows,ticks);
            int would=0,unknown=0,skipped=0;
            StringBuilder trace=new StringBuilder();
            for(AiSchedulePreview.Step step:steps){
                String outcome;
                switch(step.outcome){
                    case WOULD_EXECUTE: would++;outcome="выполнилась бы";break;
                    case CONDITION_FALSE: skipped++;outcome="условие ложно";break;
                    case ACTION_INVALID: skipped++;outcome="действие недопустимо";break;
                    case ACTION_UNKNOWN: unknown++;outcome="допустимость неизвестна";break;
                    default: unknown++;outcome="условие неизвестно";
                }
                trace.append("Тик ").append(step.tick).append(" · строка ").append(step.line).append(" · ").append(outcome).append('\n');
            }
            String summary="Модель: одна строка за тик, циклически; заданные состояния не изменяются.\nТиков: "+ticks+" • условно выполнено: "+would+" • пропущено: "+skipped+" • неизвестно: "+unknown+"\n\n";
            dialog.dismiss();
            new AlertDialog.Builder(activity).setTitle("Результат проверки")
                    .setMessage(summary+trace).setNegativeButton("Закрыть",null)
                    .setPositiveButton("Копировать",(d,w)->copyText("AI: тики",summary+trace)).show();
        }));
        dialog.show();
    }

    private void clearAiScript() {
        currentScript = new JSONArray(); persistAiScript(); renderAiScript();
        status.accept("Локальный сценарий ИИ очищен для профиля «" + activeProfile() + "».");
    }

    private void renderAiScript() {
        rulesSummary.setText("Профиль: " + activeProfile() + " • Сценарий: " + activeScenarioName()
                + "\nКоманд: " + currentScript.length() + " / 50"
                + (catalogLoadError == null ? "" : "\n" + catalogLoadError));
        commandList.removeAllViews();
        for (int i = 0; i < currentScript.length(); i++) {
            final int index = i;
            JSONObject command = currentScript.optJSONObject(i);
            if (command == null) continue;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(UiStyle.rounded(row, UiStyle.SURFACE, UiStyle.BORDER));
            TextView description = new TextView(activity);
            description.setText((i + 1) + ". "
                    + command.optString("condition_name_ru", command.optString("condition_name"))
                    + " → " + command.optString("action_name_ru", command.optString("action_name"))
                    + " [" + command.optString("room_name", "отсек не задан") + "]");
            row.addView(description);
            LinearLayout actions = new LinearLayout(activity);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            Button up = addInlineButton(actions, "↑");
            up.setEnabled(i > 0);
            up.setOnClickListener(view -> moveCommand(index, -1));
            Button down = addInlineButton(actions, "↓");
            down.setEnabled(i < currentScript.length() - 1);
            down.setOnClickListener(view -> moveCommand(index, 1));
            Button remove = addInlineButton(actions, "Удалить");
            remove.setOnClickListener(view -> removeCommand(index));
            row.addView(actions);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
            params.setMargins(0,dp(5),0,dp(3));
            commandList.addView(row,params);
        }
    }

    private Button addInlineButton(LinearLayout parent, String label) {
        Button button = new Button(activity);
        button.setText(label);
        UiStyle.button(button, false);
        button.setMinHeight(dp(44));
        button.setGravity(Gravity.CENTER);
        parent.addView(button, new LinearLayout.LayoutParams(0, -2, 1f));
        return button;
    }

    private void removeCommand(int index) {
        if (index < 0 || index >= currentScript.length()) return;
        currentScript.remove(index);
        persistAiScript();
        renderAiScript();
        status.accept("Команда " + (index + 1) + " удалена.");
    }

    private void moveCommand(int index, int direction) {
        int target = index + direction;
        if (index < 0 || target < 0 || target >= currentScript.length()) return;
        try {
            Object current = currentScript.get(index);
            Object other = currentScript.get(target);
            currentScript.put(target, current);
            currentScript.put(index, other);
            persistAiScript();
            renderAiScript();
            status.accept("Порядок команд обновлён.");
        } catch (JSONException error) {
            status.accept("Не удалось переставить команду: " + error.getMessage());
        }
    }

    private void persistAiScript() {
        preferences.putString(PROFILE_PREFERENCES,
                preferences.profileKey(activeProfile(), activeScriptStorageKey()), currentScript.toString());
    }

    Map<String, String> scenarioDescriptors() {
        Map<String, String> result = new LinkedHashMap<>();
        String profile = activeProfile();
        for (Scenario scenario : scenarios) {
            String key=exactScenarioKey(profile,scenario.id,readScenarioScript(profile,scenario.id));
            if(!"default".equals(scenario.id))result.put(StrategyAnalyzer.legacyNamedScenarioKey(profile,scenario.id),
                        scenario.name+" (версия неизвестна)");
            result.put(key, scenario.name);
        }
        return result;
    }

    Map<String,JSONArray> scenarioSnapshots(){
        Map<String,JSONArray> result=new LinkedHashMap<>();String p=activeProfile();
        for(Scenario scenario:scenarios){JSONArray rows=readScenarioScript(p,scenario.id);if(rows.length()>0)result.put(scenario.name,rows);}
        return result;
    }

    private JSONArray readScenarioScript(String profile, String scenarioId) {
        String raw = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(profile,"default".equals(scenarioId)?"ai_script":"ai_scenario_"+scenarioId), "[]");
        try { return new JSONArray(raw); } catch (JSONException error) { return new JSONArray(); }
    }

    private List<StrategyAnalyzer.Rule> rulesFromScript(JSONArray script) {
        List<StrategyAnalyzer.Rule> rules = new ArrayList<>();
        for (int i = 0; i < script.length(); i++) {
            JSONObject command = script.optJSONObject(i);
            if (command != null) rules.add(new StrategyAnalyzer.Rule(
                    command.optString("condition_code"), command.optString("condition_name_ru", command.optString("condition_name")),
                    command.optString("action_code"), command.optString("action_name_ru", command.optString("action_name"))));
        }
        return rules;
    }

    private String activeScriptStorageKey() {
        return "default".equals(activeScenarioId) ? "ai_script" : "ai_scenario_" + activeScenarioId;
    }

    private String activeScenarioName() {
        for (Scenario scenario : scenarios) if (scenario.id.equals(activeScenarioId)) return scenario.name;
        return "Основной";
    }

    private void loadScenarioList() {
        scenarios.clear();
        scenarios.add(new Scenario("default", "Основной"));
        String raw = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(activeProfile(), "ai_scenarios"), "[]");
        try {
            JSONArray saved = new JSONArray(raw);
            for (int i = 0; i < saved.length(); i++) {
                JSONObject item = saved.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", "").trim();
                String name = item.optString("name", "").trim();
                if (id.isEmpty() || name.isEmpty() || "default".equals(id)) continue;
                scenarios.add(new Scenario(id, name));
            }
        } catch (JSONException error) {
            status.accept("Не удалось прочитать список сценариев: " + error.getMessage());
        }
        activeScenarioId = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(activeProfile(), "active_ai_scenario"), "default");
        boolean exists = false;
        for (Scenario scenario : scenarios) if (scenario.id.equals(activeScenarioId)) exists = true;
        if (!exists) activeScenarioId = "default";
        refreshScenarioSelector();
    }

    private void refreshScenarioSelector() {
        if (scenarioSelector == null) return;
        List<String> labels = new ArrayList<>();
        int selected = 0;
        for (int i = 0; i < scenarios.size(); i++) {
            Scenario scenario = scenarios.get(i);
            labels.add(scenario.name);
            if (scenario.id.equals(activeScenarioId)) selected = i;
        }
        refreshingScenarioSelector = true;
        scenarioSelector.setAdapter(new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_dropdown_item, labels));
        scenarioSelector.setSelection(selected);
        refreshingScenarioSelector = false;
    }

    private void promptCreateScenario() {
        EditText nameInput = new EditText(activity);
        nameInput.setSingleLine(true);
        nameInput.setHint("Например: Щит и ремонт");
        new AlertDialog.Builder(activity).setTitle("Новый сценарий ИИ")
                .setView(nameInput).setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) { status.accept("Укажите название сценария."); return; }
                    for (Scenario scenario : scenarios) {
                        if (scenario.name.equalsIgnoreCase(name)) {
                            status.accept("Сценарий с таким названием уже существует."); return;
                        }
                    }
                    String id = UUID.randomUUID().toString();
                    scenarios.add(new Scenario(id, name));
                    persistScenarioList();
                    activeScenarioId = id;
                    preferences.putString(PROFILE_PREFERENCES,
                            preferences.profileKey(activeProfile(), "active_ai_scenario"), id);
                    currentScript = new JSONArray();
                    persistAiScript();
                    refreshScenarioSelector();
                    renderAiScript();
                    status.accept("Создан пустой сценарий «" + name + "».");
                }).show();
    }

    private void persistScenarioList() {
        JSONArray array = new JSONArray();
        for (Scenario scenario : scenarios) {
            if ("default".equals(scenario.id)) continue;
            JSONObject item = new JSONObject();
            try { item.put("id", scenario.id); item.put("name", scenario.name); array.put(item); }
            catch (JSONException error) { status.accept("Не удалось сохранить сценарии: " + error.getMessage()); return; }
        }
        preferences.putString(PROFILE_PREFERENCES,
                preferences.profileKey(activeProfile(), "ai_scenarios"), array.toString());
    }

    private static final class Scenario {
        final String id; final String name;
        Scenario(String id, String name) { this.id = id; this.name = name; }
    }

    private String activeProfile() {
        return preferences.getString(PROFILE_PREFERENCES, "active_profile", "Мой профиль");
    }
    private JSONObject createAiCommand(JSONObject condition, JSONObject action) throws JSONException {
        JSONObject command = new JSONObject();
        command.put("room_name", selectedRoomContext);
        if (selectedRoomLevel > 0) command.put("room_level", selectedRoomLevel);
        if(RoomIdentity.valid(selectedLayoutId)&&RoomIdentity.valid(selectedRoomInstanceId))
            command.put("room_layout_id",selectedLayoutId).put("room_instance_id",selectedRoomInstanceId);
        command.put("condition_code", condition.optString("id"));
        command.put("condition_name", condition.optString("name_en"));
        command.put("condition_name_ru", condition.optString("name_ru"));
        command.put("condition_research", condition.optString("required_research_ru", ""));
        command.put("condition_semantics_verified", condition.optString("semantics_verified", "no"));
        command.put("action_code", action.optString("id"));
        command.put("action_name", action.optString("name_en"));
        command.put("action_name_ru", action.optString("name_ru"));
        command.put("action_research", action.optString("required_research_ru", ""));
        command.put("action_semantics_verified", action.optString("semantics_verified", "no"));
        return command;
    }
    private void addHeading(LinearLayout page, String value) {
        TextView heading = new TextView(activity); heading.setText(value); heading.setTextSize(20);
        heading.setPadding(0, dp(18), 0, dp(8)); page.addView(heading);
    }
    private Button addButton(LinearLayout page, String value) {
        Button button = new Button(activity); button.setText(value); UiStyle.button(button,false); button.setMinHeight(dp(48)); page.addView(button); return button;
    }
    private int dp(int value) { return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f); }
}
