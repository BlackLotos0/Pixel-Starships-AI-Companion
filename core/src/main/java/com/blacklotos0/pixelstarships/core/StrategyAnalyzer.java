package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

/** Performs deterministic, data-only diagnostics for an AI script and its matching battle history. */
public final class StrategyAnalyzer {
    private final AiRuleCatalog catalog;

    public StrategyAnalyzer(AiRuleCatalog catalog) {
        if (catalog == null) throw new IllegalArgumentException("catalog is required");
        this.catalog = catalog;
    }

    public AnalysisResult analyze(List<Rule> rules, List<BattleRecord> history) {
        return analyze(rules, history, scenarioKey(rules));
    }

    /** Uses the exact persistence key attached to the active scenario's battle records. */
    public AnalysisResult analyze(List<Rule> rules, List<BattleRecord> history, String historyKey) {
        return analyze(rules, history, historyKey, null);
    }

    /** Counts pre-versioning named-scenario records separately; their command version is unknown. */
    public AnalysisResult analyze(List<Rule> rules, List<BattleRecord> history,
                                  String historyKey, String legacyHistoryKey) {
        List<Rule> safeRules = rules == null ? new ArrayList<>() : rules;
        List<BattleRecord> safeHistory = history == null ? new ArrayList<>() : history;
        List<String> findings = new ArrayList<>();
        Map<String, Map<String, String>> actionsByCondition = new HashMap<>();
        Set<String> seenPairs = new HashSet<>();
        for (int i = 0; i < safeRules.size(); i++) {
            Rule rule = safeRules.get(i);
            if (rule == null) continue;
            AiRuleCatalog.Entry condition = catalog.condition(rule.conditionCode);
            AiRuleCatalog.Entry action = catalog.action(rule.actionCode);
            String conditionName = condition == null ? rule.conditionName : condition.getDisplayName();
            String actionName = action == null ? rule.actionName : action.getDisplayName();
            if (condition == null) findings.add("Команда " + (i + 1) + ": код условия "
                    + rule.conditionCode + " отсутствует в каталоге; смысл не проверен.");
            if (action == null) findings.add("Команда " + (i + 1) + ": код действия "
                    + rule.actionCode + " отсутствует в каталоге; смысл не проверен.");
            String pairKey = rule.conditionCode + "\u0000" + rule.actionCode;
            if (!seenPairs.add(pairKey)) {
                findings.add("Команда " + (i + 1) + ": точная пара условия/действия уже встречалась ("
                        + conditionName + " → " + actionName + ").");
            }
            Map<String, String> actions = actionsByCondition.computeIfAbsent(
                    rule.conditionCode, ignored -> new HashMap<>());
            if (!actions.isEmpty() && !actions.containsKey(rule.actionCode)) {
                String previousName = actions.values().iterator().next();
                findings.add("Команда " + (i + 1) + ": конфликт действий для повторяющегося условия «"
                        + conditionName + "»: «" + previousName + "» и «" + actionName
                        + "». Проверьте приоритет и порядок команд.");
            }
            actions.putIfAbsent(rule.actionCode, actionName);
        }
        int wins = 0;
        int losses = 0;
        int unknownVersionWins = 0;
        int unknownVersionLosses = 0;
        String matchingKey = historyKey == null ? scenarioKey(safeRules) : historyKey;
        for (BattleRecord battle : safeHistory) {
            if (battle == null) continue;
            if (matchingKey.equals(battle.rulesKey)) {
                if (battle.won) wins++; else losses++;
            } else if (legacyHistoryKey != null && legacyHistoryKey.equals(battle.rulesKey)) {
                if (battle.won) unknownVersionWins++; else unknownVersionLosses++;
            }
        }
        if (unknownVersionWins + unknownVersionLosses > 0) {
            findings.add("Старая история (версия неизвестна): " + unknownVersionWins
                    + " побед, " + unknownVersionLosses + " поражений. Эти бои не включены в статистику текущей версии.");
        }
        if (safeRules.isEmpty()) findings.add("Добавьте команды из встроенного каталога условий и действий.");
        if (wins + losses >= 5 && losses > wins) {
            findings.add("По этому сценарию в вашей истории больше поражений: "
                    + losses + " против " + wins + ".");
        }
        if (findings.isEmpty()) findings.add("Повторяющихся условий нет; игровые эффекты и совместимость не симулируются.");
        return new AnalysisResult(findings, safeRules.size(), catalog.conditionCount(),
                catalog.actionCount(), wins, losses, unknownVersionWins, unknownVersionLosses);
    }

    /** Legacy key used before command-version tracking was introduced. */
    public static String legacyNamedScenarioKey(String profile, String scenarioId) {
        return "profile:" + (profile == null ? "" : profile)
                + ":scenario:" + (scenarioId == null ? "" : scenarioId);
    }

    /** Stable scenario identity plus exact rule content keeps battle statistics version-specific. */
    public static String namedScenarioKey(String profile, String scenarioId, List<Rule> rules) {
        return "profile:" + (profile == null ? "" : profile)
                + ":scenario:" + (scenarioId == null ? "" : scenarioId)
                + ":rules:" + scenarioKey(rules);
    }

    public static String scenarioKey(List<Rule> rules) {
        StringBuilder key = new StringBuilder();
        if (rules != null) for (Rule rule : rules) {
            if (rule != null) key.append(rule.conditionCode).append("->")
                    .append(rule.actionCode).append('\n');
        }
        return key.toString();
    }

    public static final class Rule {
        private final String conditionCode, conditionName, actionCode, actionName;
        public Rule(String conditionCode, String conditionName, String actionCode, String actionName) {
            this.conditionCode = text(conditionCode); this.conditionName = text(conditionName);
            this.actionCode = text(actionCode); this.actionName = text(actionName);
        }
        private static String text(String value) { return value == null ? "" : value; }
    }

    public static final class BattleRecord {
        private final String rulesKey; private final boolean won;
        public BattleRecord(String rulesKey, boolean won) { this.rulesKey = rulesKey == null ? "" : rulesKey; this.won = won; }
    }

    public static final class AnalysisResult {
        private final List<String> findings; private final int commandCount, conditionCount, actionCount, wins, losses;
        private final int unknownVersionWins, unknownVersionLosses;
        private AnalysisResult(List<String> findings, int commandCount, int conditionCount, int actionCount,
                               int wins, int losses, int unknownVersionWins, int unknownVersionLosses) {
            this.findings = java.util.Collections.unmodifiableList(new ArrayList<>(findings));
            this.commandCount = commandCount; this.conditionCount = conditionCount; this.actionCount = actionCount;
            this.wins = wins; this.losses = losses;
            this.unknownVersionWins = unknownVersionWins; this.unknownVersionLosses = unknownVersionLosses;
        }
        public List<String> getFindings() { return findings; }
        public int getCommandCount() { return commandCount; }
        public int getConditionCount() { return conditionCount; }
        public int getActionCount() { return actionCount; }
        public int getWins() { return wins; }
        public int getLosses() { return losses; }
        public int getUnknownVersionWins() { return unknownVersionWins; }
        public int getUnknownVersionLosses() { return unknownVersionLosses; }
    }
}
