package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.LinearLayout;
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
    private final Map<String, JSONObject> conditionEntries = new HashMap<>();
    private final Map<String, JSONObject> actionEntries = new HashMap<>();
    private AutoCompleteTextView conditionSelector;
    private AutoCompleteTextView actionSelector;
    private TextView rulesSummary;
    private JSONArray currentScript = new JSONArray();
    private AiRuleCatalog catalog = new AiRuleCatalog(Collections.emptyList());

    AiEditorController(Activity activity, Consumer<String> status) {
        this.activity = activity; this.status = status;
    }

    LinearLayout createView() {
        LinearLayout page = new LinearLayout(activity); page.setOrientation(LinearLayout.VERTICAL);
        addHeading(page, "Конструктор ИИ");
        conditionSelector = addAutocomplete(page, "Условие из каталога игры");
        actionSelector = addAutocomplete(page, "Действие из каталога игры");
        Button append = addButton(page, "Добавить выбранную команду");
        append.setOnClickListener(view -> appendAiCommand());
        rulesSummary = new TextView(activity); rulesSummary.setPadding(0, dp(8), 0, dp(8)); page.addView(rulesSummary);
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
        String serialized = activity.getSharedPreferences(PROFILE_PREFERENCES, Activity.MODE_PRIVATE)
                .getString(profileKey(profile, "ai_script"), "[]");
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
        StringBuilder text = new StringBuilder("Профиль: ").append(activeProfile())
                .append("\nКоманд: ").append(currentScript.length()).append('\n');
        for (int i = 0; i < currentScript.length(); i++) {
            JSONObject command = currentScript.optJSONObject(i); if (command == null) continue;
            text.append(i + 1).append(". ").append(command.optString("condition_name_ru", command.optString("condition_name")))
                    .append(" → ").append(command.optString("action_name_ru", command.optString("action_name")))
                    .append(" [").append(command.optString("condition_code")).append(" / ")
                    .append(command.optString("action_code")).append("]\n");
        }
        rulesSummary.setText(text.toString());
    }

    private void persistAiScript() {
        activity.getSharedPreferences(PROFILE_PREFERENCES, Activity.MODE_PRIVATE).edit()
                .putString(profileKey(activeProfile(), "ai_script"), currentScript.toString()).apply();
    }

    private String activeProfile() {
        return activity.getSharedPreferences(PROFILE_PREFERENCES, Activity.MODE_PRIVATE)
                .getString("active_profile", "Мой профиль");
    }
    private static String profileKey(String profile, String key) {
        return "profile:" + profile.trim().toLowerCase(Locale.ROOT) + ":" + key;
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
