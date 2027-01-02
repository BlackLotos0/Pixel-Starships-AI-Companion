package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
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

    /** Backwards-compatible message-only view for existing UI consumers. */
    public List<String> diagnose(AiRuleCatalog catalog, List<Rule> rules, int wins, int losses) {
        List<String> messages = new ArrayList<>();
        for (Diagnostic diagnostic : analyze(catalog, rules, wins, losses)) {
            messages.add(diagnostic.getMessage());
        }
        return messages;
    }

    /** Structured findings for UI filtering, exports, and future automated consumers. */
    public List<Diagnostic> analyze(AiRuleCatalog catalog, List<Rule> rules, int wins, int losses) {
        if (catalog == null) throw new IllegalArgumentException("A catalogue is required.");
        if (wins < 0 || losses < 0) throw new IllegalArgumentException("Battle counts must not be negative.");

        List<Diagnostic> findings = new ArrayList<>();
        List<Rule> safeRules = rules == null ? Collections.emptyList() : rules;
        Map<String, Set<String>> actionsByCondition = new HashMap<>();
        Set<String> exactPairs = new HashSet<>();
        boolean hasUnverifiedSemantics = false;
        int powerSetters = 0;
        boolean hasExplicitTargetSelection = false;
        List<Integer> targetDependentLines = new ArrayList<>();

        if (safeRules.isEmpty()) {
            add(findings, "EMPTY_SCRIPT", Severity.INFO, 0,
                    "Сценарий пуст: нет команд для анализа.");
        }
        if (safeRules.size() > 50) {
            add(findings, "SCRIPT_LIMIT_EXCEEDED", Severity.ERROR, 0,
                    "В сценарии " + safeRules.size() + " строк; это превышает известный лимит 50 команд.");
        }

        for (int i = 0; i < safeRules.size(); i++) {
            Rule rule = safeRules.get(i);
            int line = i + 1;
            if (rule == null) {
                add(findings, "INVALID_RULE", Severity.ERROR, line,
                        "Строка " + line + ": пустая или повреждённая команда.");
                continue;
            }

            AiRuleCatalog.Entry condition = catalog.condition(rule.getConditionCode());
            AiRuleCatalog.Entry action = catalog.action(rule.getActionCode());
            if (condition == null) {
                add(findings, "UNKNOWN_CONDITION", Severity.ERROR, line,
                        "Строка " + line + ": условие " + printable(rule.getConditionCode())
                                + " отсутствует в локальном каталоге; смысл не проверен.");
            }
            if (action == null) {
                add(findings, "UNKNOWN_ACTION", Severity.ERROR, line,
                        "Строка " + line + ": действие " + printable(rule.getActionCode())
                                + " отсутствует в локальном каталоге; смысл не проверен.");
            }
            if (condition != null) {
                addResearchNotice(findings, line, "условия", condition.getRequiredResearch());
                if (!condition.isSemanticsVerified()) {
                    add(findings, "UNVERIFIED_CONDITION_SEMANTICS", Severity.WARNING, line,
                            "Строка " + line + ": описание условия взято из каталога, но его поведение в игре отдельно не подтверждено.");
                    hasUnverifiedSemantics = true;
                }
            }
            if (action != null) {
                addResearchNotice(findings, line, "действия", action.getRequiredResearch());
                if (!action.isSemanticsVerified()) {
                    add(findings, "UNVERIFIED_ACTION_SEMANTICS", Severity.WARNING, line,
                            "Строка " + line + ": действие есть в каталоге, но его поведение в игре отдельно не подтверждено.");
                    hasUnverifiedSemantics = true;
                }
            }
            if (condition == null || action == null) continue;

            add(findings, "RULE_REFERENCE", Severity.INFO, line,
                    "Строка " + line + ": " + condition.getDisplayName()
                            + " → " + action.getDisplayName() + ".");
            checkSavedName(findings, line, "условия", rule.getConditionName(), condition.getNameEn());
            checkSavedName(findings, line, "действия", rule.getActionName(), action.getNameEn());

            String pair = condition.getId() + "->" + action.getId();
            if (!exactPairs.add(pair)) {
                add(findings, "DUPLICATE_RULE_PAIR", Severity.WARNING, line,
                        "Строка " + line + ": точная пара условия и действия уже встречалась; "
                                + "это повтор, но не доказанная ошибка.");
            }

            Set<String> actionsForCondition = actionsByCondition.computeIfAbsent(
                    condition.getId(), key -> new HashSet<>());
            if (!actionsForCondition.isEmpty() && !actionsForCondition.contains(action.getId())) {
                add(findings, "REPEATED_CONDITION", Severity.INFO, line,
                        "Строка " + line + ": это условие уже использовалось с другим действием. "
                                + "Порядок строк сохранён; несколько действий для одного условия не являются доказанной ошибкой, "
                                + "а приоритет и поведение движка игры не подтверждены.");
            }
            actionsForCondition.add(action.getId());

            String actionName = action.getNameEn();
            String conditionName = condition.getNameEn();
            if (actionName.startsWith("Target Enemy ") || actionName.startsWith("Target Own ") ||
                    actionName.startsWith("Target Friendly ")) hasExplicitTargetSelection = true;
            if (conditionName.startsWith("Target Room ")) targetDependentLines.add(line);
            if (actionName.contains("Power") && (actionName.startsWith("Set ") ||
                    actionName.startsWith("Increase ") || actionName.startsWith("Decrease "))) {
                powerSetters++;
                if ("None".equals(conditionName)) add(findings, "UNCONDITIONAL_POWER_RISK", Severity.WARNING, line,
                        "Строка " + line + ": постоянная настройка энергии с условием None может конфликтовать с другими настройками. Проверьте последовательность, это риск, а не доказанный сбой.");
            }
            if ("Target Another Room".equals(actionName)) {
                add(findings, "SAME_CATEGORY_RETARGET_RISK", Severity.WARNING, line,
                        "Строка " + line + ": по наблюдениям пользователя Target Another Room выбирает другую комнату той же категории; если альтернативы нет, может сохранить прежнюю цель. Совместимость зависит от ситуации.");
            }
            if (action.getNameEn().startsWith("Skip Next ")) {
                if (i + 1 < safeRules.size()) {
                    add(findings, "SKIP_NEXT_ADJACENT_RULE", Severity.INFO, line,
                            "Строка " + line + ": название действия каталога указывает на Skip Next; "
                                    + "следующая строка " + (line + 1) + " может быть связана с ним. "
                                    + "Семантика этой записи не подтверждена; это не доказательство фактического пропуска.");
                } else {
                    add(findings, "SKIP_NEXT_AT_END", Severity.WARNING, line,
                            "Строка " + line + ": действие Skip Next стоит последним; следующей строки в сценарии нет. "
                                    + "Фактическое поведение не подтверждено.");
                }
            }
        }

        if (powerSetters > 1) add(findings, "MULTIPLE_POWER_SETTERS", Severity.WARNING, 0,
                "В сценарии несколько настроек мощности (" + powerSetters + "). Проверьте, не отменяют ли они друг друга в конкретных состояниях; это не доказанная ошибка.");
        if (!hasExplicitTargetSelection) for (int line : targetDependentLines) {
            add(findings, "TARGET_CONTEXT_UNSPECIFIED", Severity.INFO, line,
                    "Строка " + line + ": условие относится к текущей цели; явный выбор цели в этом сценарии не обнаружен. Цель могла быть назначена вне сценария, поэтому результат неизвестен.");
        }
        add(findings, "CATALOG_SUMMARY", Severity.INFO, 0,
                "Локальный каталог: " + catalog.conditionCount() + " условий и "
                        + catalog.actionCount() + " действий. Коды C/A — индексы справочника, не игровые ID.");
        if (hasUnverifiedSemantics) {
            add(findings, "UNVERIFIED_SEMANTICS", Severity.WARNING, 0,
                    "Семантика одной или нескольких использованных записей каталога не подтверждена в текущей версии игры; "
                            + "совместимость и фактическое выполнение команд не симулируются.");
        }
        if (!safeRules.isEmpty()) {
            add(findings, "CONTROL_FLOW_UNVERIFIED", Severity.INFO, 0,
                    "Циклы и переходы между строками не подтверждаются: в локальном каталоге нет проверенной модели control-flow. "
                            + "Анализатор не объявляет цикл только по повторению условия или действия.");
        }
        long totalBattles = (long) wins + (long) losses;
        if (totalBattles >= 5L && losses > wins) {
            add(findings, "LOSS_HISTORY_EXCEEDS_WINS", Severity.WARNING, 0,
                    "В сохранённой истории поражений больше, чем побед ("
                            + losses + " против " + wins + "); это статистическое наблюдение, не доказательство причины.");
        }
        return Collections.unmodifiableList(findings);
    }

    private static void addResearchNotice(List<Diagnostic> findings, int line, String kind, String research) {
        if (research != null && !research.trim().isEmpty() && !"-".equals(research.trim())) {
            add(findings, "RESEARCH_METADATA", Severity.INFO, line,
                    "Строка " + line + ": для " + kind + " в каталоге указано исследование «"
                            + research.trim() + "». Наличие исследования у игрока не проверено.");
        }
    }

    private static void checkSavedName(List<Diagnostic> findings, int line, String kind,
                                       String savedName, String catalogueName) {
        if (savedName != null && !savedName.trim().isEmpty()
                && !savedName.trim().equalsIgnoreCase(catalogueName)) {
            add(findings, "STALE_SAVED_NAME", Severity.WARNING, line,
                    "Строка " + line + ": сохранённое название " + kind
                            + " отличается от текущего каталога; для поиска использован код записи.");
        }
    }

    private static void add(List<Diagnostic> findings, String code, Severity severity,
                            int lineNumber, String message) {
        findings.add(new Diagnostic(code, severity, lineNumber, message));
    }

    private static String printable(String value) {
        return value == null || value.trim().isEmpty() ? "(пустой код)" : value.trim();
    }

    public enum Severity { INFO, WARNING, ERROR }

    public static final class Diagnostic {
        private final String code;
        private final Severity severity;
        private final int lineNumber;
        private final String message;

        Diagnostic(String code, Severity severity, int lineNumber, String message) {
            this.code = code;
            this.severity = severity;
            this.lineNumber = lineNumber;
            this.message = message;
        }
        public String getCode() { return code; }
        public Severity getSeverity() { return severity; }
        /** 1-based rule line, or 0 for a script-wide finding. */
        public int getLineNumber() { return lineNumber; }
        public String getMessage() { return message; }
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
        public String getConditionCode() { return conditionCode; }
        public String getConditionName() { return conditionName; }
        public String getActionCode() { return actionCode; }
        public String getActionName() { return actionName; }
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
