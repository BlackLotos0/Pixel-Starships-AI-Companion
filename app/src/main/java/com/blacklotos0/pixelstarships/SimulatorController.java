package com.blacklotos0.pixelstarships;

import android.widget.EditText;
import android.widget.Button;
import android.widget.LinearLayout;

import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.BattleContext;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.SimulationResult;
import org.json.JSONArray;
import org.json.JSONObject;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Owns the crew comparison form and simulation invocation. */
final class SimulatorController {
    private final MainActivity host;
    private final Consumer<String> resultSink;
    private final BattleHistoryController historyController;
    private final AppPreferencesStore preferences;
    private EditText crewInput;
    private EditText newCrewMemberInput;
    private LinearLayout rosterContainer;
    private final List<CrewCandidate> savedRoster = new ArrayList<>();
    private final Set<String> selectedRosterNames = new HashSet<>();
    private EditText attackInput;
    private EditText defenseInput;
    private EditText enemyAttackInput;
    private EditText enemyDefenseInput;

    SimulatorController(MainActivity host, AppPreferencesStore preferences,
                        BattleHistoryController historyController, Consumer<String> resultSink) {
        this.host = host; this.preferences = preferences;
        this.historyController = historyController; this.resultSink = resultSink;
    }

    void addCandidateField(LinearLayout page) {
        crewInput = host.addField(page, "Кандидаты экипажа (Имя=оценка 0–100)", "Medic=72\nGunner=80\nEngineer=75");
        host.addHeading(page, "Сохранённый экипаж профиля");
        newCrewMemberInput = host.addField(page, "Добавить одного члена (Имя=оценка)", "");
        host.addButton(page, "Добавить в список экипажа").setOnClickListener(view -> addCrewMember());
        rosterContainer = new LinearLayout(host);
        rosterContainer.setOrientation(LinearLayout.VERTICAL);
        page.addView(rosterContainer);
        loadRoster();
        renderRoster();
    }

    void onProfileChanged() {
        selectedRosterNames.clear();
        loadRoster();
        renderRoster();
    }

    private String activeProfile() {
        return preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
    }

    private void loadRoster() {
        savedRoster.clear();
        String raw = preferences.getString("user_ship_profiles",
                preferences.profileKey(activeProfile(), "crew_roster"), "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                try { savedRoster.add(new CrewCandidate(item.optString("name"), item.optInt("rating"))); }
                catch (IllegalArgumentException ignored) { /* Skip invalid legacy row without losing other members. */ }
            }
        } catch (JSONException error) {
            resultSink.accept("Не удалось прочитать сохранённый экипаж: " + error.getMessage());
        }
    }

    private void persistRoster() {
        JSONArray array = new JSONArray();
        for (CrewCandidate candidate : savedRoster) {
            JSONObject item = new JSONObject();
            try { item.put("name", candidate.getName()); item.put("rating", candidate.getRating()); array.put(item); }
            catch (JSONException error) { resultSink.accept("Не удалось сохранить экипаж: " + error.getMessage()); return; }
        }
        preferences.putString("user_ship_profiles",
                preferences.profileKey(activeProfile(), "crew_roster"), array.toString());
    }

    private void addCrewMember() {
        try {
            List<CrewCandidate> parsed = parseCandidates(newCrewMemberInput.getText().toString());
            if (parsed.size() != 1) { resultSink.accept("Добавляйте по одному члену экипажа за раз."); return; }
            CrewCandidate incoming = parsed.get(0);
            for (int i = 0; i < savedRoster.size(); i++) {
                if (savedRoster.get(i).getName().equalsIgnoreCase(incoming.getName())) {
                    savedRoster.set(i, incoming); persistRoster(); renderRoster();
                    newCrewMemberInput.setText("");
                    resultSink.accept("Оценка члена экипажа обновлена."); return;
                }
            }
            savedRoster.add(incoming);
            persistRoster(); renderRoster(); newCrewMemberInput.setText("");
            resultSink.accept("Член экипажа добавлен в профиль «" + activeProfile() + "».");
        } catch (IllegalArgumentException error) { resultSink.accept(error.getMessage()); }
    }

    private void renderRoster() {
        if (rosterContainer == null) return;
        rosterContainer.removeAllViews();
        for (CrewCandidate candidate : savedRoster) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            String key = candidate.getName().toLowerCase(Locale.ROOT);
            Button select = new Button(host);
            select.setText((selectedRosterNames.contains(key) ? "✓ " : "")
                    + candidate.getName() + " — " + candidate.getRating());
            select.setOnClickListener(view -> toggleRosterSelection(candidate));
            row.addView(select, new LinearLayout.LayoutParams(0, -2, 1f));
            Button remove = new Button(host);
            remove.setText("×");
            remove.setOnClickListener(view -> {
                savedRoster.remove(candidate); selectedRosterNames.remove(key);
                persistRoster(); renderRoster();
            });
            row.addView(remove, new LinearLayout.LayoutParams(host.dp(52), -2));
            rosterContainer.addView(row);
        }
        if (savedRoster.isEmpty()) {
            android.widget.TextView empty = new android.widget.TextView(host);
            empty.setText("Список пуст. Добавьте участников по одному.");
            rosterContainer.addView(empty);
        }
    }

    private void toggleRosterSelection(CrewCandidate candidate) {
        String key = candidate.getName().toLowerCase(Locale.ROOT);
        if (selectedRosterNames.contains(key)) selectedRosterNames.remove(key);
        else {
            if (selectedRosterNames.size() >= 2) selectedRosterNames.clear();
            selectedRosterNames.add(key);
        }
        StringBuilder chosen = new StringBuilder();
        for (CrewCandidate member : savedRoster) {
            if (selectedRosterNames.contains(member.getName().toLowerCase(Locale.ROOT))) {
                if (chosen.length() > 0) chosen.append('\n');
                chosen.append(member.getName()).append('=').append(member.getRating());
            }
        }
        if (chosen.length() > 0) crewInput.setText(chosen.toString());
        renderRoster();
        resultSink.accept(selectedRosterNames.size() == 2
                ? "Выбрана пара экипажа для сравнения." : "Выбрано: " + selectedRosterNames.size() + " из 2.");
    }

    void addComparisonFields(LinearLayout page) {
        attackInput = host.addField(page, "Ваша атака (условная оценка 0–100)", "65", true);
        defenseInput = host.addField(page, "Ваша защита (условная оценка 0–100)", "60", true);
        enemyAttackInput = host.addField(page, "Атака соперника (условная оценка 0–100)", "55", true);
        enemyDefenseInput = host.addField(page, "Защита соперника (условная оценка 0–100)", "50", true);
    }

    void addCompareButton(LinearLayout page) {
        host.addButton(page, "Сравнить пары экипажа").setOnClickListener(view -> simulate());
    }

    List<CrewCandidate> getCandidates() { return parseCandidates(crewInput.getText().toString()); }

private void simulate() {
        host.hideKeyboard();
        try {
            List<CrewCandidate> crew = parseCandidates(crewInput.getText().toString());
            int attack = readRating(attackInput);
            int defense = readRating(defenseInput);
            int enemyAttack = readRating(enemyAttackInput);
            int enemyDefense = readRating(enemyDefenseInput);
            List<SimulationResult> results = new BattleSimulator().compareCrew(
                    crew, attack, defense, enemyAttack, enemyDefense,
                    historyController.getFeedbackByCrew()
            );
            java.util.Map<String, BattleContext> contexts = new java.util.HashMap<>();
            for (SimulationResult result : results) {
                String label = result.getCrew();
                int separator = label.indexOf(" + ");
                if (separator > 0 && separator + 3 < label.length()) {
                    String firstName = label.substring(0, separator);
                    String secondName = label.substring(separator + 3);
                    contexts.put(BattleSimulator.crewKey(firstName, secondName),
                            new BattleContext(attack, defense, enemyAttack, enemyDefense,
                                    result.getEstimatedWinRate()));
                }
            }
            historyController.setLatestModelContexts(contexts);
            java.util.Map<String, com.blacklotos0.pixelstarships.core.CrewMemberFeedback> memberFeedback =
                    historyController.getFeedbackByMember();
            java.util.Set<String> shownMembers = new java.util.LinkedHashSet<>();
            StringBuilder text = new StringBuilder("Оценка модели (500 прогонов на вариант):\n");
            for (int i = 0; i < Math.min(5, results.size()); i++) {
                SimulationResult result = results.get(i);
                text.append(i + 1).append(". ").append(result.getCrew())
                        .append(" — ")
                        .append(String.format(Locale.getDefault(), "%.1f%%", result.getEstimatedWinRate() * 100))
                        .append(" (95% интервал симуляции: ")
                        .append(String.format(Locale.getDefault(), "%.1f–%.1f%%",
                                result.getSimulationLowerBound() * 100, result.getSimulationUpperBound() * 100))
                        .append("; ваших боёв: ").append(result.getPersonalBattles()).append(")\n");
                int separator = result.getCrew().indexOf(" + ");
                if (separator > 0 && separator + 3 < result.getCrew().length()) {
                    shownMembers.add(result.getCrew().substring(0, separator).trim());
                    shownMembers.add(result.getCrew().substring(separator + 3).trim());
                }
            }
            if (!shownMembers.isEmpty()) {
                text.append("\nСтатистика участия членов экипажа (по сохранённым боям):\n");
                for (String member : shownMembers) {
                    com.blacklotos0.pixelstarships.core.CrewMemberFeedback feedback = memberFeedback.get(member);
                    if (feedback == null) continue;
                    text.append(member).append(" — ").append(feedback.getWins()).append(" побед из ")
                            .append(feedback.getBattles()).append(" боёв; средняя оценка: ")
                            .append(String.format(Locale.getDefault(), "%.2f/5", feedback.getAverageRating()))
                            .append("; доля побед: ")
                            .append(String.format(Locale.getDefault(), "%.1f%%", feedback.getObservedWinRate() * 100))
                            .append("\n");
                }
                text.append("Показатели описывают результаты боёв с участием персонажа, а не его отдельный причинный вклад.\n");
            }
            text.append("\nЭто условная оценка для сравнения введённых вариантов, не прогноз реального боя.");
            resultSink.accept(text.toString());
        } catch (IllegalArgumentException error) {
            resultSink.accept(error.getMessage());
        } catch (org.json.JSONException error) {
            resultSink.accept("Не удалось прочитать локальную историю боёв: " + error.getMessage());
        }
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
}
