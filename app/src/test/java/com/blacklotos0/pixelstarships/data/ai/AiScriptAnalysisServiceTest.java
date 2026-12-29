package com.blacklotos0.pixelstarships.data.ai;

import com.blacklotos0.pixelstarships.core.AiRuleCatalog;
import com.blacklotos0.pixelstarships.core.StrategyAnalyzer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public class AiScriptAnalysisServiceTest {
    private static AiRuleCatalog catalog() {
        return new AiRuleCatalog(
                Collections.singletonList(new AiRuleCatalog.Entry(
                        "C001", "None", "Нет", "-", "", true, "test", "test", "")),
                Collections.singletonList(new AiRuleCatalog.Entry(
                        "A001", "Set No Target", "Не выбирать цель", "-", "Test action description", true, "test", "test", ""))
        );
    }

    @Test public void scopesHistoryByProfileScriptAndSelectedCrewPair() throws Exception {
        JSONArray script = new JSONArray().put(new JSONObject()
                .put("condition_code", " C001 ")
                .put("action_code", " A001 ")
                .put("condition_name", "None")
                .put("action_name", "Set No Target"));
        JSONArray history = new JSONArray()
                .put(new JSONObject().put("profile", "Main ship").put("rules", "C001->A001\n")
                        .put("crewIds", new JSONArray().put("2").put("1")).put("won", true))
                .put(new JSONObject().put("profile", "Alt ship").put("rules", "C001->A001\n")
                        .put("crewIds", new JSONArray().put("1").put("2")).put("won", false))
                .put(new JSONObject().put("profile", "Main ship").put("rules", "C001->A001\n")
                        .put("crewIds", new JSONArray().put("3").put("4")).put("won", false));
        AiScriptAnalysisService.AnalysisReport report = new AiScriptAnalysisService().analyze(
                catalog(), script, history, "Main ship", Arrays.asList("1", "2"));
        assertEquals(1, report.getHistoryStats().getWins());
        assertEquals(0, report.getHistoryStats().getLosses());
        assertTrue(report.getHistoryStats().isFilteredByCrewPair());
        assertNotNull(report.getDiagnostics());
        assertEquals(report.getDiagnostics().size(), report.getFindings().size());
    }

    @Test public void malformedOutcomeIsNotCountedAsLoss() throws Exception {
        JSONArray script = new JSONArray().put(new JSONObject()
                .put("condition_code", "C001").put("action_code", "A001"));
        JSONArray history = new JSONArray().put(new JSONObject()
                .put("profile", "Main ship").put("rules", "C001->A001\n")
                .put("crewIds", new JSONArray().put("1").put("2")));
        AiScriptAnalysisService.AnalysisReport report = new AiScriptAnalysisService().analyze(
                catalog(), script, history, "Main ship", Arrays.asList("1", "2"));
        assertEquals(0, report.getHistoryStats().getWins());
        assertEquals(0, report.getHistoryStats().getLosses());
        assertEquals(1, report.getHistoryStats().getInvalidOutcomeRecords());
    }

    @Test public void exportsVersionedStructuredDiagnosticsAsJson() throws Exception {
        JSONArray script = new JSONArray().put(new JSONObject()
                .put("condition_code", "C999").put("action_code", "A001"));
        AiScriptAnalysisService.AnalysisReport report = new AiScriptAnalysisService().analyze(
                catalog(), script, new JSONArray(), "Main ship", Collections.emptyList());
        JSONObject json = report.toJson();
        assertEquals(1, json.getInt("schema_version"));
        assertTrue(json.getJSONArray("diagnostics").length() >= 1);
        JSONObject diagnostic = null;
        JSONArray diagnostics = json.getJSONArray("diagnostics");
        for (int i = 0; i < diagnostics.length(); i++) {
            JSONObject candidate = diagnostics.getJSONObject(i);
            if ("UNKNOWN_CONDITION".equals(candidate.optString("code"))) {
                diagnostic = candidate;
                break;
            }
        }
        assertNotNull(diagnostic);
        assertEquals("error", diagnostic.getString("severity"));
        assertEquals(1, diagnostic.getInt("line_number"));
        assertEquals(1, json.getJSONObject("diagnostic_counts").getInt("errors"));
        assertTrue(json.has("history"));
        assertEquals(1, json.getJSONArray("rules").length());
        assertEquals("C999", json.getJSONArray("rules").getJSONObject(0).getString("condition_code"));
        assertEquals("A001", json.getJSONArray("rules").getJSONObject(0).getString("action_code"));
        assertFalse(json.getJSONArray("rules").getJSONObject(0).getBoolean("condition_catalog_match"));
        assertTrue(json.getJSONArray("rules").getJSONObject(0).getBoolean("action_catalog_match"));
        assertEquals("test", json.getJSONArray("rules").getJSONObject(0).getString("action_source"));
        assertEquals("Test action description",
                json.getJSONArray("rules").getJSONObject(0).getString("action_catalog_description_ru"));
        assertEquals("Main ship", json.getJSONObject("scope").getString("profile"));
        assertEquals("C999->A001\n", json.getJSONObject("scope").getString("script_key"));
        assertEquals(0, json.getJSONObject("scope").getJSONArray("selected_crew_ids").length());
        assertTrue(json.has("history"));
    }

    @Test public void jsonReportPreservesNullRuleRowsAndLineNumbers() throws Exception {
        JSONArray script = new JSONArray()
                .put(new JSONObject().put("condition_code", "C001").put("action_code", "A001"))
                .put(JSONObject.NULL);
        AiScriptAnalysisService.AnalysisReport report = new AiScriptAnalysisService().analyze(
                catalog(), script, new JSONArray(), "Main ship", Collections.emptyList());
        JSONArray rows = report.toJson().getJSONArray("rules");
        assertEquals(2, rows.length());
        assertTrue(rows.getJSONObject(0).getBoolean("present"));
        assertFalse(rows.getJSONObject(1).getBoolean("present"));
        assertEquals(2, rows.getJSONObject(1).getInt("line_number"));
        boolean foundInvalidRule = false;
        for (StrategyAnalyzer.Diagnostic diagnostic : report.getDiagnostics()) {
            if ("INVALID_RULE".equals(diagnostic.getCode()) && diagnostic.getLineNumber() == 2) {
                foundInvalidRule = true;
            }
        }
        assertTrue(foundInvalidRule);
    }

    @Test public void exportsResolvedConditionAndActionProvenance() throws Exception {
        JSONArray script = new JSONArray().put(new JSONObject()
                .put("condition_code", "C001").put("action_code", "A001"));
        AiScriptAnalysisService.AnalysisReport report = new AiScriptAnalysisService().analyze(
                catalog(), script, new JSONArray(), "Main ship", Collections.emptyList());
        JSONObject row = report.toJson().getJSONArray("rules").getJSONObject(0);
        assertTrue(row.getBoolean("condition_catalog_match"));
        assertTrue(row.getBoolean("action_catalog_match"));
        assertTrue(row.getBoolean("condition_semantics_verified"));
        assertTrue(row.getBoolean("action_semantics_verified"));
        assertEquals("test", row.getString("condition_source"));
        assertEquals("test", row.getString("action_source"));
    }

    @Test public void buildsOneNormalizedOrderedHistoryKey() throws Exception {
        JSONArray script = new JSONArray()
                .put(new JSONObject().put("condition_code", " C001 ").put("action_code", " A001 "))
                .put(new JSONObject().put("condition_code", "C002").put("action_code", "A002"));
        assertEquals("C001->A001\nC002->A002\n", AiScriptAnalysisService.scriptKey(script));
    }

    @Test public void historyKeyDistinguishesMissingCodesBySavedName() throws Exception {
        JSONArray first = new JSONArray().put(new JSONObject()
                .put("condition_name", "None").put("action_name", "Set No Target"));
        JSONArray second = new JSONArray().put(new JSONObject()
                .put("condition_name", "Enemy Shields").put("action_name", "Set No Target"));
        assertNotEquals(AiScriptAnalysisService.scriptKey(first), AiScriptAnalysisService.scriptKey(second));
    }

    @Test public void historyKeyPreservesMalformedRowPositions() throws Exception {
        JSONArray script = new JSONArray()
                .put(new JSONObject().put("condition_code", "C001").put("action_code", "A001"))
                .put(JSONObject.NULL)
                .put(new JSONObject().put("condition_code", "C002").put("action_code", "A002"));
        assertEquals("C001->A001\n<null-row>\nC002->A002\n",
                AiScriptAnalysisService.scriptKey(script));
    }

    @Test public void rejectsMissingCatalogAndEmptyScript() throws Exception {
        try {
            new AiScriptAnalysisService().analyze(null, new JSONArray().put(new JSONObject()),
                    new JSONArray(), "Main ship", Collections.emptyList());
            fail("missing catalogue must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("catalogue"));
        }
        try {
            new AiScriptAnalysisService().analyze(catalog(), new JSONArray(),
                    new JSONArray(), "Main ship", Collections.emptyList());
            fail("empty script must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("empty"));
        }
    }
}
