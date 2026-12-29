package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Evidence-gated structural audit. It never infers command semantics from labels. */
public final class AiScriptAudit {
    public static final int MAX_ROWS = 50;
    private AiScriptAudit() { }

    public static final class Row {
        public final String conditionCode, actionCode, roomName;
        public final boolean conditionVerified, actionVerified, researchAvailable, roomInstalled;
        public Row(String conditionCode, String actionCode, String roomName,
                   boolean conditionVerified, boolean actionVerified, boolean researchAvailable) {
            this(conditionCode, actionCode, roomName, conditionVerified, actionVerified, researchAvailable, true);
        }
        public Row(String conditionCode, String actionCode, String roomName,
                   boolean conditionVerified, boolean actionVerified, boolean researchAvailable, boolean roomInstalled) {
            this.roomName = clean(roomName); this.conditionCode = clean(conditionCode); this.actionCode = clean(actionCode);
            this.conditionVerified = conditionVerified; this.actionVerified = actionVerified;
            this.researchAvailable = researchAvailable; this.roomInstalled = roomInstalled;
        }
    }

    public static final class Result {
        public final int totalRows, structurallyValidRows, executableRows;
        public final List<String> findings;
        Result(int total, int valid, int executable, List<String> findings) {
            totalRows = total; structurallyValidRows = valid; executableRows = executable;
            this.findings = Collections.unmodifiableList(new ArrayList<>(findings));
        }
        public boolean isFullyExecutable() { return totalRows > 0 && executableRows == totalRows && findings.isEmpty(); }
    }

    public static boolean researchAvailable(String requiredResearch, Set<String> availableResearch) {
        String required = requiredResearch == null ? "" : requiredResearch.trim();
        if (required.isEmpty() || "-".equals(required)) return true;
        if (availableResearch == null) return false;
        for (String available : availableResearch) {
            if (available != null && required.equalsIgnoreCase(available.trim())) return true;
        }
        return false;
    }

    public static Result analyze(List<Row> rows) {
        List<Row> safe = rows == null ? Collections.<Row>emptyList() : rows;
        List<String> findings = new ArrayList<>(); int valid = 0, executable = 0;
        if (safe.size() > MAX_ROWS) findings.add("Превышен лимит AI: " + safe.size() + "/" + MAX_ROWS + " строк.");
        for (int i = 0; i < safe.size(); i++) {
            Row row = safe.get(i); String prefix = "Строка " + (i + 1) + ": ";
            if (row == null || row.conditionCode.isEmpty() || row.actionCode.isEmpty()) {
                findings.add(prefix + "не указаны Condition или Action."); continue;
            }
            valid++;
            if (!row.conditionVerified || !row.actionVerified) {
                findings.add(prefix + "семантика Condition/Action не подтверждена; исполнение заблокировано.");
                continue;
            }
            if (!row.researchAvailable) {
                findings.add(prefix + "не подтверждено наличие требуемого исследования.");
                continue;
            }
            if (row.roomName.isEmpty()) {
                findings.add(prefix + "не задан контекст отсека.");
                continue;
            }
            if (!row.roomInstalled) {
                findings.add(prefix + "отсек «" + row.roomName + "» отсутствует в активном макете.");
                continue;
            }
            executable++;
        }
        return new Result(safe.size(), valid, executable, findings);
    }

    private static String clean(String value) { return value == null ? "" : value.trim(); }
}
