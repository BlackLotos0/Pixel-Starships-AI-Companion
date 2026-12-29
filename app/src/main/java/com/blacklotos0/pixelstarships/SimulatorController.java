package com.blacklotos0.pixelstarships;

import android.widget.EditText;
import android.widget.LinearLayout;

import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.SimulationResult;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Owns the crew comparison form and simulation invocation. */
final class SimulatorController {
    private final MainActivity host;
    private final Consumer<String> resultSink;
    private final BattleHistoryController historyController;
    private EditText crewInput;
    private EditText attackInput;
    private EditText defenseInput;
    private EditText enemyAttackInput;
    private EditText enemyDefenseInput;

    SimulatorController(MainActivity host, BattleHistoryController historyController, Consumer<String> resultSink) {
        this.host = host; this.historyController = historyController; this.resultSink = resultSink;
    }

    void addCandidateField(LinearLayout page) {
        crewInput = host.addField(page, "Кандидаты экипажа (Имя=оценка 0–100)", "Medic=72\nGunner=80\nEngineer=75");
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
            List<SimulationResult> results = new BattleSimulator().compareCrew(
                    crew,
                    readRating(attackInput),
                    readRating(defenseInput),
                    readRating(enemyAttackInput),
                    readRating(enemyDefenseInput),
                    historyController.getFeedbackByCrew()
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
