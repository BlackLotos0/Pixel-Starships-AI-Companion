package com.blacklotos0.pixelstarships.data.ai;

import com.blacklotos0.pixelstarships.core.AiRuleCatalog;
import com.blacklotos0.pixelstarships.core.BattleHistoryStats;
import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Converts saved Android JSON into core models and runs the evidence-bounded analyzer. */
public final class AiScriptAnalysisService {
    public AnalysisReport analyze(AiRuleCatalog catalog, JSONArray script, JSONArray history,
                                  String activeProfile, List<String> selectedCrewIds) {
        return analyze(catalog, script, history, activeProfile, selectedCrewIds, scriptKey(script));
    }

    /** Uses the exact key persisted by the current app so pre-existing profile/scenario history remains visible. */
    public AnalysisReport analyze(AiRuleCatalog catalog, JSONArray script, JSONArray history,
                                  String activeProfile, List<String> selectedCrewIds, String historyKey) {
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
                    command.optString("condition_name", ""),
                    command.optString("action_code", ""),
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

        String matchingHistoryKey = historyKey == null || historyKey.trim().isEmpty()
                ? scriptKey(script) : historyKey;
        BattleHistoryStats.Summary stats = new BattleHistoryStats().summarize(
                records, activeProfile, matchingHistoryKey, selectedCrewIds);
        List<StrategyAnalyzer.Diagnostic> diagnostics = new StrategyAnalyzer(catalog).analyze(
                catalog, rules, stats.getWins(), stats.getLosses());
        return new AnalysisReport(catalog, rules, diagnostics, stats,
                activeProfile, matchingHistoryKey, selectedCrewIds);
    }

    public static String scriptKey(JSONArray script) {
        StringBuilder key = new StringBuilder();
        if (script == null) return key.toString();
        for (int i = 0; i < script.length(); i++) {
            JSONObject command = script.optJSONObject(i);
            if (command == null) {
                key.append("<null-row>\n");
                continue;
            }
            appendHistoryKeyPart(key, command.optString("condition_code", ""),
                    command.optString("condition_name", ""), "condition");
            key.append("->");
            appendHistoryKeyPart(key, command.optString("action_code", ""),
                    command.optString("action_name", ""), "action");
            key.append('\n');
        }
        return key.toString();
    }

    private static void appendHistoryKeyPart(StringBuilder key, String code, String savedName, String kind) {
        String normalizedCode = code == null ? "" : code.trim();
        if (!normalizedCode.isEmpty()) {
            key.append(normalizedCode);
            return;
        }
        String normalizedName = savedName == null ? "" : savedName.trim()
                .toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("\\s+", " ");
        key.append("<missing-").append(kind).append("-code:")
                .append(normalizedName.length()).append(':').append(normalizedName).append('>');
    }

    public static final class AnalysisReport {
        private final AiRuleCatalog catalog;
        private final int conditionCount;
        private final int actionCount;
        private final List<StrategyAnalyzer.Rule> rules;
        private final List<StrategyAnalyzer.Diagnostic> diagnostics;
        private final List<String> findings;
        private final BattleHistoryStats.Summary historyStats;
        private final String activeProfile;
        private final String scriptKey;
        private final List<String> selectedCrewIds;

        AnalysisReport(AiRuleCatalog catalog,
                       List<StrategyAnalyzer.Rule> rules,
                       List<StrategyAnalyzer.Diagnostic> diagnostics,
                       BattleHistoryStats.Summary historyStats, String activeProfile,
                       String scriptKey, List<String> selectedCrewIds) {
            this.catalog = catalog;
            this.conditionCount = catalog.conditionCount();
            this.actionCount = catalog.actionCount();
            this.rules = Collections.unmodifiableList(new ArrayList<>(rules));
            this.diagnostics = Collections.unmodifiableList(new ArrayList<>(diagnostics));
            List<String> messages = new ArrayList<>();
            for (StrategyAnalyzer.Diagnostic diagnostic : diagnostics) messages.add(diagnostic.getMessage());
            this.findings = Collections.unmodifiableList(messages);
            this.historyStats = historyStats;
            this.activeProfile = activeProfile == null ? "" : activeProfile;
            this.scriptKey = scriptKey == null ? "" : scriptKey;
            this.selectedCrewIds = selectedCrewIds == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(selectedCrewIds));
        }
        public int getConditionCount() { return conditionCount; }
        public int getActionCount() { return actionCount; }
        public List<StrategyAnalyzer.Diagnostic> getDiagnostics() { return diagnostics; }
        public List<String> getFindings() { return findings; }
        public BattleHistoryStats.Summary getHistoryStats() { return historyStats; }

        private static void appendCatalogueProvenance(JSONObject row, String prefix,
                                                       AiRuleCatalog.Entry entry) throws JSONException {
            row.put(prefix + "_catalog_match", entry != null);
            if (entry == null) return;
            row.put(prefix + "_catalog_name_en", entry.getNameEn());
            row.put(prefix + "_catalog_name_ru", entry.getNameRu());
            row.put(prefix + "_catalog_description_ru", entry.getDescription());
            row.put(prefix + "_required_research", entry.getRequiredResearch());
            row.put(prefix + "_semantics_verified", entry.isSemanticsVerified());
            row.put(prefix + "_source", entry.getSource());
            row.put(prefix + "_description_source_class", entry.getDescriptionSourceClass());
            row.put(prefix + "_description_source_url", entry.getDescriptionSourceUrl());
        }

        /** Stable, machine-readable report; diagnostic messages remain supplementary display text. */
        public JSONObject toJson() throws JSONException {
            JSONObject root = new JSONObject();
            root.put("schema_version", 1);
            JSONObject catalogJson = new JSONObject();
            catalogJson.put("condition_count", conditionCount);
            catalogJson.put("action_count", actionCount);
            root.put("catalog", catalogJson);

            JSONArray ruleRows = new JSONArray();
            for (int i = 0; i < rules.size(); i++) {
                StrategyAnalyzer.Rule rule = rules.get(i);
                JSONObject row = new JSONObject();
                row.put("line_number", i + 1);
                row.put("present", rule != null);
                if (rule != null) {
                    row.put("condition_code", rule.getConditionCode());
                    row.put("action_code", rule.getActionCode());
                    row.put("condition_name_saved", rule.getConditionName());
                    row.put("action_name_saved", rule.getActionName());
                    appendCatalogueProvenance(row, "condition", this.catalog.condition(rule.getConditionCode()));
                    appendCatalogueProvenance(row, "action", this.catalog.action(rule.getActionCode()));
                }
                ruleRows.put(row);
            }
            root.put("rules", ruleRows);

            JSONArray diagnosticRows = new JSONArray();
            int errors = 0;
            int warnings = 0;
            int information = 0;
            for (StrategyAnalyzer.Diagnostic diagnostic : diagnostics) {
                JSONObject row = new JSONObject();
                row.put("code", diagnostic.getCode());
                row.put("severity", diagnostic.getSeverity().name().toLowerCase(java.util.Locale.ROOT));
                row.put("line_number", diagnostic.getLineNumber());
                row.put("message", diagnostic.getMessage());
                diagnosticRows.put(row);
                if (diagnostic.getSeverity() == StrategyAnalyzer.Severity.ERROR) errors++;
                else if (diagnostic.getSeverity() == StrategyAnalyzer.Severity.WARNING) warnings++;
                else information++;
            }
            root.put("diagnostics", diagnosticRows);
            JSONObject scope = new JSONObject();
            scope.put("profile", activeProfile);
            scope.put("script_key", scriptKey);
            JSONArray crewIds = new JSONArray();
            for (String crewId : selectedCrewIds) crewIds.put(crewId);
            scope.put("selected_crew_ids", crewIds);
            root.put("scope", scope);
            JSONObject counts = new JSONObject();
            counts.put("errors", errors);
            counts.put("warnings", warnings);
            counts.put("information", information);
            root.put("diagnostic_counts", counts);

            JSONObject history = new JSONObject();
            history.put("wins", historyStats.getWins());
            history.put("losses", historyStats.getLosses());
            history.put("unscoped_legacy_records", historyStats.getUnscopedLegacyRecords());
            history.put("unscoped_crew_records", historyStats.getUnscopedCrewRecords());
            history.put("invalid_outcome_records", historyStats.getInvalidOutcomeRecords());
            history.put("distinct_crew_pair_count", historyStats.getDistinctCrewPairCount());
            history.put("filtered_by_crew_pair", historyStats.isFilteredByCrewPair());
            root.put("history", history);
            return root;
        }
    }
}
