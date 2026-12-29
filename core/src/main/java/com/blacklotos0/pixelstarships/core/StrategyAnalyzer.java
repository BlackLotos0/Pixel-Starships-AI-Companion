package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Analyses local catalogue references without claiming to emulate the game's runtime. */
public final class StrategyAnalyzer {
    public List<String> diagnose(AiRuleCatalog catalog, List<Rule> rules, int wins, int losses) {
        if (catalog == null) {
            throw new IllegalArgumentException("A catalogue is required.");
        }
        if (wins < 0 || losses < 0) {
            throw new IllegalArgumentException("Battle counts must not be negative.");
        }

        List<String> findings = new ArrayList<>();
        List<Rule> safeRules = rules == null ? new ArrayList<>() : rules;
        Map<String, Set<String>> actionsByCondition = new HashMap<>();
        Set<String> exactPairs = new HashSet<>();
        boolean hasUnverifiedSemantics = false;

        if (safeRules.isEmpty()) {
            findings.add("Сценарий пуст: нет команд для анализа.");
        }
        if (safeRules.size() > 50) {
            findings.add("В сценарии " + safeRules.size() + " строк; это превышает известный лимит 50 команд.");
        }

        for (int i = 0; i < safeRules.size(); i++) {
            Rule rule = safeRules.get(i);
            int line = i + 1;
            if (rule == null) {
                findings.add("Строка " + line + ": пустая или повреждённая команда.");
                continue;
            }

            AiRuleCatalog.Entry condition = catalog.condition(rule.getConditionCode());
            AiRuleCatalog.Entry action = catalog.action(rule.getActionCode());
            if (condition == null) {
                findings.add("Строка " + line + ": условие " + printable(rule.getConditionCode())
                        + " отсутствует в локальном каталоге; смысл не проверен.");
            }
            if (action == null) {
                findings.add("Строка " + line + ": действие " + printable(rule.getActionCode())
                        + " отсутствует в локальном каталоге; смысл не проверен.");
            }
            if (condition != null) {
                addResearchNotice(findings, line, "условия", condition.getRequiredResearch());
                hasUnverifiedSemantics |= !condition.isSemanticsVerified();
            }
            if (action != null) {
                addResearchNotice(findings, line, "действия", action.getRequiredResearch());
                hasUnverifiedSemantics |= !action.isSemanticsVerified();
            }
            if (condition == null || action == null) {
                continue;
            }

            findings.add("Строка " + line + ": " + condition.getDisplayName()
                    + " → " + action.getDisplayName() + ".");
            checkSavedName(findings, line, "условия", rule.getConditionName(), condition.getNameEn());
            checkSavedName(findings, line, "действия", rule.getActionName(), action.getNameEn());

            String pair = condition.getId() + "->" + action.getId();
            if (!exactPairs.add(pair)) {
                findings.add("Строка " + line + ": точная пара условия и действия уже встречалась; "
                        + "это повтор, но не доказанная ошибка.");
            }

            Set<String> actionsForCondition = actionsByCondition.computeIfAbsent(condition.getId(), key -> new HashSet<>());
            if (!actionsForCondition.isEmpty() && !actionsForCondition.contains(action.getId())) {
                findings.add("Строка " + line + ": это условие уже использовалось с другим действием. "
                        + "Порядок строк сохранён; несколько действий для одного условия не являются доказанной ошибкой, "
                        + "а приоритет и поведение движка игры не подтверждены.");
            }
            actionsForCondition.add(action.getId());

            if (action.getNameEn().startsWith("Skip Next ")) {
                if (i + 1 < safeRules.size()) {
                    findings.add("Строка " + line + ": название действия каталога указывает на Skip Next; "
                            + "следующая строка " + (line + 1) + " может быть связана с ним. "
                            + "Семантика этой записи не подтверждена; это не доказательство фактического пропуска.");
                } else {
                    findings.add("Строка " + line + ": действие Skip Next стоит последним; следующей строки в сценарии нет. "
                            + "Фактическое поведение не подтверждено.");
                }
            }
        }

        findings.add("Локальный каталог: " + catalog.conditionCount() + " условий и "
                + catalog.actionCount() + " действий. Коды C/A — индексы справочника, не игровые ID.");
        if (hasUnverifiedSemantics) {
            findings.add("Семантика одной или нескольких использованных записей каталога не подтверждена в текущей версии игры; "
                    + "совместимость и фактическое выполнение команд не симулируются.");
        }
        if (!safeRules.isEmpty()) {
            findings.add("Циклы и переходы между строками не подтверждаются: в локальном каталоге нет проверенной модели control-flow. "
                    + "Анализатор не объявляет цикл только по повторению условия или действия.");
        }
        long totalBattles = (long) wins + (long) losses;
        if (totalBattles >= 5L && losses > wins) {
            findings.add("В сохранённой истории поражений больше, чем побед ("
                    + losses + " против " + wins + "); это статистическое наблюдение, не доказательство причины.");
        }
        return findings;
    }

    private static void addResearchNotice(List<String> findings, int line, String kind, String research) {
        if (research != null && !research.trim().isEmpty() && !"-".equals(research.trim())) {
            findings.add("Строка " + line + ": для " + kind + " в каталоге указано исследование «"
                    + research.trim() + "». Наличие исследования у игрока не проверено.");
        }
    }

    private static void checkSavedName(List<String> findings, int line, String kind,
                                       String savedName, String catalogueName) {
        if (savedName != null && !savedName.trim().isEmpty()
                && !savedName.trim().equalsIgnoreCase(catalogueName)) {
            findings.add("Строка " + line + ": сохранённое название " + kind
                    + " отличается от текущего каталога; для поиска использован код записи.");
        }
    }

    private static String printable(String value) {
        return value == null || value.trim().isEmpty() ? "(пустой код)" : value.trim();
    }

    public static final class Rule {
        private final String conditionCode;
        private final String actionCode;
        private final String conditionName;
        private final String actionName;

        public Rule(String conditionCode, String actionCode, String conditionName, String actionName) {
            this.conditionCode = conditionCode == null ? "" : conditionCode.trim();
            this.actionCode = actionCode == null ? "" : actionCode.trim();
            this.conditionName = conditionName == null ? "" : conditionName.trim();
            this.actionName = actionName == null ? "" : actionName.trim();
        }

        public String getConditionCode() { return conditionCode; }
        public String getActionCode() { return actionCode; }
        public String getConditionName() { return conditionName; }
        public String getActionName() { return actionName; }
    }
}
