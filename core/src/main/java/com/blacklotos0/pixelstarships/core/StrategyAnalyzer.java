package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class StrategyAnalyzer {
    private static final Pattern COMMAND = Pattern.compile("^(\\d+)\\s*->\\s*(\\d+)$");

    public List<String> diagnose(String rulesText, int wins, int losses, int researchLevel) {
        if (wins < 0 || losses < 0 || researchLevel < 0 || researchLevel > 1000) {
            throw new IllegalArgumentException("Battle counts and research level are out of range.");
        }
        List<String> findings = new ArrayList<>();
        Map<Integer, Integer> actionsByCondition = new HashMap<>();
        String[] lines = rulesText == null ? new String[0] : rulesText.split("\\R");
        int commandCount = 0;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = COMMAND.matcher(line);
            if (!matcher.matches()) {
                findings.add("Строка " + (i + 1)
                        + ": укажите ID условия и действия, например 33 -> 6.");
                continue;
            }
            int conditionId;
            int actionId;
            try {
                conditionId = Integer.parseInt(matcher.group(1));
                actionId = Integer.parseInt(matcher.group(2));
            } catch (NumberFormatException error) {
                findings.add("Строка " + (i + 1) + ": ID слишком велик.");
                continue;
            }
            commandCount++;

            AiRuleCatalog.Entry condition = AiRuleCatalog.condition(conditionId);
            AiRuleCatalog.Entry action = AiRuleCatalog.action(actionId);
            if (condition == null) {
                findings.add("Строка " + (i + 1) + ": ID условия " + conditionId
                        + " отсутствует в локальном каталоге; его смысл не проверен.");
            } else {
                findings.add("Строка " + (i + 1) + ": " + condition.getName()
                        + " -> " + (action == null ? "действие " + actionId : action.getName()) + ".");
                if (condition.getRequiredResearch() > researchLevel) {
                    findings.add("Строка " + (i + 1) + ": условие требует исследование уровня "
                            + condition.getRequiredResearch() + ".");
                }
            }
            if (action == null) {
                findings.add("Строка " + (i + 1) + ": ID действия " + actionId
                        + " отсутствует в локальном каталоге; его смысл не проверен.");
            } else if (action.getRequiredResearch() > researchLevel) {
                findings.add("Строка " + (i + 1) + ": действие требует исследование уровня "
                        + action.getRequiredResearch() + ".");
            }

            Integer previousAction = actionsByCondition.putIfAbsent(conditionId, actionId);
            if (previousAction != null) {
                if (previousAction == actionId) {
                    findings.add("Строка " + (i + 1) + ": точная пара условия/действия уже встречалась.");
                } else {
                    findings.add("Строка " + (i + 1) + ": это условие уже встречалось с другим действием; "
                            + "проверьте порядок команд.");
                }
            }
        }

        if (commandCount == 0) {
            findings.add("Не найдено команд в формате ID_условия -> ID_действия.");
        }
        if (wins + losses >= 5 && losses > wins) {
            findings.add("В сохранённой истории поражений больше, чем побед ("
                    + losses + " против " + wins + "); проверьте последние настройки.");
        }
        findings.add("Локальный каталог неполный: "
                + AiRuleCatalog.conditionCount() + " условий и "
                + AiRuleCatalog.actionCount() + " действий; неизвестные ID не считаются ошибкой.");
        return findings;
    }
}
