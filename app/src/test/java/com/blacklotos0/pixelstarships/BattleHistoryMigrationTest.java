package com.blacklotos0.pixelstarships;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class BattleHistoryMigrationTest {
    // Executed by :app:testDebugUnitTest in Android CI.

    @Test
    public void preservesVersionOneContextAndRecordWithoutRewriting() throws Exception {
        JSONObject context = new JSONObject().put("schema", 1).put("your_attack", 71)
                .put("your_defense", 62).put("opponent_attack", 55).put("opponent_defense", 48)
                .put("model_win_probability", 0.73).put("legacy_note", "keep-me");
        JSONObject record = new JSONObject().put("schema", 1).put("record_version", 1)
                .put("crew", "Crew A + Crew B").put("won", true).put("ctx", context);
        JSONArray input = new JSONArray().put(record);
        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);
        assertFalse(result.changed);
        assertEquals(input.toString(), result.records.toString());
        assertEquals(null, BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(0)));
    }

    @Test
    public void preservesVersionOneLegacyModelContextWithoutRewriting() throws Exception {
        JSONObject legacy = new JSONObject().put("model_win_probability", 0.61)
                .put("your_attack", 70).put("your_defense", 60);
        JSONObject record = new JSONObject().put("schema", 1).put("record_version", 1)
                .put("attack", 70).put("defense", 60).put("enemy_attack", 51)
                .put("enemy_defense", 42).put("model_context", legacy);
        JSONArray input = new JSONArray().put(record);
        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);
        assertFalse(result.changed);
        assertEquals(input.toString(), result.records.toString());
        assertEquals(null, BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(0)));
    }

    @Test
    public void migrationIsIdempotent() throws Exception {
        JSONArray input = new JSONArray().put(new JSONObject()
                .put("schema", 1)
                .put("record_version", 1)
                .put("ctx", new JSONObject()
                        .put("schema", 1)
                        .put("your_attack", 10)
                        .put("your_defense", 20)
                        .put("opponent_attack", 30)
                        .put("opponent_defense", 40)
                        .put("model_win_probability", 0.5)));

        BattleHistoryController.HistoryMigration.Result first =
                BattleHistoryController.HistoryMigration.migrate(input);
        BattleHistoryController.HistoryMigration.Result second =
                BattleHistoryController.HistoryMigration.migrate(first.records);

        assertFalse(first.changed);
        assertFalse(second.changed);
        assertEquals(first.records.toString(), second.records.toString());
    }

    @Test
    public void preservesPartialAndCorruptVersionOneContextsAsLegacyHistory() throws Exception {
        JSONObject partial = new JSONObject().put("schema", 1).put("record_version", 1)
                .put("ctx", new JSONObject().put("schema", 1).put("your_attack", 0)
                        .put("your_defense", "not-a-number"));
        JSONArray input = new JSONArray().put(partial);
        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);
        assertFalse(result.changed);
        assertEquals(input.toString(), result.records.toString());
        assertEquals(null, BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(0)));
    }

    @Test
    public void preservesFutureOuterAndNestedSchemaVersions() throws Exception {
        JSONObject futureOuter = new JSONObject()
                .put("schema", 3)
                .put("record_version", 3)
                .put("crew", "future");
        JSONObject futureNested = new JSONObject()
                .put("schema", 2)
                .put("record_version", 2)
                .put("ctx", new JSONObject()
                        .put("schema", 3)
                        .put("attack", 10)
                        .put("defense", 20)
                        .put("enemy_attack", 30)
                        .put("enemy_defense", 40)
                        .put("base_probability", 0.5));
        JSONArray input = new JSONArray().put(futureOuter).put(futureNested);

        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);

        assertFalse(result.changed);
        assertEquals(input.toString(), result.records.toString());
        assertTrue(BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(0))
                .contains("версия"));
        assertTrue(BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(1))
                .contains("версия"));
    }

    @Test
    public void preservesConflictingCurrentAndLegacyContextFields() throws Exception {
        JSONObject record = new JSONObject()
                .put("schema", 2)
                .put("record_version", 2)
                .put("ctx", new JSONObject().put("schema", 2)
                        .put("attack", 10).put("defense", 20)
                        .put("enemy_attack", 30).put("enemy_defense", 40)
                        .put("base_probability", 0.5))
                .put("model_context", new JSONObject().put("model_win_probability", 0.9));
        JSONArray input = new JSONArray().put(record);

        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);

        assertFalse(result.changed);
        assertEquals(input.toString(), result.records.toString());
        assertEquals("Конфликт ctx и model_context",
                BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(0)));
    }

    @Test
    public void preservesInvalidOuterVersionTypeAndNonObjectRows() throws Exception {
        JSONArray input = new JSONArray()
                .put(new JSONObject().put("schema", "3").put("record_version", 1))
                .put("legacy-non-object-row");
        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);

        assertFalse(result.changed);
        assertEquals(input.toString(), result.records.toString());
        assertNotNull(BattleHistoryController.HistoryMigration.status(null));
    }

    @Test
    public void missingSavedPredictionIsNotHistoryCorruption() throws Exception {
        JSONObject record = new JSONObject().put("schema", 2).put("record_version", 2)
                .put("crew", "Crew A + Crew B").put("won", true)
                .put("ctx", new JSONObject().put("schema", 2).put("attack", 10).put("defense", 20)
                        .put("enemy_attack", 30).put("enemy_defense", 40).put("base_probability", 0.7));
        assertEquals(null, BattleHistoryController.HistoryMigration.status(record));
        assertFalse(BattleHistoryController.HistoryMigration.migrate(new JSONArray().put(record)).changed);
    }
}
