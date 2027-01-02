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
import com.blacklotos0.pixelstarships.core.ConfirmedBattleEvidence;
import com.blacklotos0.pixelstarships.data.ai.BattleEvidenceStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.Arrays;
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
    private Spinner playedFirstSpinner;
    private Spinner playedSecondSpinner;
    private android.widget.EditText yourAttackInput;
    private android.widget.EditText yourDefenseInput;
    private android.widget.EditText enemyAttackInput;
    private android.widget.EditText enemyDefenseInput;
    private android.widget.EditText ratingInput;
    private Spinner outcomeSpinner;
    private android.widget.EditText battleNoteInput;
    private android.widget.EditText lossReasonInput;
    private Spinner historyProfileSpinner;
    private Spinner historyRecordSpinner;
    private final List<Integer> visibleHistoryIndices = new ArrayList<>();
    private TextView scenarioStatsView;
    private TextView calibrationQualityView;
    private Supplier<Map<String, String>> scenarioDescriptorSupplier;
    private Map<String, BattleContext> latestModelContexts = new HashMap<>();
    private String latestModelContextsRulesKey;
    private String latestModelContextsProfile;
    private Supplier<JSONArray> scriptSupplier;
    void setScriptSupplier(Supplier<JSONArray> supplier){scriptSupplier=supplier;}
    private String evidenceProfile(){return preferences.getString("user_ship_profiles","active_profile","Мой профиль");}
    private String pendingEvidenceKey(){return preferences.profileKey(evidenceProfile(),"pending_battle_forecast");}
    private String exactScriptVersion(){
        try{return BattleEvidenceStore.scriptVersion(scriptSupplier==null?null:scriptSupplier.get());}
        catch(Exception invalid){return "";}
    }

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
        refreshContextInputs();
    }

    void addCrewField(LinearLayout page) {
        host.addHeading(page, "Участники сохранённого боя");
        playedFirstSpinner = new Spinner(activity);
        playedSecondSpinner = new Spinner(activity);
        page.addView(playedFirstSpinner);
        page.addView(playedSecondSpinner);
        refreshPlayedCrewSpinners();
    }

    void onProfileChanged() { refreshPlayedCrewSpinners(); }
    void onCrewRosterChanged() { refreshPlayedCrewSpinners(); }

    private void refreshPlayedCrewSpinners() {
        if (playedFirstSpinner == null || playedSecondSpinner == null) return;
        List<CrewCandidate> roster = candidateSupplier == null ? java.util.Collections.<CrewCandidate>emptyList() : candidateSupplier.get();
        List<String> names = new ArrayList<>();
        if (roster != null) for (CrewCandidate candidate : roster) if (candidate != null && !names.contains(candidate.getName())) names.add(candidate.getName());
        if (names.isEmpty()) names.add("Сначала добавьте участников в сохранённый ростер");
        ArrayAdapter<String> firstAdapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, names);
        ArrayAdapter<String> secondAdapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, names);
        firstAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        secondAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        playedFirstSpinner.setAdapter(firstAdapter); playedSecondSpinner.setAdapter(secondAdapter);
        if (names.size() > 1) playedSecondSpinner.setSelection(1);
        android.widget.AdapterView.OnItemSelectedListener listener = new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) { refreshContextInputs(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        };
        playedFirstSpinner.setOnItemSelectedListener(listener);
        playedSecondSpinner.setOnItemSelectedListener(listener);
        refreshContextInputs();
    }

    private void refreshContextInputs() {
        if (playedFirstSpinner == null || playedSecondSpinner == null || yourAttackInput == null) return;
        Object first = playedFirstSpinner.getSelectedItem(), second = playedSecondSpinner.getSelectedItem();
        if (first == null || second == null) return;
        try {
            String key = playedCrewKey(first.toString() + " + " + second.toString());
            BattleContext context = latestModelContexts.get(key);
            if (context == null || !rulesKeySupplier.get().equals(latestModelContextsRulesKey)
                    || !preferences.getString("user_ship_profiles", "active_profile", "Мой профиль").equals(latestModelContextsProfile)) {
                yourAttackInput.setText(""); yourDefenseInput.setText("");
                enemyAttackInput.setText(""); enemyDefenseInput.setText("");
                return;
            }
            yourAttackInput.setText(String.valueOf(context.getYourAttack()));
            yourDefenseInput.setText(String.valueOf(context.getYourDefense()));
            enemyAttackInput.setText(String.valueOf(context.getEnemyAttack()));
            enemyDefenseInput.setText(String.valueOf(context.getEnemyDefense()));
        } catch (IllegalArgumentException ignored) { }
    }

    void addTrainingControls(LinearLayout page) {
        host.addHeading(page, "Обучение на ваших боях");
        outcomeSpinner = new Spinner(activity);
        outcomeSpinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Результат ещё не выбран", "Победа", "Поражение"}));
        page.addView(outcomeSpinner);
        ratingInput = host.addField(page, "Оценка рекомендации (1–5)", "3", true);
        host.addHeading(page, "Параметры боя (0–100)");
        yourAttackInput = host.addField(page, "Ваша атака", "");
        yourDefenseInput = host.addField(page, "Ваша защита", "");
        enemyAttackInput = host.addField(page, "Атака соперника", "");
        enemyDefenseInput = host.addField(page, "Защита соперника", "");
        battleNoteInput = host.addField(page, "Заметка к бою", "");
        lossReasonInput = host.addField(page, "Причина поражения (если проигрыш)", "");
        TextView contextHint = new TextView(activity);
        contextHint.setText("До боя зафиксируйте прогноз для текущего сценария, состава экипажа и параметров. После боя выберите реальный результат. Только совпадающие зафиксированные прогнозы участвуют в оценке качества; старые записи сохраняются как история.");
        page.addView(contextHint);
        host.addButton(page, "Зафиксировать прогноз до боя").setOnClickListener(view -> captureForecast());
        host.addButton(page, "Сохранить результат боя").setOnClickListener(view -> saveBattle());
        refreshContextInputs();
        calibrationQualityView = new TextView(activity);
        page.addView(calibrationQualityView);
        refreshCalibrationQuality();
        host.addButton(page, "Сбросить обучение").setOnClickListener(view -> confirmLearningReset());
        host.addHeading(page, "История боёв");
        historyProfileSpinner = new Spinner(activity);
        page.addView(historyProfileSpinner);
        historyRecordSpinner = new Spinner(activity);
        page.addView(historyRecordSpinner);
        host.addButton(page, "Удалить выбранную запись").setOnClickListener(view -> deleteSelectedBattle());
        refreshHistoryViews();
    }

private CrewCandidate findRosterCandidate(String name) {
        List<CrewCandidate> roster = candidateSupplier == null ? java.util.Collections.<CrewCandidate>emptyList() : candidateSupplier.get();
        if (roster != null) for (CrewCandidate candidate : roster)
            if (candidate != null && candidate.getName().equalsIgnoreCase(name)) return candidate;
        return null;
    }

    private int parseBattleRating(android.widget.EditText input, String label) {
        try {
            int value = Integer.parseInt(input.getText().toString().trim());
            if (value < 0 || value > 100) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(label + " должно быть целым числом от 0 до 100.");
        }
    }

    private void resetBattleEntryFields() {
        if (outcomeSpinner != null) outcomeSpinner.setSelection(0);
        if (ratingInput != null) ratingInput.setText("3");
        if (battleNoteInput != null) battleNoteInput.setText("");
        if (lossReasonInput != null) lossReasonInput.setText("");
        if (yourAttackInput != null) yourAttackInput.setText("");
        if (yourDefenseInput != null) yourDefenseInput.setText("");
        if (enemyAttackInput != null) enemyAttackInput.setText("");
        if (enemyDefenseInput != null) enemyDefenseInput.setText("");
    }

    private static JSONObject encodeModelContext(BattleContext modelContext)throws JSONException{
        JSONObject context=new JSONObject().put("schema",BattleContext.SCHEMA_VERSION)
                .put("attack",modelContext.getYourAttack()).put("defense",modelContext.getYourDefense())
                .put("enemy_attack",modelContext.getEnemyAttack()).put("enemy_defense",modelContext.getEnemyDefense())
                .put("base_probability",modelContext.getBaseModelWinProbability());
        JSONObject ratings=new JSONObject();
        for(Map.Entry<String,Integer> item:modelContext.getCrewRatings().entrySet())ratings.put(item.getKey(),item.getValue());
        return context.put("ratings",ratings);
    }
    private Map<String,Integer> pairRatings(CrewCandidate first,CrewCandidate second){
        if(first==null||second==null||first.getName().equalsIgnoreCase(second.getName()))
            throw new IllegalArgumentException("Выберите двух разных участников сохранённого ростера.");
        Map<String,Integer> ratings=new HashMap<>();ratings.put(first.getName(),first.getRating());ratings.put(second.getName(),second.getRating());
        return ratings;
    }
    private ConfirmedBattleEvidence.Context exactContext(Map<String,Integer> ratings,int attack,int defense,int ea,int ed)throws JSONException{
        return BattleEvidenceStore.context(evidenceProfile(),scriptSupplier==null?null:scriptSupplier.get(),ratings,attack,defense,ea,ed);
    }
    private void captureForecast(){
        if(outcomeSpinner.getSelectedItemPosition()!=0){resultSink.accept("Перед фиксацией прогноза выберите «Результат ещё не выбран».");return;}
        try{
            CrewCandidate first=findRosterCandidate(String.valueOf(playedFirstSpinner.getSelectedItem()));
            CrewCandidate second=findRosterCandidate(String.valueOf(playedSecondSpinner.getSelectedItem()));
            Map<String,Integer> ratings=pairRatings(first,second);
            int a=parseBattleRating(yourAttackInput,"Ваша атака"),d=parseBattleRating(yourDefenseInput,"Ваша защита"),
                ea=parseBattleRating(enemyAttackInput,"Атака соперника"),ed=parseBattleRating(enemyDefenseInput,"Защита соперника");
            ConfirmedBattleEvidence.Context identity=exactContext(ratings,a,d,ea,ed);
            com.blacklotos0.pixelstarships.core.SimulationResult forecast=new BattleSimulator()
                    .compareCrew(Arrays.asList(first,second),a,d,ea,ed,getFeedbackByCrew(),getLearningModelSafe()).get(0);
            BattleContext model=new BattleContext(a,d,ea,ed,forecast.getModelWinRate(),forecast.getParticipantAdjustedWinRate(),ratings);
            ConfirmedBattleEvidence.Prediction prediction=ConfirmedBattleEvidence.capture(identity,model.getModelWinProbability(),System.currentTimeMillis());
            preferences.putString(PREFERENCES,pendingEvidenceKey(),BattleEvidenceStore.capture(prediction,encodeModelContext(model)).toString());
            resultSink.accept("Прогноз зафиксирован до боя: "+String.format(java.util.Locale.ROOT,"%.1f%%",prediction.probability*100)+". После боя укажите исход в том же контексте.");
        }catch(Exception error){resultSink.accept("Не удалось зафиксировать прогноз: "+error.getMessage());}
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
        if(outcomeSpinner.getSelectedItemPosition()<1){resultSink.accept("Явно выберите реальный исход боя.");return;}
        boolean won = outcomeSpinner.getSelectedItemPosition() == 1;
        try {
            String first = playedFirstSpinner == null || playedFirstSpinner.getSelectedItem() == null ? "" : playedFirstSpinner.getSelectedItem().toString();
            String second = playedSecondSpinner == null || playedSecondSpinner.getSelectedItem() == null ? "" : playedSecondSpinner.getSelectedItem().toString();
            if (first.startsWith("Сначала добавьте") || second.startsWith("Сначала добавьте")) {
                resultSink.accept("Сохранённый ростер пуст. Сначала добавьте участников экипажа."); return;
            }
            String playedCrew = first + " + " + second;
            playedCrewKey(playedCrew);
            int attack = parseBattleRating(yourAttackInput, "Ваша атака");
            int defense = parseBattleRating(yourDefenseInput, "Ваша защита");
            int enemyAttack = parseBattleRating(enemyAttackInput, "Атака соперника");
            int enemyDefense = parseBattleRating(enemyDefenseInput, "Защита соперника");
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
            entry.put("attack", attack); entry.put("defense", defense);
            entry.put("enemy_attack", enemyAttack); entry.put("enemy_defense", enemyDefense);
            entry.put("schema", 2);
            entry.put("record_version", 2);
            CrewCandidate firstCandidate = findRosterCandidate(first);
            CrewCandidate secondCandidate = findRosterCandidate(second);
            if (firstCandidate == null || secondCandidate == null) {
                resultSink.accept("Оба участника должны присутствовать в сохранённом ростере текущего профиля."); return;
            }
            Map<String,Integer> crewRatings=pairRatings(firstCandidate,secondCandidate);
            boolean prospective=false;
            String pendingRaw=preferences.getString(PREFERENCES,pendingEvidenceKey(),"");
            if(!pendingRaw.isEmpty())try{
                JSONObject pending=new JSONObject(pendingRaw);
                long timestamp=entry.getLong("timestamp");
                ConfirmedBattleEvidence.Context actual=exactContext(crewRatings,attack,defense,enemyAttack,enemyDefense);
                JSONObject evidence=BattleEvidenceStore.attach(pending,actual,won,timestamp);
                ConfirmedBattleEvidence.Prediction frozen=BattleEvidenceStore.readPrediction(pending);
                entry.put("evidence",evidence);entry.put("ctx",pending.getJSONObject("ctx"));entry.put("predicted",frozen.probability);
                prospective=true;
            }catch(Exception unmatched){/* Actual result remains valid without a prediction. */}
            history.put(entry);
            preferences.putString(PREFERENCES, "history", history.toString());
            if(prospective)preferences.putString(PREFERENCES,pendingEvidenceKey(),"");
            if (trainingRecordSink != null) trainingRecordSink.accept(new JSONObject(entry.toString()));
            refreshHistoryViews();
            refreshScenarioStats();
            resetBattleEntryFields();
            resultSink.accept(prospective?"Результат сохранён с зафиксированным прогнозом.":"Исход сохранён без прогноза: нет совпадающей записи до боя. Это история, не калибровка.");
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
                if (!isUsableHistoryRecord(item) || !BattleHistoryProfileMatcher.belongsToProfile(item.optString("profile", ""), profile)) continue;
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

private void refreshCalibrationQuality() {
        if(calibrationQualityView==null)return;
        try{
            JSONArray history=getHistory();List<ConfirmedBattleEvidence.Evidence> admitted=new ArrayList<>();
            String script=exactScriptVersion(),profile=evidenceProfile();int outcomeOnly=0;
            for(int i=0;i<history.length();i++){
                JSONObject item=history.optJSONObject(i);
                if(!isUsableHistoryRecord(item)||!profile.equals(item.optString("profile","")))continue;
                ConfirmedBattleEvidence.Evidence evidence=BattleEvidenceStore.readEvidence(item);
                if(evidence!=null&&script.equals(evidence.context.scriptVersion)&&profile.equals(evidence.context.profile))admitted.add(evidence);
                else outcomeOnly++;
            }
            ConfirmedBattleEvidence.Summary q=ConfirmedBattleEvidence.evaluate(admitted);
            calibrationQualityView.setText("Проверенные прогнозы текущего сценария: "+q.admitted+
                " • история/другие версии: "+outcomeOnly+" • конфликтующие записи: "+q.conflictingIds+
                (q.admitted==0?"\nНет совпадающих прогнозов, зафиксированных до боя.":String.format(java.util.Locale.ROOT,
                    "\nBrier: %.3f • точность: %s • нейтральных: %d",q.brierScore,q.decisive==0?"нет":String.format(java.util.Locale.ROOT,"%.1f%%",q.accuracy*100),q.abstentions)));
        }catch(Exception error){calibrationQualityView.setText("Не удалось проверить сохранённые прогнозы.");}
    }

private void refreshHistoryViews() {
        refreshCalibrationQuality();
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
                String status = historyRecordStatus(item);
                String when = DateFormat.getDateTimeInstance().format(new Date(item.optLong("timestamp", 0)));
                String label;
                if (status != null) {
                    label = when + " • ⚠ " + status + " • " + profile;
                } else {
                    String outcome = item.optBoolean("won") ? "Победа" : "Поражение";
                    label = when + " • " + outcome + " • " + item.optString("crew", "Экипаж не указан") + " • " + profile;
                    String note = item.optString("note", ""); String reason = item.optString("loss_reason", "");
                    if (!note.isEmpty()) label += " • " + note;
                    if (!reason.isEmpty()) label += " • Причина: " + reason;
                }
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
        HistoryMigration.Result result = HistoryMigration.migrate(new JSONArray(stored));
        if (result.changed) preferences.putString(PREFERENCES, "history", result.records.toString());
        return result.records;
    }

    /**
     * Pure JSON migration logic kept independent from Android UI and SharedPreferences
     * so the complete compatibility contract can be exercised by local JVM tests.
     */
    static final class HistoryMigration {
        static final class Result {
            final JSONArray records;
            final boolean changed;
            Result(JSONArray records, boolean changed) {
                this.records = records;
                this.changed = changed;
            }
        }

        static Result migrate(JSONArray source) throws JSONException {
            JSONArray migrated = new JSONArray();
            boolean changed = false;
            for (int i = 0; i < source.length(); i++) {
                Object raw = source.get(i);
                JSONObject item = source.optJSONObject(i);
                if (item == null) {
                    migrated.put(raw);
                    continue;
                }

                int outerSchema = readSchemaVersion(item, "schema", 1);
                int recordVersion = readSchemaVersion(item, "record_version", 1);
                if (!BattleContext.isMigratableSchemaVersion(outerSchema)
                        || !BattleContext.isMigratableSchemaVersion(recordVersion)) {
                    migrated.put(raw);
                    continue;
                }
                // Version-one history is immutable by contract. Read it as legacy data without
                // upgrading its outer or nested schema and without inventing a model context.
                if (outerSchema < BattleContext.SCHEMA_VERSION
                        || recordVersion < BattleContext.SCHEMA_VERSION) {
                    migrated.put(raw);
                    continue;
                }

                boolean hasContext = item.has("ctx");
                boolean hasLegacyContext = item.has("model_context");
                if (hasContext && hasLegacyContext) {
                    migrated.put(raw);
                    continue;
                }

                JSONObject copy = new JSONObject(item.toString());
                JSONObject context = null;
                if (hasContext) {
                    context = item.optJSONObject("ctx");
                    if (context == null) {
                        migrated.put(raw);
                        continue;
                    }
                    int contextVersion = readSchemaVersion(context, "schema", -1);
                    if (contextVersion == 1) {
                        context = migrateV1Context(context);
                        if (context == null) {
                            migrated.put(raw);
                            continue;
                        }
                        copy.put("ctx", context);
                    } else if (BattleContext.isSupportedSchemaVersion(contextVersion)) {
                        if (!isValidV2Context(context)) {
                            migrated.put(raw);
                            continue;
                        }
                    } else {
                        migrated.put(raw);
                        continue;
                    }
                } else if (hasLegacyContext) {
                    JSONObject legacy = item.optJSONObject("model_context");
                    if (legacy == null) {
                        migrated.put(raw);
                        continue;
                    }
                    context = migrateLegacyModelContext(legacy, item);
                    if (context == null) {
                        migrated.put(raw);
                        continue;
                    }
                    copy.put("ctx", context);
                    copy.remove("model_context");
                    Double oldPrediction = readProbability(legacy, "model_win_probability");
                    if (oldPrediction != null && !copy.has("predicted")) copy.put("predicted", oldPrediction);
                }

                if (outerSchema != BattleContext.SCHEMA_VERSION
                        || recordVersion != BattleContext.SCHEMA_VERSION) {
                    copy.put("schema", BattleContext.SCHEMA_VERSION);
                    copy.put("record_version", BattleContext.SCHEMA_VERSION);
                }
                if (hasLegacyContext
                        || (hasContext && readSchemaVersion(item.optJSONObject("ctx"), "schema", -1) == 1)
                        || outerSchema != BattleContext.SCHEMA_VERSION
                        || recordVersion != BattleContext.SCHEMA_VERSION) {
                    changed = true;
                }
                migrated.put(copy);
            }
            return new Result(migrated, changed);
        }

        static String status(JSONObject item) {
            if (item == null) return "Повреждённая запись";
            int schema = readSchemaVersion(item, "schema", 1);
            int recordVersion = readSchemaVersion(item, "record_version", 1);
            if (!BattleContext.isMigratableSchemaVersion(schema)
                    || !BattleContext.isMigratableSchemaVersion(recordVersion)) {
                return "Неподдерживаемая версия записи";
            }
            // Legacy v1 records remain valid history, but are deliberately context-free.
            if (schema < BattleContext.SCHEMA_VERSION || recordVersion < BattleContext.SCHEMA_VERSION) return null;
            if (item.has("ctx") && item.has("model_context")) return "Конфликт ctx и model_context";
            if (item.has("ctx")) {
                JSONObject context = item.optJSONObject("ctx");
                int contextVersion = readSchemaVersion(context, "schema", -1);
                if (!BattleContext.isSupportedSchemaVersion(contextVersion)) {
                    return "Неподдерживаемая версия контекста";
                }
                if (!isValidV2Context(context)) return "Повреждённый контекст";
            } else if (item.has("model_context")) {
                return "Не удалось безопасно мигрировать старый контекст";
            }
            if (item.has("predicted") && readProbability(item, "predicted") == null) {
                return "Повреждённая вероятность прогноза";
            }
            if (schema != BattleContext.SCHEMA_VERSION || recordVersion != BattleContext.SCHEMA_VERSION) {
                return "Неполная миграция записи";
            }
            return null;
        }

        private static int readSchemaVersion(JSONObject object, String key, int defaultValue) {
            if (object == null || !object.has(key)) return defaultValue;
            Object raw = object.opt(key);
            if (!(raw instanceof Number)) return -1;
            double value = ((Number) raw).doubleValue();
            if (Double.isNaN(value) || Double.isInfinite(value) || value != Math.rint(value)
                    || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) return -1;
            return (int) value;
        }

        private static Integer readRating(JSONObject object, String key) {
            if (object == null || !object.has(key)) return null;
            Object raw = object.opt(key);
            if (!(raw instanceof Number)) return null;
            double value = ((Number) raw).doubleValue();
            if (Double.isNaN(value) || Double.isInfinite(value) || value != Math.rint(value)
                    || value < 0 || value > 100) return null;
            return (int) value;
        }

        private static Double readProbability(JSONObject object, String key) {
            if (object == null || !object.has(key)) return null;
            Object raw = object.opt(key);
            if (!(raw instanceof Number)) return null;
            double value = ((Number) raw).doubleValue();
            return Double.isNaN(value) || Double.isInfinite(value) || value < 0.0 || value > 1.0
                    ? null : value;
        }

        private static boolean isValidV2Context(JSONObject context) {
            return readRating(context, "attack") != null
                    && readRating(context, "defense") != null
                    && readRating(context, "enemy_attack") != null
                    && readRating(context, "enemy_defense") != null
                    && readProbability(context, "base_probability") != null
                    && (!context.has("ratings") || context.optJSONObject("ratings") != null);
        }

        private static JSONObject migrateV1Context(JSONObject legacy) throws JSONException {
            JSONObject migrated = new JSONObject(legacy.toString());
            String[][] aliases = {
                    {"attack", "your_attack"}, {"defense", "your_defense"},
                    {"enemy_attack", "opponent_attack"}, {"enemy_defense", "opponent_defense"}
            };
            for (String[] pair : aliases) {
                if (!migrated.has(pair[0]) && migrated.has(pair[1])) {
                    migrated.put(pair[0], migrated.opt(pair[1]));
                }
            }
            if (!migrated.has("base_probability") && migrated.has("model_win_probability")) {
                migrated.put("base_probability", migrated.opt("model_win_probability"));
            }
            if (!isValidV2ContextFields(migrated)) return null;
            if (migrated.has("ratings") && migrated.optJSONObject("ratings") == null) return null;
            migrated.put("schema", BattleContext.SCHEMA_VERSION);
            return migrated;
        }

        private static boolean isValidV2ContextFields(JSONObject context) {
            return readRating(context, "attack") != null
                    && readRating(context, "defense") != null
                    && readRating(context, "enemy_attack") != null
                    && readRating(context, "enemy_defense") != null
                    && readProbability(context, "base_probability") != null;
        }

        private static JSONObject migrateLegacyModelContext(JSONObject legacy, JSONObject record) throws JSONException {
            Integer attack = readRating(legacy, "your_attack");
            if (attack == null) attack = readRating(record, "attack");
            Integer defense = readRating(legacy, "your_defense");
            if (defense == null) defense = readRating(record, "defense");
            Integer enemyAttack = readRating(legacy, "enemy_attack");
            if (enemyAttack == null) enemyAttack = readRating(record, "enemy_attack");
            Integer enemyDefense = readRating(legacy, "enemy_defense");
            if (enemyDefense == null) enemyDefense = readRating(record, "enemy_defense");
            Double probability = readProbability(legacy, "model_win_probability");
            if (attack == null || defense == null || enemyAttack == null || enemyDefense == null
                    || probability == null) return null;
            if (legacy.has("ratings") && legacy.optJSONObject("ratings") == null) return null;

            // Start from the full legacy object so unknown historical metadata is retained.
            JSONObject context = new JSONObject(legacy.toString());
            context.put("schema", BattleContext.SCHEMA_VERSION);
            context.put("attack", attack);
            context.put("defense", defense);
            context.put("enemy_attack", enemyAttack);
            context.put("enemy_defense", enemyDefense);
            context.put("base_probability", probability);
            JSONObject ratings = legacy.optJSONObject("ratings");
            context.put("ratings", ratings == null ? new JSONObject() : new JSONObject(ratings.toString()));
            return context;
        }
    }

    private static String historyRecordStatus(JSONObject item) {
        return HistoryMigration.status(item);
    }

    private static boolean isUsableHistoryRecord(JSONObject item) {
        return historyRecordStatus(item) == null && item != null && item.opt("won") instanceof Boolean;
    }

Map<String, com.blacklotos0.pixelstarships.core.CrewFeedback> getFeedbackByCrew()
            throws org.json.JSONException {
        List<com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord> records = new ArrayList<>();
        JSONArray history = getHistory();
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (!isUsableHistoryRecord(item)) continue;
            records.add(new com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord(
                    item.optString("rules", ""), item.optString("profile", ""),
                    item.optString("crew", ""), item.optBoolean("won"), item.optInt("rating", 3),
                    item.optLong("timestamp", 0L)));
        }
        String currentRules = rulesKeySupplier.get();
        String currentProfile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
        return com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.aggregate(
                records, currentRules, currentProfile,
                getLearningResetTimestamp(currentRules, currentProfile), System.currentTimeMillis());
    }

com.blacklotos0.pixelstarships.core.CrewLearningModel getLearningModel() throws org.json.JSONException {
    List<com.blacklotos0.pixelstarships.core.CrewLearningModel.Record> records = new ArrayList<>();
    JSONArray history = getHistory();
    String rules = rulesKeySupplier.get();
    String profile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
    long reset = getLearningResetTimestamp(rules, profile);
    String currentVersion=exactScriptVersion();
    Map<String,Integer> evidenceCounts=new HashMap<>();
    for(int i=0;i<history.length();i++){
        ConfirmedBattleEvidence.Evidence e=BattleEvidenceStore.readEvidence(history.optJSONObject(i));
        if(e!=null)evidenceCounts.put(e.prediction.id,evidenceCounts.getOrDefault(e.prediction.id,0)+1);
    }
    for (int i = 0; i < history.length(); i++) {
        JSONObject item = history.optJSONObject(i); if (!isUsableHistoryRecord(item)) continue;
        long timestamp = item.optLong("timestamp", 0L);
        if (reset > 0L && (timestamp == 0L || timestamp <= reset)) continue;
        int outerSchema = item.optInt("schema", 1);
        int recordVersion = item.optInt("record_version", 1);
        boolean currentRecord = outerSchema >= BattleContext.SCHEMA_VERSION
                && recordVersion >= BattleContext.SCHEMA_VERSION;
        JSONObject context = currentRecord ? item.optJSONObject("ctx") : null;
        if (context == null && currentRecord) context = item.optJSONObject("model_context");
        ConfirmedBattleEvidence.Evidence prospective=BattleEvidenceStore.readEvidence(item);
        if(prospective!=null && evidenceCounts.getOrDefault(prospective.prediction.id,0)>1)continue;
        boolean hasContext = context != null && prospective!=null && currentVersion.equals(prospective.context.scriptVersion)
                && profile.equals(prospective.context.profile);
        Double savedPrediction = hasContext ? prospective.prediction.probability : null;
        boolean hasValidPrediction = savedPrediction != null;
        double predicted = hasValidPrediction ? savedPrediction : 0.5;
        double baseProbability = hasContext ? context.optDouble("base_probability",
                context.optDouble("model_win_probability", 0.5)) : 0.5;
        records.add(new com.blacklotos0.pixelstarships.core.CrewLearningModel.Record(
                item.optString("rules", ""), item.optString("profile", ""), item.optString("crew", ""),
                item.optBoolean("won"), timestamp, hasContext, hasValidPrediction, predicted, baseProbability));
    }
    return com.blacklotos0.pixelstarships.core.CrewLearningModel.train(records, rules, profile, System.currentTimeMillis());
}

com.blacklotos0.pixelstarships.core.CrewLearningModel getLearningModelSafe() {
    try { return getLearningModel(); }
    catch (org.json.JSONException error) {
        return com.blacklotos0.pixelstarships.core.CrewLearningModel.train(
                java.util.Collections.<com.blacklotos0.pixelstarships.core.CrewLearningModel.Record>emptyList(),
                rulesKeySupplier.get(), preferences.getString("user_ship_profiles", "active_profile", "Мой профиль"),
                System.currentTimeMillis());
    }
}

Map<String, com.blacklotos0.pixelstarships.core.CrewMemberFeedback> getFeedbackByMember()
        throws org.json.JSONException {
    List<com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord> records = new ArrayList<>();
    JSONArray history = getHistory();
    for (int i = 0; i < history.length(); i++) {
        JSONObject item = history.optJSONObject(i);
        if (!isUsableHistoryRecord(item)) continue;
        records.add(new com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.BattleRecord(
                item.optString("rules", ""), item.optString("profile", ""),
                item.optString("crew", ""), item.optBoolean("won"), item.optInt("rating", 3),
                    item.optLong("timestamp", 0L)));
    }
    String currentRules = rulesKeySupplier.get();
    String currentProfile = preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
    return com.blacklotos0.pixelstarships.core.CrewFeedbackAggregator.aggregateByMember(
            records, currentRules, currentProfile,
                getLearningResetTimestamp(currentRules, currentProfile), System.currentTimeMillis());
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
