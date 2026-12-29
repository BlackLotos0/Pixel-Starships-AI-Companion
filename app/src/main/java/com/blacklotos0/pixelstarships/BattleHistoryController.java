package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;

import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.CrewFeedback;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns battle history persistence, outcome input and crew feedback aggregation. */
final class BattleHistoryController {
    private static final String PREFERENCES = "companion";
    private final Activity activity;
    private final MainActivity host;
    private final Supplier<String> rulesKeySupplier;
    private final Supplier<List<CrewCandidate>> candidateSupplier;
    private final Consumer<String> resultSink;
    private android.widget.EditText playedCrewInput;
    private android.widget.EditText ratingInput;
    private Spinner outcomeSpinner;

    BattleHistoryController(Activity activity, MainActivity host, Supplier<String> rulesKeySupplier,
                            Supplier<List<CrewCandidate>> candidateSupplier, Consumer<String> resultSink) {
        this.activity = activity; this.host = host; this.rulesKeySupplier = rulesKeySupplier;
        this.candidateSupplier = candidateSupplier; this.resultSink = resultSink;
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
        host.addButton(page, "Сохранить результат боя").setOnClickListener(view -> saveBattle());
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
            validatePlayedCrew(playedCrew, candidateSupplier.get());
            JSONArray history = getHistory();
            JSONObject entry = new JSONObject();
            entry.put("rules", rulesKeySupplier.get());
            entry.put("crew", playedCrew);
            entry.put("won", won);
            entry.put("rating", rating);
            entry.put("timestamp", System.currentTimeMillis());
            history.put(entry);
            activity.getSharedPreferences(PREFERENCES, Activity.MODE_PRIVATE)
                    .edit()
                    .putString("history", history.toString())
                    .apply();
            resultSink.accept("Результат сохранён локально. Диагностика сможет учитывать историю для этих правил.");
        } catch (org.json.JSONException error) {
            resultSink.accept("Не удалось сохранить результат: " + error.getMessage());
        } catch (IllegalArgumentException error) {
            resultSink.accept(error.getMessage());
        }
    }

JSONArray getHistory() throws org.json.JSONException {
        String stored = activity.getSharedPreferences(PREFERENCES, Activity.MODE_PRIVATE).getString("history", "[]");
        return new JSONArray(stored);
    }

Map<String, com.blacklotos0.pixelstarships.core.CrewFeedback> getFeedbackByCrew()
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
}
