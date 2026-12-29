package com.blacklotos0.pixelstarships.ocr;

import com.blacklotos0.pixelstarships.core.CrewCatalog;
import com.blacklotos0.pixelstarships.core.CrewDesign;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Conservative OCR parser: only unambiguous exact catalogue-name matches are suggested. */
public final class ScreenshotTextParser {
    public ParseResult parse(String ocrText, Map<String, JSONObject> conditionEntries,
                             Map<String, JSONObject> actionEntries, CrewCatalog crewCatalog) throws JSONException {
        if (ocrText == null || ocrText.trim().isEmpty()) throw new IllegalArgumentException("OCR text is empty");
        if (conditionEntries == null || actionEntries == null) throw new IllegalArgumentException("AI catalogues are not loaded");

        List<NameCandidate> conditions = candidates(conditionEntries);
        List<NameCandidate> actions = candidates(actionEntries);
        List<String> warnings = new ArrayList<>();
        JSONArray commands = new JSONArray();
        String[] lines = ocrText.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            String line = normalize(lines[i]);
            if (line.isEmpty()) continue;
            List<NameMatch> conditionMatches = matches(line, conditions);
            List<NameMatch> actionMatches = matches(line, actions);
            if (conditionMatches.size() == 1 && actionMatches.size() == 1) {
                NameMatch condition = conditionMatches.get(0);
                NameMatch action = actionMatches.get(0);
                JSONObject command = new JSONObject();
                command.put("condition_code", condition.id);
                command.put("action_code", action.id);
                command.put("condition_name", condition.name);
                command.put("action_name", action.name);
                commands.put(command);
            } else if (!conditionMatches.isEmpty() || !actionMatches.isEmpty()) {
                warnings.add("Строка " + (i + 1) + ": найдено " + conditionMatches.size()
                        + " условий и " + actionMatches.size()
                        + " действий. Пара не сформирована автоматически.");
            }
        }

        JSONArray crew = findCrewCandidates(ocrText, crewCatalog, warnings);
        String outcome = battleResult(ocrText, warnings);
        JSONObject fields = new JSONObject();
        fields.put("ai_commands", commands);
        fields.put("crew_candidates", crew);
        fields.put("battle_result", outcome);
        fields.put("ocr_source", "tesseract-local");
        fields.put("ocr_language", "eng+rus");
        fields.put("warnings", new JSONArray(warnings));
        return new ParseResult(fields, warnings, commands.length(), crew.length(), outcome);
    }

    private static List<NameCandidate> candidates(Map<String, JSONObject> entries) {
        List<NameCandidate> result = new ArrayList<>();
        for (JSONObject entry : entries.values()) {
            String id = entry.optString("id", "").trim();
            if (id.isEmpty()) continue;
            String en = entry.optString("name_en", "").trim();
            String ru = entry.optString("name_ru", "").trim();
            addCandidate(result, id, en, en);
            if (!ru.equalsIgnoreCase(en)) addCandidate(result, id, ru, en);
        }
        return result;
    }

    private static void addCandidate(List<NameCandidate> out, String id, String matchName, String displayName) {
        String normalized = normalize(matchName);
        if (normalized.length() >= 3) out.add(new NameCandidate(id, normalized, displayName));
    }

    private static List<NameMatch> matches(String line, List<NameCandidate> candidates) {
        String padded = " " + line + " ";
        Map<String, NameMatch> codeMatches = new LinkedHashMap<>();
        for (NameCandidate candidate : candidates) {
            String normalizedCode = normalize(candidate.id);
            if (!normalizedCode.isEmpty() && padded.contains(" " + normalizedCode + " ")) {
                codeMatches.put(candidate.id, new NameMatch(candidate.id, candidate.displayName));
            }
        }
        if (!codeMatches.isEmpty()) return new ArrayList<>(codeMatches.values());

        Map<String, NameMatch> nameMatches = new LinkedHashMap<>();
        for (NameCandidate candidate : candidates) {
            if (padded.contains(" " + candidate.normalized + " ")) {
                nameMatches.put(candidate.id, new NameMatch(candidate.id, candidate.displayName));
            }
        }
        return new ArrayList<>(nameMatches.values());
    }

    private static JSONArray findCrewCandidates(String text, CrewCatalog catalog,
                                                List<String> warnings) throws JSONException {
        if (catalog == null) return new JSONArray();
        return findCrewCandidates(text, catalog.getCharacters(), warnings);
    }

    static JSONArray findCrewCandidates(String text, List<CrewDesign> characters,
                                        List<String> warnings) throws JSONException {
        JSONArray result = new JSONArray();
        if (characters == null || characters.isEmpty()) return result;
        Map<String, Set<String>> idsByName = new LinkedHashMap<>();
        Map<String, CrewDesign> designsById = new LinkedHashMap<>();
        for (CrewDesign crew : characters) {
            if (crew == null) continue;
            designsById.put(crew.getId(), crew);
            addCrewName(idsByName, crew.getNameEn(), crew.getId());
            addCrewName(idsByName, crew.getNameRu(), crew.getId());
        }

        Map<String, CrewDesign> found = new LinkedHashMap<>();
        String normalizedText = " " + normalize(text) + " ";
        for (Map.Entry<String, Set<String>> entry : idsByName.entrySet()) {
            String normalizedName = entry.getKey();
            if (!normalizedText.contains(" " + normalizedName + " ")) continue;
            if (entry.getValue().size() != 1) {
                warnings.add("Имя «" + normalizedName + "» совпадает с несколькими персонажами; оно не добавлено автоматически.");
                continue;
            }
            String id = entry.getValue().iterator().next();
            CrewDesign design = designsById.get(id);
            if (design != null) found.put(id, design);
        }

        if (found.size() > 2) {
            warnings.add("Найдено более двух однозначных имён персонажей; автоматический список экипажа не сформирован.");
            return result;
        }
        for (CrewDesign crew : found.values()) {
            JSONObject item = new JSONObject();
            item.put("id", crew.getId());
            item.put("name", crew.getNameEn());
            result.put(item);
        }
        return result;
    }

    private static void addCrewName(Map<String, Set<String>> idsByName, String rawName, String id) {
        String normalized = normalize(rawName);
        if (normalized.length() < 3) return;
        idsByName.computeIfAbsent(normalized, ignored -> new LinkedHashSet<>()).add(id);
    }

    private static String battleResult(String text, List<String> warnings) {
        boolean win = false;
        boolean loss = false;
        for (String rawLine : text.split("\\R")) {
            String line = normalize(rawLine);
            win |= startsWithLabel(line, Arrays.asList("victory", "победа"));
            loss |= startsWithLabel(line, Arrays.asList("defeat", "поражение"));
        }
        if (win && loss) {
            warnings.add("Одновременно найдены метки Victory и Defeat; результат оставлен неизвестным.");
            return "unknown";
        }
        return win ? "win" : loss ? "loss" : "unknown";
    }

    private static boolean startsWithLabel(String line, List<String> labels) {
        for (String label : labels) {
            if (line.equals(label) || line.startsWith(label + " ")) return true;
        }
        return false;
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
    }

    private static final class NameCandidate {
        final String id, normalized, displayName;
        NameCandidate(String id, String normalized, String displayName) {
            this.id = id; this.normalized = normalized; this.displayName = displayName;
        }
    }
    private static final class NameMatch {
        final String id, name;
        NameMatch(String id, String name) { this.id = id; this.name = name; }
    }

    public static final class ParseResult {
        private final JSONObject fields;
        private final List<String> warnings;
        private final int commandCount, crewCount;
        private final String battleResult;
        ParseResult(JSONObject fields, List<String> warnings, int commandCount, int crewCount, String battleResult) {
            this.fields = fields; this.warnings = new ArrayList<>(warnings);
            this.commandCount = commandCount; this.crewCount = crewCount; this.battleResult = battleResult;
        }
        public JSONObject getFields() { return fields; }
        public List<String> getWarnings() { return new ArrayList<>(warnings); }
        public int getCommandCount() { return commandCount; }
        public int getCrewCount() { return crewCount; }
        public String getBattleResult() { return battleResult; }
    }
}
