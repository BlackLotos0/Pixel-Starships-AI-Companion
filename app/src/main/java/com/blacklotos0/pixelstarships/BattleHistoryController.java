package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.BattleContext;
import com.blacklotos0.pixelstarships.core.BattleHistoryProfileMatcher;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.CrewFeedback;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Date;
import java.text.DateFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns battle history persistence, outcome input and crew feedback aggregation. */
final class BattleHistoryController {
    private static final String PREFERENCES = "companion";
    private final Activity activity;
    private final MainActivity host;
    private final AppPreferencesStore preferences;
    private final Supplier<String> rulesKeySupplier;
    private final Supplier<List<CrewCandidate>> candidateSupplier;
    private final Consumer<String> resultSink;
    private final Consumer<JSONObject> trainingRecordSink;
    private android.widget.EditText playedCrewInput;
    private android.widget.EditText ratingInput;
    private Spinner outcomeSpinner;
    private android.widget.EditText battleNoteInput;
    private android.widget.EditText lossReasonInput;
    private Spinner historyProfileSpinner;
    private Spinner historyRecordSpinner;
    private final List<Integer> visibleHistoryIndices = new ArrayList<>();
    private TextView scenarioStatsView;
    private Supplier<Map<String, String>> scenarioDescriptorSupplier;
    private Map<String, BattleContext> latestModelContexts = new HashMap<>();
    private String latestModelContextsRulesKey;
    private String latestModelContextsProfile;

    BattleHistoryController(Activity activity, MainActivity host, AppPreferencesStore preferences,
                            Supplier<String> rulesKeySupplier, Supplier<List<CrewCandidate>> candidateSupplier,
                            Consumer<String> resultSink, Consumer<JSONObject> trainingRecordSink) {
        this.activity = activity; this.host = host; this.preferences = preferences; this.rulesKeySupplier = rulesKeySupplier;
        this.candidateSupplier = candidateSupplier; this.resultSink = resultSink; this.trainingRecordSink = trainingRecordSink;
    }

    void setLatestModelContexts(Map<String, BattleContext> contexts, String rulesKey, String profile) {
        latestModelContexts = contexts == null ? new HashMap<>() : new HashMap<>(contexts);
        latestModelContextsRulesKey = rulesKey;
        latestModelContextsProfile = profile;
    }

    void addCrewField(LinearLayout page) {
        playedCrewInput = host.addField(page, "Экипаж, использованный в сохранённом бою (Имя + Имя)", "Medic + Gunner");
    }

    void addTrainingControls(LinearLayout page) {
        host.addHeading(page, "Обучение на ваших боях");
        outcomeSpinner = new Spinner(activity);
        outcomeSpinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Победа", "Поражение"}));
        page.addView(outcomeSpinner);
        ratingInput = host.addField(page, "Оценка рекомендации (1–5)", "3", true);
        battleNoteInput = host.addField(page, "Заметка к бою", "");
        lossReasonInput = host.addField(page, "Причина поражения (если проигрыш)", "");
        TextView contextHint = new TextView(activity);
        contextHint.setText("Контекст модели сохранится автоматически, если перед этим вы сравнили ту же пару экипажа. Без совпадающего расчёта значения не подставляются.");
        page.addView(contextHint);
        host.addButton(page, "Сохранить результат боя").setOnClickListener(view -> saveBattle());
        host.addButton(page, "Сбросить обучение").setOnClickListener(view -> confirmLearningReset());
        host.addHeading(page, "История боёв");
        historyProfileSpinner = new Spinner(activity);
        page.addView(historyProfileSpinner);
        historyRecordSpinner = new Spinner(activity);
        page.addView(historyRecordSpinner);
        host.addButton(page, "Удалить выбранную запись").setOnClickListener(view -> deleteSelectedBattle());
        refreshHistoryViews();
    }

private void saveBattle() {
        host.hideKeyboard();
        int rating;
        try {
            rating = Integer.parseInt(ratingInput.getText().toString().trim());
            if (rating < 1 || rating > 5) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException error) {
            resultSink.accept("Оценка должна быть целым числом от 1 до 5.");
            return;
        }
        boolean won = outcomeSpinner.getSelectedItemPosition() == 0;
        try {
            String playedCrew = playedCrewInput.getText().toString().trim();
            playedCrewKey(playedCrew);
            JSONArray history = getHistory();
            JSONObject entry = new JSONObject();
            String lossReason = lossReasonInput.getText().toString().trim();
            if (!won && lossReason.isEmpty()) {
                resultSink.accept("Для поражения укажите причину или напишите «неизвестно».");
                return;
            }
            String currentRulesKey = rulesKeySupplier.get();
            String currentProfile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
            entry.put("rules", currentRulesKey);
            entry.put("profile", currentProfile);
            entry.put("crew", playedCrew);
            entry.put("won", won);
            entry.put("rating", rating);
            entry.put("note", battleNoteInput.getText().toString().trim());
            entry.put("loss_reason", won ? "" : lossReason);
            entry.put("timestamp", System.currentTimeMillis());
            entry.put("record_version", 2);
            BattleContext modelContext = currentRulesKey != null && currentRulesKey.equals(latestModelContextsRulesKey)
                    && currentProfile.equals(latestModelContextsProfile)
                    ? latestModelContexts.get(playedCrewKey(playedCrew)) : null;
            if (modelContext != null) {
                JSONObject context = new JSONObject();
                context.put("schema_version", BattleContext.SCHEMA_VERSION);
                context.put("your_attack", modelContext.getYourAttack());
                context.put("your_defense", modelContext.getYourDefense());
                context.put("enemy_attack", modelContext.getEnemyAttack());
                context.put("enemy_defense", modelContext.getEnemyDefense());
                context.put("model_win_probability", modelContext.getModelWinProbability());
                entry.put("model_context", context);
            }
            history.put(entry);
            preferences.putString(PREFERENCES, "history", history.toString());
            if (trainingRecordSink != null) trainingRecordSink.accept(new JSONObject(entry.toString()));
            refreshHistoryViews();
            refreshScenarioStats();
            resultSink.accept("Результат сохранён локально. Диагностика сможет учитывать историю для этих правил.");
        } catch (org.json.JSONException error) {
            resultSink.accept("Не удалось сохранить результат: " + error.getMessage());
        } catch (IllegalArgumentException error) {
            resultSink.accept(error.getMessage());
        }
    }

void addScenarioComparison(LinearLayout page, Supplier<Map<String, String>> descriptorSupplier) {
        scenarioDescriptorSupplier = descriptorSupplier;
        host.addHeading(page, "Сравнение сценариев по победам");
        scenarioStatsView = new TextView(activity);
        page.addView(scenarioStatsView);
        host.addButton(page, "Обновить статистику сценариев").setOnClickListener(view -> refreshScenarioStats());
        refreshScenarioStats();
    }

    private void refreshScenarioStats() {
        if (scenarioStatsView == null || scenarioDescriptorSupplier == null) return;
        Map<String, String> descriptors = scenarioDescriptorSupplier.get();
        Map<String, int[]> totals = new HashMap<>();
        for (String key : descriptors.keySet()) totals.put(key, new int[2]);
        try {
            String profile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
            JSONArray history = getHistory();
            for (int i = 0; i < history.length(); i++) {
                JSONObject item = history.optJSONObject(i);
                if (item == null || !BattleHistoryProfileMatcher.belongsToProfile(item.optString("profile", ""), profile)) continue;
                int[] stats = totals.get(item.optString("rules", ""));
                if (stats == null) continue;
                stats[1]++;
                if (item.optBoolean("won")) stats[0]++;
            }
            StringBuilder text = new StringBuilder();
            for (Map.Entry<String, String> scenario : descriptors.entrySet()) {
                int[] stats = totals.get(scenario.getKey());
                if (scenario.getValue().endsWith("(версия неизвестна)")
                        && (stats == null || stats[1] == 0)) continue;
                if (text.length() > 0) text.append('\n');
                text.append(scenario.getValue()).append(" — ").append(stats[0])
                        .append(" побед из ").append(stats[1]).append(" боёв");
            }
            scenarioStatsView.setText(text.toString());
        } catch (JSONException error) {
            scenarioStatsView.setText("Не удалось прочитать статистику: " + error.getMessage());
        }
    }

private void refreshHistoryViews() {
        if (historyProfileSpinner == null || historyRecordSpinner == null) return;
        try {
            String selected = historyProfileSpinner.getSelectedItem() == null ? "Все профили" : historyProfileSpinner.getSelectedItem().toString();
            Set<String> profiles = new LinkedHashSet<>(); profiles.add("Все профили");
            JSONArray history = getHistory();
            for (int i = 0; i < history.length(); i++) {
                JSONObject item = history.optJSONObject(i);
                if (item != null) profiles.add(item.optString("profile", "Старые записи без профиля"));
            }
            List<String> profileLabels = new ArrayList<>(profiles);
            historyProfileSpinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, profileLabels));
            historyProfileSpinner.setSelection(Math.max(0, profileLabels.indexOf(selected)));
            historyProfileSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) { refreshHistoryRecords(); }
                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            });
            refreshHistoryRecords();
        } catch (JSONException error) { resultSink.accept("Не удалось обновить историю: " + error.getMessage()); }
    }

    private void refreshHistoryRecords() {
        if (historyRecordSpinner == null) return;
        visibleHistoryIndices.clear(); List<String> labels = new ArrayList<>();
        try {
            String filter = historyProfileSpinner.getSelectedItem() == null ? "Все профили" : historyProfileSpinner.getSelectedItem().toString();
            JSONArray history = getHistory();
            for (int i = 0; i < history.length(); i++) {
                JSONObject item = history.optJSONObject(i); if (item == null) continue;
                String profile = item.optString("profile", "Старые записи без профиля");
                if (!"Все профили".equals(filter) && !filter.equals(profile)) continue;
                visibleHistoryIndices.add(i);
                String outcome = item.optBoolean("won") ? "Победа" : "Поражение";
                String when = DateFormat.getDateTimeInstance().format(new Date(item.optLong("timestamp", 0)));
                String label = when + " • " + outcome + " • " + item.optString("crew", "Экипаж не указан") + " • " + profile;
                String note = item.optString("note", ""); String reason = item.optString("loss_reason", "");
                if (!note.isEmpty()) label += " • " + note;
                if (!reason.isEmpty()) label += " • Причина: " + reason;
                labels.add(label);
            }
        } catch (JSONException error) { resultSink.accept("Не удалось прочитать историю: " + error.getMessage()); }
        if (labels.isEmpty()) labels.add("Нет записей для выбранного профиля");
        historyRecordSpinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, labels));
    }

    private void deleteSelectedBattle() {
        int selected = historyRecordSpinner == null ? -1 : historyRecordSpinner.getSelectedItemPosition();
        if (selected < 0 || selected >= visibleHistoryIndices.size()) { resultSink.accept("Выберите запись боя для удаления."); return; }
        final int historyIndex = visibleHistoryIndices.get(selected);
        new AlertDialog.Builder(activity).setTitle("Удалить запись боя?")
                .setMessage("Эта запись будет удалена из локальной истории.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (dialog, which) -> {
                    try {
                        JSONArray old = getHistory(); JSONArray updated = new JSONArray();
                        for (int i = 0; i < old.length(); i++) if (i != historyIndex) updated.put(old.get(i));
                        preferences.putString(PREFERENCES, "history", updated.toString());
                        refreshHistoryViews(); resultSink.accept("Запись боя удалена.");
                    } catch (JSONException error) { resultSink.accept("Не удалось удалить запись: " + error.getMessage()); }
                }).show();
    }

JSONArray getHistory() throws org.json.JSONException {
        String stored = preferences.getString(PREFERENCES, "history", "[]");
        return new JSONArray(stored);
    }

Map<String, com.blacklotos0.pixelstarships.core.CrewFeedback> getFeedbackByCrew()
            throws org.json.JSONException {
        List<com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord> records = new ArrayList<>();
        JSONArray history = getHistory();
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item == null) continue;
            records.add(new com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord(
                    item.optString("rules", ""), item.optString("profile", ""),
                    item.optString("crew", ""), item.optBoolean("won"), item.optInt("rating", 3),
                    item.optLong("timestamp", 0L)));
        }
        String currentRules = rulesKeySupplier.get();
        String currentProfile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
        return com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.aggregate(
                records, currentRules, currentProfile,
                getLearningResetTimestamp(currentRules, currentProfile));
    }

Map<String, com.blacklotos0.pixelstarships.core.CrewMemberFeedback> getFeedbackByMember()
        throws org.json.JSONException {
    List<com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord> records = new ArrayList<>();
    JSONArray history = getHistory();
    for (int i = 0; i < history.length(); i++) {
        JSONObject item = history.optJSONObject(i);
        if (item == null) continue;
        records.add(new com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord(
                item.optString("rules", ""), item.optString("profile", ""),
                item.optString("crew", ""), item.optBoolean("won"), item.optInt("rating", 3),
                    item.optLong("timestamp", 0L)));
    }
    String currentRules = rulesKeySupplier.get();
    String currentProfile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
    return com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.aggregateByMember(
            records, currentRules, currentProfile,
                getLearningResetTimestamp(currentRules, currentProfile));
}


private long getLearningResetTimestamp(String rulesKey, String profile) {
    return preferences.getLong(PREFERENCES, learningResetKey(rulesKey, profile), Long.MIN_VALUE);
}

private static String learningResetKey(String rulesKey, String profile) {
    return "learning_reset_" + (profile == null ? "" : profile) + "_" +
            (rulesKey == null ? "" : rulesKey);
}

private void confirmLearningReset() {
    new AlertDialog.Builder(activity)
            .setTitle("Сбросить обучение?")
            .setMessage("Влияние сохранённых боёв будет сброшено для текущего профиля и набора правил. История боёв останется без изменений.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сбросить", (dialog, which) -> {
                String rules = rulesKeySupplier.get();
                String profile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
                preferences.putLong(PREFERENCES, learningResetKey(rules, profile), System.currentTimeMillis());
                latestModelContexts.clear();
                refreshHistoryViews();
                refreshScenarioStats();
                resultSink.accept("Обучение сброшено. История боёв сохранена.");
            }).show();
}

private static String playedCrewKey(String playedCrew) {
        return com.blacklotos0.pixelstarships.core.PlayedCrewPair.key(playedCrew);
    }
}
