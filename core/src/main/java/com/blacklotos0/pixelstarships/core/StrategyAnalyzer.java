package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class StrategyAnalyzer {
    private static final Pattern RULE = Pattern.compile(
            "^WHEN\\s+(.+?)\\s*->\\s*(.+)$",
            Pattern.CASE_INSENSITIVE
    );

    public List<String> diagnose(String rulesText, int wins, int losses) {
        if (wins < 0 || losses < 0) {
            throw new IllegalArgumentException("Battle counts cannot be negative.");
        }
        List<String> findings = new ArrayList<>();
        Map<String, String> actionsByTrigger = new HashMap<>();
        String[] lines = rulesText == null ? new String[0] : rulesText.split("\\R");
        int ruleCount = 0;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = RULE.matcher(line);
            if (!matcher.matches()) {
                findings.add("Строка " + (i + 1)
                        + ": ожидается формат WHEN условие -> действие.");
                continue;
            }
            ruleCount++;
            String trigger = matcher.group(1).trim().toLowerCase(Locale.ROOT);
            String action = matcher.group(2).trim().toLowerCase(Locale.ROOT);
            String previousAction = actionsByTrigger.putIfAbsent(trigger, action);
            if (previousAction != null) {
                if (!previousAction.equals(action)) {
                    findings.add("Условие «" + matcher.group(1).trim()
                            + "» связано с разными действиями; проверьте приоритет.");
                } else {
                    findings.add("Повторяется правило для условия «" + matcher.group(1).trim() + "».");
                }
            }
        }

        if (ruleCount == 0) {
            findings.add("Не найдено ни одного правила в поддерживаемом текстовом формате.");
        }
        if (wins + losses >= 5 && losses > wins) {
            findings.add("В сохранённой истории поражений больше, чем побед ("
                    + losses + " против " + wins + "); проверьте последние настройки.");
        }
        if (findings.isEmpty()) {
            findings.add("Формат правил выглядит согласованным. Семантика игровых условий этим не проверяется.");
        }
        return findings;
    }
}
