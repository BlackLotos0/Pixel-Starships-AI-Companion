package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    private JSONArray currentScript = new JSONArray();
    private AiRuleCatalog catalog = new AiRuleCatalog(Collections.emptyList());

    AiEditorController(Activity activity, AppPreferencesStore preferences, Consumer<String> status) {
        this.activity = activity; this.preferences = preferences; this.status = status;
    }

    LinearLayout createView() {
        LinearLayout page = new LinearLayout(activity); page.setOrientation(LinearLayout.VERTICAL);
        addHeading(page, "Конструктор ИИ");
        conditionSelector = addAutocomplete(page, "Условие из каталога игры");
        actionSelector = addAutocomplete(page, "Действие из каталога игры");
        Button append = addButton(page, "Добавить выбранную команду");
        append.setOnClickListener(view -> appendAiCommand());
        rulesSummary = new TextView(activity); rulesSummary.setPadding(0, dp(8), 0, dp(8)); page.addView(rulesSummary);
        commandList = new LinearLayout(activity); commandList.setOrientation(LinearLayout.VERTICAL); page.addView(commandList);
        Button clear = addButton(page, "Очистить сценарий ИИ");
        clear.setOnClickListener(view -> clearAiScript());
        loadAiCatalog(); loadAiScript(); renderAiScript();
        return page;
    }

    AiRuleCatalog getCatalog() { return catalog; }

    void onProfileChanged() { loadAiScript(); renderAiScript(); }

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

    String currentScriptKey() { return StrategyAnalyzer.scenarioKey(getRules()); }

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
            List<String> conditions = new ArrayList<>(), actions = new ArrayList<>();
            List<AiRuleCatalog.Entry> entries = new ArrayList<>();
            for (int i = 0; i < commands.length(); i++) {
                JSONObject entry = commands.getJSONObject(i);
                String kind = entry.optString("kind", ""), code = entry.optString("id", "");
                String english = entry.optString("name_en", "").trim(), russian = entry.optString("name_ru", "").trim();
                if ((!"condition".equals(kind) && !"action".equals(kind)) || code.isEmpty() || english.isEmpty()) continue;
                entries.add(new AiRuleCatalog.Entry(code, kind, english, russian, entry.optString("required_research_ru", "-")));
                String display = code + " | " + english + (russian.isEmpty() || russian.equals(english) ? "" : " — " + russian);
                if ("condition".equals(kind)) { conditionEntries.put(display, entry); conditions.add(display); }
                else { actionEntries.put(display, entry); actions.add(display); }
            }
            catalog = new AiRuleCatalog(entries);
            conditionSelector.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_dropdown_item_1line, conditions));
            actionSelector.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_dropdown_item_1line, actions));
        } catch (Exception error) {
            catalog = new AiRuleCatalog(Collections.emptyList());
            conditionSelector.setEnabled(false); actionSelector.setEnabled(false);
            rulesSummary.setText("Не удалось загрузить встроенный каталог ИИ: " + error.getMessage());
        }
    }

    private void loadAiScript() {
        String profile = activeProfile();
        String serialized = preferences.getString(PROFILE_PREFERENCES, preferences.profileKey(profile, "ai_script"), "[]");
        try { currentScript = new JSONArray(serialized); }
        catch (JSONException error) {
            currentScript = new JSONArray(); status.accept("Не удалось прочитать сценарий ИИ профиля «" + profile + "»: " + error.getMessage());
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
        rulesSummary.setText("Профиль: " + activeProfile() + "\nКоманд: " + currentScript.length());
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
                    + " [" + command.optString("condition_code") + " / "
                    + command.optString("action_code") + "]");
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
        preferences.putString(PROFILE_PREFERENCES, preferences.profileKey(activeProfile(), "ai_script"), currentScript.toString());
    }

    private String activeProfile() {
        return preferences.getString(PROFILE_PREFERENCES, "active_profile", "Мой профиль");
    }
    private JSONObject createAiCommand(JSONObject condition, JSONObject action) throws JSONException {
        JSONObject command = new JSONObject();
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
