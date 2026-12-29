package com.blacklotos0.pixelstarships.data.ai;

import com.blacklotos0.pixelstarships.core.AiRuleCatalog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Loads and validates the single bundled AI command catalogue for UI and analysis. */
public final class AiCatalogRepository {
    private static final int MAX_CATALOG_BYTES = 2 * 1024 * 1024;

    public CatalogSnapshot load(InputStream input) throws IOException, JSONException {
        if (input == null) throw new IllegalArgumentException("Catalogue input is required");
        byte[] data = readBounded(input);
        JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));
        if (!"PSS1".equals(root.optString("game", ""))) {
            throw new JSONException("AI catalogue is not marked for PSS1");
        }
        JSONArray commands = root.getJSONArray("commands");

        List<JSONObject> conditionRows = new ArrayList<>();
        List<JSONObject> actionRows = new ArrayList<>();
        Map<String, Integer> conditionLabelCounts = new HashMap<>();
        Map<String, Integer> actionLabelCounts = new HashMap<>();
        Map<String, Integer> conditionDescriptionCounts = new HashMap<>();
        Map<String, Integer> actionDescriptionCounts = new HashMap<>();

        for (int i = 0; i < commands.length(); i++) {
            JSONObject entry = commands.getJSONObject(i);
            String kind = entry.optString("kind", "");
            String code = entry.optString("id", "").trim();
            String english = entry.optString("name_en", "").trim();
            if ((!"condition".equals(kind) && !"action".equals(kind))
                    || code.isEmpty() || english.isEmpty()) {
                throw new JSONException("Invalid AI catalogue row at index " + i);
            }
            List<JSONObject> rows = "condition".equals(kind) ? conditionRows : actionRows;
            rows.add(entry);
            String base = baseDisplay(entry);
            Map<String, Integer> labels = "condition".equals(kind) ? conditionLabelCounts : actionLabelCounts;
            Map<String, Integer> descriptions = "condition".equals(kind)
                    ? conditionDescriptionCounts : actionDescriptionCounts;
            labels.put(base, labels.getOrDefault(base, 0) + 1);
            String descriptionKey = base + "::" + entry.optString("description_ru", "").trim();
            descriptions.put(descriptionKey, descriptions.getOrDefault(descriptionKey, 0) + 1);
        }

        Map<String, JSONObject> conditions = new LinkedHashMap<>();
        Map<String, JSONObject> actions = new LinkedHashMap<>();
        List<String> conditionLabels = new ArrayList<>();
        List<String> actionLabels = new ArrayList<>();
        Map<String, Integer> conditionOccurrences = new HashMap<>();
        Map<String, Integer> actionOccurrences = new HashMap<>();

        appendRows(conditionRows, conditionLabelCounts, conditionDescriptionCounts,
                conditionOccurrences, conditions, conditionLabels);
        appendRows(actionRows, actionLabelCounts, actionDescriptionCounts,
                actionOccurrences, actions, actionLabels);

        List<AiRuleCatalog.Entry> conditionModels = new ArrayList<>();
        List<AiRuleCatalog.Entry> actionModels = new ArrayList<>();
        for (JSONObject entry : conditionRows) conditionModels.add(toAnalyzerEntry(entry));
        for (JSONObject entry : actionRows) actionModels.add(toAnalyzerEntry(entry));
        AiRuleCatalog analyzerCatalog = new AiRuleCatalog(conditionModels, actionModels);

        JSONObject declaredCounts = root.getJSONObject("counts");
        int expectedConditions = declaredCounts.getInt("conditions");
        int expectedActions = declaredCounts.getInt("actions");
        if (analyzerCatalog.conditionCount() != expectedConditions
                || analyzerCatalog.actionCount() != expectedActions) {
            throw new JSONException("AI catalogue counts do not match declared metadata");
        }
        return new CatalogSnapshot(conditions, actions, conditionLabels, actionLabels, analyzerCatalog);
    }

    private static void appendRows(List<JSONObject> rows,
                                   Map<String, Integer> labelCounts,
                                   Map<String, Integer> descriptionCounts,
                                   Map<String, Integer> occurrences,
                                   Map<String, JSONObject> destination,
                                   List<String> labels) throws JSONException {
        for (JSONObject entry : rows) {
            String base = baseDisplay(entry);
            String display = base;
            if (labelCounts.getOrDefault(base, 0) > 1) {
                String description = entry.optString("description_ru", "").trim();
                String descriptionKey = base + "::" + description;
                if (!description.isEmpty() && descriptionCounts.getOrDefault(descriptionKey, 0) == 1) {
                    display += " — " + description;
                } else {
                    int occurrence = occurrences.getOrDefault(base, 0) + 1;
                    occurrences.put(base, occurrence);
                    display += " (вариант " + occurrence + ")";
                }
            }
            if (destination.containsKey(display)) {
                throw new JSONException("Duplicate AI catalogue display label: " + display);
            }
            destination.put(display, entry);
            labels.add(display);
        }
    }

    private static AiRuleCatalog.Entry toAnalyzerEntry(JSONObject entry) {
        return new AiRuleCatalog.Entry(
                entry.optString("id", ""),
                entry.optString("name_en", ""),
                entry.optString("name_ru", ""),
                entry.optString("required_research_ru", ""),
                entry.optString("description_ru", ""),
                entry.optBoolean("semantics_verified", false),
                entry.optString("source", ""),
                entry.optString("description_source_class", ""),
                entry.optString("description_source_url", "")
        );
    }

    private static String baseDisplay(JSONObject entry) {
        String english = entry.optString("name_en", "").trim();
        String russian = entry.optString("name_ru", "").trim();
        return english + (russian.isEmpty() || russian.equals(english) ? "" : " — " + russian);
    }

    public static JSONObject findUniqueByName(Map<String, JSONObject> entries, String name) {
        if (entries == null || name == null) return null;
        String normalized = normalizeName(name);
        if (normalized.isEmpty()) return null;
        JSONObject match = null;
        for (JSONObject entry : entries.values()) {
            if (normalized.equals(normalizeName(entry.optString("name_en", "")))
                    || normalized.equals(normalizeName(entry.optString("name_ru", "")))) {
                if (match != null) return null;
                match = entry;
            }
        }
        return match;
    }

    public static JSONObject resolveEntry(Map<String, JSONObject> entries, String code, String name) {
        if (code != null && !code.trim().isEmpty()) return findUniqueByCode(entries, code);
        return findUniqueByName(entries, name);
    }

    public static JSONObject findUniqueByCode(Map<String, JSONObject> entries, String code) {
        if (entries == null || code == null || code.trim().isEmpty()) return null;
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        JSONObject match = null;
        for (JSONObject entry : entries.values()) {
            if (normalized.equals(entry.optString("id", "").trim().toUpperCase(Locale.ROOT))) {
                if (match != null) return null;
                match = entry;
            }
        }
        return match;
    }

    private static String normalizeName(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT)
                .replace('ё', 'е').replaceAll("\\s+", " ");
    }

    private static byte[] readBounded(InputStream input) throws IOException {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > MAX_CATALOG_BYTES) throw new IOException("AI catalogue exceeds size limit");
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        }
    }

    public static final class CatalogSnapshot {
        private final Map<String, JSONObject> conditions;
        private final Map<String, JSONObject> actions;
        private final List<String> conditionLabels;
        private final List<String> actionLabels;
        private final AiRuleCatalog analyzerCatalog;

        CatalogSnapshot(Map<String, JSONObject> conditions, Map<String, JSONObject> actions,
                        List<String> conditionLabels, List<String> actionLabels,
                        AiRuleCatalog analyzerCatalog) {
            this.conditions = Collections.unmodifiableMap(new LinkedHashMap<>(conditions));
            this.actions = Collections.unmodifiableMap(new LinkedHashMap<>(actions));
            this.conditionLabels = Collections.unmodifiableList(new ArrayList<>(conditionLabels));
            this.actionLabels = Collections.unmodifiableList(new ArrayList<>(actionLabels));
            this.analyzerCatalog = analyzerCatalog;
        }
        public Map<String, JSONObject> getConditions() { return conditions; }
        public Map<String, JSONObject> getActions() { return actions; }
        public List<String> getConditionLabels() { return conditionLabels; }
        public List<String> getActionLabels() { return actionLabels; }
        public AiRuleCatalog getAnalyzerCatalog() { return analyzerCatalog; }
    }
}
