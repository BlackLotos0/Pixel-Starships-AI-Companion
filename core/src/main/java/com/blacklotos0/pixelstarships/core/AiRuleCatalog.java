package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable AI command catalogue with compatibility for both legacy editor and structured analysis APIs. */
public final class AiRuleCatalog {
    private final Map<String, Entry> conditions;
    private final Map<String, Entry> actions;

    /** Legacy constructor used by the existing profile-backed editor. */
    public AiRuleCatalog(List<Entry> entries) {
        Map<String, Entry> conditionMap = new LinkedHashMap<>();
        Map<String, Entry> actionMap = new LinkedHashMap<>();
        if (entries != null) for (Entry entry : entries) {
            if (entry == null) continue;
            Map<String, Entry> target = entry.isCondition() ? conditionMap : entry.isAction() ? actionMap : null;
            if (target == null) continue;
            if (target.putIfAbsent(entry.getCode(), entry) != null)
                throw new IllegalArgumentException("Duplicate AI catalog code: " + entry.getCode());
        }
        conditions = Collections.unmodifiableMap(conditionMap);
        actions = Collections.unmodifiableMap(actionMap);
    }

    /** Structured catalogue constructor used by the PR4 repository. */
    public AiRuleCatalog(List<Entry> conditions, List<Entry> actions) {
        this.conditions = index(conditions, "C");
        this.actions = index(actions, "A");
    }

    private static Map<String, Entry> index(List<Entry> entries, String prefix) {
        if (entries == null) throw new IllegalArgumentException("Catalogue entries must not be null.");
        Map<String, Entry> indexed = new LinkedHashMap<>();
        for (Entry entry : entries) {
            if (entry == null) throw new IllegalArgumentException("Catalogue must not contain null entries.");
            if (!entry.getId().matches(prefix + "[0-9]{3,}"))
                throw new IllegalArgumentException("Unexpected catalogue code: " + entry.getId());
            if (indexed.put(entry.getId(), entry) != null)
                throw new IllegalArgumentException("Duplicate catalogue code: " + entry.getId());
        }
        return Collections.unmodifiableMap(indexed);
    }

    public Entry condition(String code) { return conditions.get(normalize(code)); }
    public Entry action(String code) { return actions.get(normalize(code)); }
    public int conditionCount() { return conditions.size(); }
    public int actionCount() { return actions.size(); }
    public List<Entry> entries() {
        List<Entry> all = new ArrayList<>(conditions.values());
        all.addAll(actions.values());
        return Collections.unmodifiableList(all);
    }
    private static String normalize(String value) { return value == null ? "" : value.trim(); }

    public static final class Entry {
        private final String code;
        private final String kind;
        private final String nameEn;
        private final String nameRu;
        private final String requiredResearchRu;
        private final String description;
        private final boolean semanticsVerified;
        private final String source;
        private final String descriptionSourceClass;
        private final String descriptionSourceUrl;

        /** Legacy editor constructor. */
        public Entry(String code, String kind, String nameEn, String nameRu, String requiredResearchRu) {
            this.code = requireText(code, "code");
            this.kind = requireText(kind, "kind");
            this.nameEn = normalize(nameEn);
            this.nameRu = normalize(nameRu);
            this.requiredResearchRu = requiredResearchRu == null ? "-" : requiredResearchRu;
            this.description = "";
            this.semanticsVerified = false;
            this.source = "";
            this.descriptionSourceClass = "";
            this.descriptionSourceUrl = "";
        }

        /** Structured repository constructor. */
        public Entry(String id, String nameEn, String nameRu, String requiredResearch,
                     String description, boolean semanticsVerified, String source,
                     String descriptionSourceClass, String descriptionSourceUrl) {
            this.code = requireText(id, "id");
            this.kind = "";
            this.nameEn = requireText(nameEn, "nameEn");
            this.nameRu = normalize(nameRu);
            this.requiredResearchRu = requiredResearch == null ? "-" : requiredResearch;
            this.description = normalize(description);
            this.semanticsVerified = semanticsVerified;
            this.source = normalize(source);
            this.descriptionSourceClass = normalize(descriptionSourceClass);
            this.descriptionSourceUrl = normalize(descriptionSourceUrl);
        }

        private static String requireText(String value, String field) {
            if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(field + " is required");
            return value.trim();
        }
        private static String normalize(String value) { return value == null ? "" : value.trim(); }
        public String getCode() { return code; }
        public String getId() { return code; }
        public String getKind() { return kind; }
        public String getNameEn() { return nameEn; }
        public String getNameRu() { return nameRu; }
        public String getRequiredResearchRu() { return requiredResearchRu; }
        public String getRequiredResearch() { return requiredResearchRu; }
        public String getDescription() { return description; }
        public boolean isSemanticsVerified() { return semanticsVerified; }
        public String getSource() { return source; }
        public String getDescriptionSourceClass() { return descriptionSourceClass; }
        public String getDescriptionSourceUrl() { return descriptionSourceUrl; }
        public boolean isCondition() { return "condition".equals(kind); }
        public boolean isAction() { return "action".equals(kind); }
        public String getDisplayName() { return nameRu.isEmpty() ? nameEn : nameEn + " — " + nameRu; }
    }
}
