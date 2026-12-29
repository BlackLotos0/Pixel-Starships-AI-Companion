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
    public void migratesVersionOneContextAndPreservesData() throws Exception {
        JSONObject context = new JSONObject()
                .put("schema", 1)
                .put("your_attack", 71)
                .put("your_defense", 62)
                .put("opponent_attack", 55)
                .put("opponent_defense", 48)
                .put("model_win_probability", 0.73)
                .put("ratings", new JSONObject().put("crew-a", 84))
                .put("legacy_note", "keep-me");
        JSONObject record = new JSONObject()
                .put("schema", 1)
                .put("record_version", 1)
                .put("crew", "Crew A + Crew B")
                .put("won", true)
                .put("ctx", context);
        JSONArray input = new JSONArray().put(record);

        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);

        assertTrue(result.changed);
        JSONObject migrated = result.records.getJSONObject(0);
        JSONObject migratedContext = migrated.getJSONObject("ctx");
        assertEquals(2, migrated.getInt("schema"));
        assertEquals(2, migrated.getInt("record_version"));
        assertEquals(2, migratedContext.getInt("schema"));
        assertEquals(71, migratedContext.getInt("attack"));
        assertEquals(62, migratedContext.getInt("defense"));
        assertEquals(55, migratedContext.getInt("enemy_attack"));
        assertEquals(48, migratedContext.getInt("enemy_defense"));
        assertEquals(0.73, migratedContext.getDouble("base_probability"), 0.000001);
        assertEquals("keep-me", migratedContext.getString("legacy_note"));
        assertEquals(84, migratedContext.getJSONObject("ratings").getInt("crew-a"));
        assertEquals("Crew A + Crew B", migrated.getString("crew"));
    }

    @Test
    public void migratesLegacyModelContextUsingRecordRatings() throws Exception {
        JSONObject legacy = new JSONObject()
                .put("model_win_probability", 0.61)
                .put("your_attack", 70)
                .put("your_defense", 60)
                .put("legacy_note", "preserve-this");
        JSONObject record = new JSONObject()
                .put("schema", 1)
                .put("record_version", 1)
                .put("attack", 70)
                .put("defense", 60)
                .put("enemy_attack", 51)
                .put("enemy_defense", 42)
                .put("model_context", legacy);
        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(new JSONArray().put(record));

        JSONObject migrated = result.records.getJSONObject(0);
        assertEquals(2, migrated.getInt("schema"));
        assertEquals(2, migrated.getJSONObject("ctx").getInt("schema"));
        assertEquals(51, migrated.getJSONObject("ctx").getInt("enemy_attack"));
        assertEquals(42, migrated.getJSONObject("ctx").getInt("enemy_defense"));
        assertEquals(0.61, migrated.getJSONObject("ctx").getDouble("base_probability"), 0.000001);
        assertFalse(migrated.has("model_context"));
        assertEquals("preserve-this", migrated.getJSONObject("ctx").getString("legacy_note"));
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

        assertTrue(first.changed);
        assertFalse(second.changed);
        assertEquals(first.records.toString(), second.records.toString());
    }

    @Test
    public void preservesPartialAndCorruptContextsWithoutInventingDefaults() throws Exception {
        JSONObject partial = new JSONObject()
                .put("schema", 1)
                .put("record_version", 1)
                .put("ctx", new JSONObject()
                        .put("schema", 1)
                        .put("your_attack", 0)
                        .put("your_defense", "not-a-number")
                        .put("opponent_attack", 20)
                        .put("opponent_defense", 30)
                        .put("model_win_probability", 0.5));
        JSONObject missing = new JSONObject()
                .put("schema", 1)
                .put("record_version", 1)
                .put("ctx", new JSONObject().put("schema", 1).put("your_attack", 50));
        JSONArray input = new JSONArray().put(partial).put(missing);

        BattleHistoryController.HistoryMigration.Result result =
                BattleHistoryController.HistoryMigration.migrate(input);

        assertFalse(result.changed);
        assertEquals(input.toString(), result.records.toString());
        assertNotNull(BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(0)));
        assertNotNull(BattleHistoryController.HistoryMigration.status(result.records.getJSONObject(1)));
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
                .put("schema", 1)
                .put("record_version", 1)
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
}
