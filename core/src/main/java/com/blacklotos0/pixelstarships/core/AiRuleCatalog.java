package com.blacklotos0.pixelstarships.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable lookup model for the bundled local reference catalogue. C/A codes are local indexes, not game IDs. */
public final class AiRuleCatalog {
    private final Map<String, Entry> conditions;
    private final Map<String, Entry> actions;

    public AiRuleCatalog(List<Entry> conditions, List<Entry> actions) {
        this.conditions = index(conditions, "C");
        this.actions = index(actions, "A");
    }

    private static Map<String, Entry> index(List<Entry> entries, String expectedPrefix) {
        if (entries == null) {
            throw new IllegalArgumentException("Catalogue entries must not be null.");
        }
        Map<String, Entry> indexed = new HashMap<>();
        for (Entry entry : entries) {
            if (entry == null) {
                throw new IllegalArgumentException("Catalogue must not contain null entries.");
            }
            if (!entry.getId().matches(expectedPrefix + "[0-9]{3,}")) {
                throw new IllegalArgumentException("Unexpected catalogue code: " + entry.getId());
            }
            if (indexed.put(entry.getId(), entry) != null) {
                throw new IllegalArgumentException("Duplicate catalogue code: " + entry.getId());
            }
        }
        return Collections.unmodifiableMap(indexed);
    }

    public Entry condition(String code) {
        return conditions.get(normalize(code));
    }

    public Entry action(String code) {
        return actions.get(normalize(code));
    }

    public int conditionCount() {
        return conditions.size();
    }

    public int actionCount() {
        return actions.size();
    }

    private static String normalize(String code) {
        return code == null ? "" : code.trim();
    }

    public static final class Entry {
        private final String id;
        private final String nameEn;
        private final String nameRu;
        private final String requiredResearch;
        private final String description;
        private final boolean semanticsVerified;
        private final String source;
        private final String descriptionSourceClass;
        private final String descriptionSourceUrl;

        public Entry(String id, String nameEn, String nameRu, String requiredResearch,
                     String description, boolean semanticsVerified, String source,
                     String descriptionSourceClass, String descriptionSourceUrl) {
            this.id = normalize(id);
            this.nameEn = normalize(nameEn);
            this.nameRu = normalize(nameRu);
            this.requiredResearch = normalize(requiredResearch);
            this.description = normalize(description);
            this.semanticsVerified = semanticsVerified;
            this.source = normalize(source);
            this.descriptionSourceClass = normalize(descriptionSourceClass);
            this.descriptionSourceUrl = normalize(descriptionSourceUrl);
            if (this.id.isEmpty() || this.nameEn.isEmpty()) {
                throw new IllegalArgumentException("Catalogue code and English label are required.");
            }
        }

        public String getId() { return id; }
        public String getNameEn() { return nameEn; }
        public String getNameRu() { return nameRu; }
        public String getRequiredResearch() { return requiredResearch; }
        public String getDescription() { return description; }
        public boolean isSemanticsVerified() { return semanticsVerified; }
        public String getSource() { return source; }
        public String getDescriptionSourceClass() { return descriptionSourceClass; }
        public String getDescriptionSourceUrl() { return descriptionSourceUrl; }

        public String getDisplayName() {
            return nameRu.isEmpty() ? nameEn : nameRu;
        }
    }
}
