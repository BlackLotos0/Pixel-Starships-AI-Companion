package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable AI command metadata supplied by the application asset loader. */
public final class AiRuleCatalog {
    private final Map<String, Entry> conditions;
    private final Map<String, Entry> actions;

    public AiRuleCatalog(List<Entry> entries) {
        Map<String, Entry> conditionMap = new LinkedHashMap<>();
        Map<String, Entry> actionMap = new LinkedHashMap<>();
        if (entries != null) {
            for (Entry entry : entries) {
                if (entry == null) continue;
                Map<String, Entry> target = entry.isCondition() ? conditionMap
                        : entry.isAction() ? actionMap : null;
                if (target == null) continue;
                if (target.putIfAbsent(entry.getCode(), entry) != null) {
                    throw new IllegalArgumentException("Duplicate AI catalog code: " + entry.getCode());
                }
            }
        }
        conditions = Collections.unmodifiableMap(conditionMap);
        actions = Collections.unmodifiableMap(actionMap);
    }

    public Entry condition(String code) { return conditions.get(code); }
    public Entry action(String code) { return actions.get(code); }
    public int conditionCount() { return conditions.size(); }
    public int actionCount() { return actions.size(); }
    public List<Entry> entries() {
        List<Entry> all = new ArrayList<>(conditions.values());
        all.addAll(actions.values());
        return Collections.unmodifiableList(all);
    }

    public static final class Entry {
        private final String code;
        private final String kind;
        private final String nameEn;
        private final String nameRu;
        private final String requiredResearchRu;

        public Entry(String code, String kind, String nameEn, String nameRu, String requiredResearchRu) {
            this.code = requireText(code, "code");
            this.kind = requireText(kind, "kind");
            this.nameEn = nameEn == null ? "" : nameEn;
            this.nameRu = nameRu == null ? "" : nameRu;
            this.requiredResearchRu = requiredResearchRu == null ? "-" : requiredResearchRu;
        }
        private static String requireText(String value, String field) {
            if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(field + " is required");
            return value.trim();
        }
        public String getCode() { return code; }
        public String getKind() { return kind; }
        public String getNameEn() { return nameEn; }
        public String getNameRu() { return nameRu; }
        public String getRequiredResearchRu() { return requiredResearchRu; }
        public boolean isCondition() { return "condition".equals(kind); }
        public boolean isAction() { return "action".equals(kind); }
        public String getDisplayName() { return nameRu.isEmpty() ? nameEn : nameEn + " — " + nameRu; }
    }
}
