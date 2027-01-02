package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class AiCatalogRepositoryTest {
    private static final String VALID = "{"
            + "\"schema_version\":\"1.1\","
            + "\"game\":\"PSS1\","
            + "\"counts\":{\"conditions\":2,\"actions\":1},"
            + "\"commands\":["
            + "{\"id\":\"C001\",\"kind\":\"condition\",\"name_en\":\"None\",\"name_ru\":\"Нет\",\"required_research_ru\":\"-\",\"description_ru\":\"\",\"semantics_verified\":false},"
            + "{\"id\":\"C002\",\"kind\":\"condition\",\"name_en\":\"Enemy Shields\",\"name_ru\":\"Щиты врага\",\"required_research_ru\":\"-\",\"description_ru\":\"Condition description\",\"semantics_verified\":false},"
            + "{\"id\":\"A001\",\"kind\":\"action\",\"name_en\":\"Set No Target\",\"name_ru\":\"Не выбирать цель\",\"required_research_ru\":\"-\",\"description_ru\":\"\",\"semantics_verified\":false}"
            + "]}";

    @Test public void loadsBothCataloguesAndAnalyzerEntries() throws Exception {
        AiCatalogRepository.CatalogSnapshot snapshot = load(VALID);
        assertEquals(2, snapshot.getConditions().size());
        assertEquals(1, snapshot.getActions().size());
        assertEquals(2, snapshot.getAnalyzerCatalog().conditionCount());
        assertEquals(1, snapshot.getAnalyzerCatalog().actionCount());
        assertEquals("None — Нет", snapshot.getConditionLabels().get(0));
    }

    @Test public void rejectsCatalogueForAnotherGame() throws Exception {
        String invalid = VALID.replace("\"game\":\"PSS1\"", "\"game\":\"PSS2\"");
        try {
            load(invalid);
            fail("catalogue for another game must be rejected");
        } catch (org.json.JSONException expected) {
            assertTrue(expected.getMessage().contains("PSS1"));
        }
    }

    @Test public void rejectsDeclaredCountMismatch() throws Exception {
        String invalid = VALID.replace("\"conditions\":2", "\"conditions\":3");
        try {
            load(invalid);
            fail("catalogue count mismatch must be rejected");
        } catch (org.json.JSONException expected) {
            assertTrue(expected.getMessage().contains("counts"));
        }
    }

    @Test public void findsExactCatalogueCodeEvenWhenNamesAreDuplicated() throws Exception {
        String duplicate = VALID.replace(
                "\"id\":\"C002\",\"kind\":\"condition\",\"name_en\":\"Enemy Shields\",\"name_ru\":\"Щиты врага\"",
                "\"id\":\"C002\",\"kind\":\"condition\",\"name_en\":\"None\",\"name_ru\":\"Нет\"");
        AiCatalogRepository.CatalogSnapshot snapshot = load(duplicate);
        assertEquals("C002", AiCatalogRepository.findUniqueByCode(
                snapshot.getConditions(), "c002").getString("id"));
        assertEquals("C002", AiCatalogRepository.resolveEntry(
                snapshot.getConditions(), "C002", "None").getString("id"));
        assertNull(AiCatalogRepository.resolveEntry(snapshot.getConditions(), "C999", "None"));
        assertNull(AiCatalogRepository.resolveEntry(snapshot.getConditions(), "", "None"));
    }

    @Test public void normalizesCaseWhitespaceAndRussianYoWithoutFuzzyMatching() throws Exception {
        AiCatalogRepository.CatalogSnapshot snapshot = load(VALID);
        JSONObject match = AiCatalogRepository.findUniqueByName(snapshot.getConditions(), "  NONE  ");
        assertNotNull(match);
        assertEquals("C001", match.getString("id"));
        assertEquals("C001", AiCatalogRepository.findUniqueByName(
                snapshot.getConditions(), "НЕТ").getString("id"));
        Map<String, JSONObject> russianNames = new LinkedHashMap<>();
        russianNames.put("x", new JSONObject().put("id", "C003")
                .put("name_en", "Hedgehog").put("name_ru", "Ёж"));
        assertEquals("C003", AiCatalogRepository.findUniqueByName(russianNames, "Еж").getString("id"));
        assertNull(AiCatalogRepository.findUniqueByName(snapshot.getConditions(), "N0NE"));
    }

    @Test public void rejectsAmbiguousNameLookup() throws Exception {
        String duplicate = VALID.replace(
                "\"id\":\"C002\",\"kind\":\"condition\",\"name_en\":\"Enemy Shields\",\"name_ru\":\"Щиты врага\"",
                "\"id\":\"C002\",\"kind\":\"condition\",\"name_en\":\"None\",\"name_ru\":\"Нет\"");
        AiCatalogRepository.CatalogSnapshot snapshot = load(duplicate);
        assertNull(AiCatalogRepository.findUniqueByName(snapshot.getConditions(), "None"));
    }

    @Test public void disambiguatesDuplicateLabelsUsingUniqueDescriptions() throws Exception {
        String duplicate = VALID.replace(
                "\"id\":\"C002\",\"kind\":\"condition\",\"name_en\":\"Enemy Shields\",\"name_ru\":\"Щиты врага\"",
                "\"id\":\"C002\",\"kind\":\"condition\",\"name_en\":\"None\",\"name_ru\":\"Нет\"");
        duplicate = duplicate.replace("\"Condition description\"", "\"Different description\"");
        AiCatalogRepository.CatalogSnapshot snapshot = load(duplicate);
        assertEquals(2, snapshot.getConditionLabels().size());
        assertTrue(snapshot.getConditionLabels().get(0).contains("Нет"));
        assertTrue(snapshot.getConditionLabels().get(1).contains("Different description"));
    }

    @Test public void realBundledCataloguePreservesDuplicateCommandsForTheEditor() throws Exception {
        Path path = Paths.get("src", "main", "assets", "ai-command-reference.json");
        if (!Files.isRegularFile(path)) path = Paths.get("app").resolve(path);
        try (java.io.InputStream input = Files.newInputStream(path)) {
            AiCatalogRepository.CatalogSnapshot snapshot = new AiCatalogRepository().load(input);
            assertEquals(610, snapshot.getConditionLabels().size());
            assertEquals(96, snapshot.getActionLabels().size());
            assertEquals(610, snapshot.getConditions().size());
            assertEquals(96, snapshot.getActions().size());
            assertEquals(610, snapshot.getAnalyzerCatalog().conditionCount());
            assertEquals(96, snapshot.getAnalyzerCatalog().actionCount());
            for (String id : new String[]{"C022", "C043"}) {
                assertNotNull(AiCatalogRepository.findUniqueByCode(snapshot.getConditions(), id));
                assertNotNull(snapshot.getAnalyzerCatalog().condition(id));
            }
            for (String id : new String[]{"A011", "A018"}) {
                assertNotNull(AiCatalogRepository.findUniqueByCode(snapshot.getActions(), id));
                assertNotNull(snapshot.getAnalyzerCatalog().action(id));
            }
            assertNull(AiCatalogRepository.findUniqueByName(snapshot.getConditions(), "Is Currently Healing"));
            assertNull(AiCatalogRepository.findUniqueByName(snapshot.getActions(), "Set Highest HP"));
        }
    }

    @Test public void rejectsOversizedInput() throws Exception {
        byte[] data = new byte[2 * 1024 * 1024 + 1];
        try {
            new AiCatalogRepository().load(new ByteArrayInputStream(data));
            fail("oversized catalogue must be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("size limit"));
        }
    }

    private static AiCatalogRepository.CatalogSnapshot load(String json) throws Exception {
        return new AiCatalogRepository().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }
}
