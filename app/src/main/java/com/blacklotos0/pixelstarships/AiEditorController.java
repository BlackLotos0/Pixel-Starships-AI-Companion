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
import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Locale;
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
    private final Map<String, JSONObject> conditionEntries = new HashMap<>();
    private final Map<String, JSONObject> actionEntries = new HashMap<>();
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
    private String selectedRoomContext = "";
    private int selectedRoomLevel = 0;
    private JSONArray currentScript = new JSONArray();
    private AiRuleCatalog catalog = new AiRuleCatalog(Collections.emptyList());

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
        conditionSelector = addAutocomplete(page, "Условие из каталога игры");
        actionSelector = addAutocomplete(page, "Действие из каталога игры");
        Button append = addButton(page, "Добавить выбранную команду");
        append.setOnClickListener(view -> appendAiCommand());
        rulesSummary = new TextView(activity); rulesSummary.setPadding(0, dp(8), 0, dp(8)); page.addView(rulesSummary);
        commandList = new LinearLayout(activity); commandList.setOrientation(LinearLayout.VERTICAL); page.addView(commandList);
        Button clear = addButton(page, "Очистить сценарий ИИ");
        clear.setOnClickListener(view -> clearAiScript());
        loadScenarioList();
        loadAiCatalog(); loadAiScript(); renderAiScript();
        return page;
    }

    AiRuleCatalog getCatalog() { return catalog; }

    Map<String, JSONObject> conditionEntriesSnapshot() {
        return Collections.unmodifiableMap(new HashMap<>(conditionEntries));
    }

    Map<String, JSONObject> actionEntriesSnapshot() {
        return Collections.unmodifiableMap(new HashMap<>(actionEntries));
    }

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

    String currentScriptKey() {
        return "default".equals(activeScenarioId)
                ? StrategyAnalyzer.scenarioKey(getRules())
                : StrategyAnalyzer.namedScenarioKey(activeProfile(), activeScenarioId, getRules());
    }

    private AutoCompleteTextView addAutocomplete(LinearLayout page, String label) {
        TextView caption = new TextView(activity); caption.setText(label);
        caption.setPadding(0, dp(8), 0, dp(2)); page.addView(caption);
        AutoCompleteTextView field = new AutoCompleteTextView(activity);
        field.setThreshold(1); field.setSingleLine(true); field.setHint("Начните вводить название");
        page.addView(field); return field;
    }

    private void loadAiCatalog() {
        try (InputStream input = activity.getAssets().open(ASSET)) {
            byte[] data = readBounded(input, 2 * 1024 * 1024);
            JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));
            JSONArray commands = root.getJSONArray("commands");
            List<AiRuleCatalog.Entry> entries = new ArrayList<>();
            for (int i = 0; i < commands.length(); i++) {
                JSONObject entry = commands.getJSONObject(i);
                String kind = entry.optString("kind", ""), code = entry.optString("id", "");
                String english = entry.optString("name_en", "").trim(), russian = entry.optString("name_ru", "").trim();
                if ((!"condition".equals(kind) && !"action".equals(kind)) || code.isEmpty() || english.isEmpty()) continue;
                entries.add(new AiRuleCatalog.Entry(code, kind, english, russian, entry.optString("required_research_ru", "-")));
                String display = english + (russian.isEmpty() || russian.equals(english) ? "" : " — " + russian);
                String requiredResearch = entry.optString("required_research_ru", "-").trim();
                if (!requiredResearch.isEmpty() && !"-".equals(requiredResearch)) researchOptions.add(requiredResearch);
                if ("condition".equals(kind)) conditionEntries.put(display, entry);
                else actionEntries.put(display, entry);
            }
            catalog = new AiRuleCatalog(entries);
            loadResearchFilter();
            updateCommandSuggestions();
        } catch (Exception error) {
            catalog = new AiRuleCatalog(Collections.emptyList());
            conditionSelector.setEnabled(false); actionSelector.setEnabled(false);
            rulesSummary.setText("Не удалось загрузить встроенный каталог ИИ: " + error.getMessage());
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
        selectedRoomContext = "";
        selectedRoomLevel = 0;
        if (currentScript.length() > 0) {
            JSONObject first = currentScript.optJSONObject(0);
            String candidateRoom = first == null ? "" : first.optString("room_name", "").trim();
            int candidateLevel = first == null ? 0 : first.optInt("room_level", 0);
            boolean sameContext = !candidateRoom.isEmpty() && candidateLevel > 0;
            for (int i = 1; sameContext && i < currentScript.length(); i++) {
                JSONObject row = currentScript.optJSONObject(i);
                sameContext = row != null && candidateRoom.equalsIgnoreCase(row.optString("room_name", "").trim())
                        && candidateLevel == row.optInt("room_level", 0);
            }
            if (sameContext) { selectedRoomContext = candidateRoom; selectedRoomLevel = candidateLevel; }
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
        int position = templateSelector == null ? -1 : templateSelector.getSelectedItemPosition();
        if (position < 0 || position >= templates.size()) return;
        AiTemplate template = templates.get(position);
        new AlertDialog.Builder(activity).setTitle("Применить шаблон?")
                .setMessage("Источник: пользовательская расшифровка игрового скриншота. Шаблон относится только к "
                        + template.room + " Lv" + template.level + ". Совместимость на других отсеках и уровнях не подтверждена. "
                        + (template.note.isEmpty() ? "" : template.note + " ")
                        + "Строки будут добавлены в конец текущего сценария.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Добавить строки", (dialog, which) -> {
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
        for (JSONObject entry : entries.values()) {
            if (englishName.equals(entry.optString("name_en", "").trim())) return entry;
        }
        return null;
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
        JSONObject condition = conditionEntries.get(conditionSelector.getText().toString());
        JSONObject action = actionEntries.get(actionSelector.getText().toString());
        if (condition == null || action == null) { status.accept("Выберите условие и действие из предложенного каталога."); return; }
        try {
            currentScript.put(createAiCommand(condition, action)); persistAiScript(); renderAiScript();
            conditionSelector.setText(""); actionSelector.setText("");
            status.accept("Команда добавлена в сценарий профиля «" + activeProfile() + "».");
        } catch (JSONException error) { status.accept("Не удалось добавить команду: " + error.getMessage()); }
    }

    private void clearAiScript() {
        currentScript = new JSONArray(); persistAiScript(); renderAiScript();
        status.accept("Локальный сценарий ИИ очищен для профиля «" + activeProfile() + "».");
    }

    private void renderAiScript() {
        rulesSummary.setText("Профиль: " + activeProfile() + " • Сценарий: " + activeScenarioName()
                + "\nКоманд: " + currentScript.length());
        commandList.removeAllViews();
        for (int i = 0; i < currentScript.length(); i++) {
            final int index = i;
            JSONObject command = currentScript.optJSONObject(i);
            if (command == null) continue;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(8), dp(5), dp(8), dp(5));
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
            commandList.addView(row);
        }
    }

    private Button addInlineButton(LinearLayout parent, String label) {
        Button button = new Button(activity);
        button.setText(label);
        button.setMinHeight(dp(40));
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
            String key;
            if ("default".equals(scenario.id)) {
                String raw = preferences.getString(PROFILE_PREFERENCES,
                        preferences.profileKey(profile, "ai_script"), "[]");
                JSONArray script;
                try { script = new JSONArray(raw); } catch (JSONException error) { script = new JSONArray(); }
                key = StrategyAnalyzer.scenarioKey(rulesFromScript(script));
            } else {
                key = StrategyAnalyzer.namedScenarioKey(profile, scenario.id, rulesFromScript(
                        readScenarioScript(profile, scenario.id)));
                result.put(StrategyAnalyzer.legacyNamedScenarioKey(profile, scenario.id),
                        scenario.name + " (версия неизвестна)");
            }
            result.put(key, scenario.name);
        }
        return result;
    }

    private JSONArray readScenarioScript(String profile, String scenarioId) {
        String raw = preferences.getString(PROFILE_PREFERENCES,
                preferences.profileKey(profile, "ai_scenario_" + scenarioId), "[]");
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
    private static byte[] readBounded(InputStream stream, int maximumBytes) throws Exception {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192]; int total = 0, count;
        while ((count = stream.read(buffer)) != -1) { total += count;
            if (total > maximumBytes) throw new IllegalArgumentException("Размер каталога превышает лимит.");
            output.write(buffer, 0, count); }
        return output.toByteArray();
    }
    private void addHeading(LinearLayout page, String value) {
        TextView heading = new TextView(activity); heading.setText(value); heading.setTextSize(20);
        heading.setPadding(0, dp(18), 0, dp(8)); page.addView(heading);
    }
    private Button addButton(LinearLayout page, String value) {
        Button button = new Button(activity); button.setText(value); page.addView(button); return button;
    }
    private int dp(int value) { return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f); }
}
