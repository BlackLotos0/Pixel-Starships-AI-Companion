package com.blacklotos0.pixelstarships.ocr;

import com.blacklotos0.pixelstarships.core.CrewDesign;
import com.blacklotos0.pixelstarships.core.CrewStat;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class ScreenshotTextParserTest {
    private Map<String, JSONObject> conditions;
    private Map<String, JSONObject> actions;
    private ScreenshotTextParser parser;

    @Before public void setUp() throws Exception {
        parser = new ScreenshotTextParser();
        conditions = new LinkedHashMap<>();
        actions = new LinkedHashMap<>();
        conditions.put("C001", new JSONObject().put("id", "C001").put("name_en", "None").put("name_ru", "Нет"));
        conditions.put("C002", new JSONObject().put("id", "C002").put("name_en", "Enemy Room Has Shields").put("name_ru", "У отсека врага есть щиты"));
        actions.put("A001", new JSONObject().put("id", "A001").put("name_en", "Increase Power By 1").put("name_ru", "Увеличить мощность на 1"));
        actions.put("A002", new JSONObject().put("id", "A002").put("name_en", "Target Random Enemy Room").put("name_ru", "Выбрать случайный отсек врага"));
    }

    @Test public void matchesEnglishNamesOnSameLine() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse("None | Increase Power By 1", conditions, actions, null);
        assertEquals(1, result.getCommandCount());
        JSONObject command = result.getFields().getJSONArray("ai_commands").getJSONObject(0);
        assertEquals("C001", command.getString("condition_code"));
        assertEquals("A001", command.getString("action_code"));
        assertEquals("None", command.getString("condition_name"));
        assertEquals("Increase Power By 1", command.getString("action_name"));
    }

    @Test public void matchesExactCatalogueCodesWithoutDisplayNames() throws Exception {
        conditions.put("C003", new JSONObject()
                .put("id", "C003").put("name_en", "None").put("name_ru", "Нет"));
        ScreenshotTextParser.ParseResult result = parser.parse(
                "C003 | A001", conditions, actions, null);
        assertEquals(1, result.getCommandCount());
        JSONObject command = result.getFields().getJSONArray("ai_commands").getJSONObject(0);
        assertEquals("C003", command.getString("condition_code"));
        assertEquals("A001", command.getString("action_code"));
    }

    @Test public void doesNotGuessMisreadCatalogueCodes() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse(
                "Cool | A001", conditions, actions, null);
        assertEquals(0, result.getCommandCount());
        assertFalse(result.getWarnings().isEmpty());
    }

    @Test public void matchesRussianNamesOnSameLine() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse("Нет — Увеличить мощность на 1", conditions, actions, null);
        assertEquals(1, result.getCommandCount());
        JSONObject command = result.getFields().getJSONArray("ai_commands").getJSONObject(0);
        assertEquals("C001", command.getString("condition_code"));
        assertEquals("A001", command.getString("action_code"));
    }

    @Test public void doesNotPairNamesAcrossLines() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse("None\nIncrease Power By 1", conditions, actions, null);
        assertEquals(0, result.getCommandCount());
        assertFalse(result.getWarnings().isEmpty());
    }

    @Test public void rejectsAmbiguousCondition() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse(
                "None and Enemy Room Has Shields | Increase Power By 1", conditions, actions, null);
        assertEquals(0, result.getCommandCount());
        assertFalse(result.getWarnings().isEmpty());
    }

    @Test public void doesNotGuessOcrTypos() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse("N0ne | Increase Power By 1", conditions, actions, null);
        assertEquals(0, result.getCommandCount());
    }

    @Test public void keepsSameConditionWithDifferentActions() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse(
                "None | Increase Power By 1\nNone | Target Random Enemy Room", conditions, actions, null);
        assertEquals(2, result.getCommandCount());
    }

    @Test public void preservesRepeatedIdenticalRowsForAnalyzerDiagnostics() throws Exception {
        ScreenshotTextParser.ParseResult result = parser.parse(
                "None | Increase Power By 1\nNone | Increase Power By 1", conditions, actions, null);
        assertEquals(2, result.getCommandCount());
    }

    @Test public void doesNotTurnOneAmbiguousCrewNameIntoTwoCrewCandidates() throws Exception {
        CrewDesign first = crew("1", "Alex", "Алекс");
        CrewDesign second = crew("2", "Alex", "Алекс");
        CrewDesign unique = crew("3", "Morgan", "Морган");
        java.util.List<String> warnings = new java.util.ArrayList<>();
        JSONArray candidates = ScreenshotTextParser.findCrewCandidates(
                "Alex and Morgan", Arrays.asList(first, second, unique), warnings);
        assertEquals(1, candidates.length());
        assertEquals("3", candidates.getJSONObject(0).getString("id"));
        assertFalse(warnings.isEmpty());
    }

    private static CrewDesign crew(String id, String nameEn, String nameRu) {
        return new CrewDesign(id, nameEn, nameRu, "", "", "", "", "", "0", "",
                "", "", "0", 0, 1, zeroStats(), zeroStats(), Collections.emptyList());
    }

    private static Map<String, Double> zeroStats() {
        Map<String, Double> stats = new LinkedHashMap<>();
        for (CrewStat stat : CrewStat.values()) stats.put(stat.getApiKey(), 0.0);
        return stats;
    }

    @Test public void detectsOnlyExplicitBattleResultLabels() throws Exception {
        assertEquals("win", parser.parse("VICTORY", conditions, actions, null).getBattleResult());
        assertEquals("win", parser.parse("Victory! 3 stars", conditions, actions, null).getBattleResult());
        assertEquals("loss", parser.parse("Поражение", conditions, actions, null).getBattleResult());
        assertEquals("unknown", parser.parse("Win rate 60%", conditions, actions, null).getBattleResult());
        assertEquals("unknown", parser.parse("The enemy victory condition is not met", conditions, actions, null).getBattleResult());
        assertEquals("unknown", parser.parse("Victory\nDefeat", conditions, actions, null).getBattleResult());
    }
}
