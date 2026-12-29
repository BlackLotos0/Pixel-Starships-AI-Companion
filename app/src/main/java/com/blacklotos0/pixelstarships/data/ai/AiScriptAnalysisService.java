package com.blacklotos0.pixelstarships.data.ai;

import com.blacklotos0.pixelstarships.core.AiRuleCatalog;
import com.blacklotos0.pixelstarships.core.BattleHistoryStats;
import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Converts saved Android JSON into core models and runs the evidence-bounded analyzer. */
public final class AiScriptAnalysisService {
    public AnalysisReport analyze(AiRuleCatalog catalog, JSONArray script, JSONArray history,
                                  String activeProfile, List<String> selectedCrewIds) {
        if (catalog == null) throw new IllegalArgumentException("AI catalogue is unavailable.");
        if (script == null || script.length() == 0) {
            throw new IllegalArgumentException("The AI script is empty.");
        }

        List<StrategyAnalyzer.Rule> rules = new ArrayList<>();
        for (int i = 0; i < script.length(); i++) {
            JSONObject command = script.optJSONObject(i);
            if (command == null) {
                rules.add(null);
                continue;
            }
            rules.add(new StrategyAnalyzer.Rule(
                    command.optString("condition_code", ""),
                    command.optString("action_code", ""),
                    command.optString("condition_name", ""),
                    command.optString("action_name", "")
            ));
        }

        List<BattleHistoryStats.Record> records = new ArrayList<>();
        if (history != null) {
            for (int i = 0; i < history.length(); i++) {
                JSONObject item = history.optJSONObject(i);
                if (item == null) continue;
                List<String> crewIds = new ArrayList<>();
                JSONArray savedCrewIds = item.optJSONArray("crewIds");
                if (savedCrewIds != null) {
                    for (int crewIndex = 0; crewIndex < savedCrewIds.length(); crewIndex++) {
                        String crewId = savedCrewIds.optString(crewIndex, "").trim();
                        if (!crewId.isEmpty()) crewIds.add(crewId);
                    }
                }
                Object rawOutcome = item.opt("won");
                Boolean won = rawOutcome instanceof Boolean ? (Boolean) rawOutcome : null;
                records.add(new BattleHistoryStats.Record(
                        item.optString("profile", ""),
                        item.optString("rules", ""),
                        crewIds,
                        won
                ));
            }
        }

        String scriptKey = scriptKey(script);
        BattleHistoryStats.Summary stats = new BattleHistoryStats().summarize(
                records, activeProfile, scriptKey, selectedCrewIds);
        List<StrategyAnalyzer.Diagnostic> diagnostics = new StrategyAnalyzer().analyze(
                catalog, rules, stats.getWins(), stats.getLosses());
        return new AnalysisReport(catalog.conditionCount(), catalog.actionCount(), diagnostics, stats);
    }

    public static String scriptKey(JSONArray script) {
        StringBuilder key = new StringBuilder();
        if (script == null) return key.toString();
        for (int i = 0; i < script.length(); i++) {
            JSONObject command = script.optJSONObject(i);
            if (command == null) continue;
            key.append(command.optString("condition_code", "").trim())
                    .append("->")
                    .append(command.optString("action_code", "").trim())
                    .append('\n');
        }
        return key.toString();
    }

    public static final class AnalysisReport {
        private final int conditionCount;
        private final int actionCount;
        private final List<StrategyAnalyzer.Diagnostic> diagnostics;
        private final List<String> findings;
        private final BattleHistoryStats.Summary historyStats;

        AnalysisReport(int conditionCount, int actionCount,
                       List<StrategyAnalyzer.Diagnostic> diagnostics,
                       BattleHistoryStats.Summary historyStats) {
            this.conditionCount = conditionCount;
            this.actionCount = actionCount;
            this.diagnostics = Collections.unmodifiableList(new ArrayList<>(diagnostics));
            List<String> messages = new ArrayList<>();
            for (StrategyAnalyzer.Diagnostic diagnostic : diagnostics) messages.add(diagnostic.getMessage());
            this.findings = Collections.unmodifiableList(messages);
            this.historyStats = historyStats;
        }
        public int getConditionCount() { return conditionCount; }
        public int getActionCount() { return actionCount; }
        public List<StrategyAnalyzer.Diagnostic> getDiagnostics() { return diagnostics; }
        public List<String> getFindings() { return findings; }
        public BattleHistoryStats.Summary getHistoryStats() { return historyStats; }
    }
}
