package com.blacklotos0.pixelstarships.core;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class CrewLearningModelPredictionTest {
    @Test public void contextWithoutSavedPredictionDoesNotCountTowardCalibration() {
        List<CrewLearningModel.Record> records = new ArrayList<>();
        for (int i = 0; i < 19; i++) records.add(record(i, true, true));
        records.add(record(19, true, false));
        CrewLearningModel model = CrewLearningModel.train(records, "rules", "profile", 1000L);
        assertEquals(19, model.getContextualBattles());
        assertFalse(model.hasCalibrationQuality());
    }

    @Test public void onlySavedPredictionsCountTowardCalibrationThresholdAndMetrics() {
        List<CrewLearningModel.Record> records = new ArrayList<>();
        for (int i = 0; i < 20; i++) records.add(record(i, true, true));
        records.add(record(20, true, false));
        CrewLearningModel model = CrewLearningModel.train(records, "rules", "profile", 1000L);
        assertEquals(20, model.getContextualBattles());
        assertTrue(model.hasCalibrationQuality());
        assertFalse(Double.isNaN(model.getBrierScore()));
    }

    private static CrewLearningModel.Record record(int index, boolean hasContext, boolean hasPrediction) {
        return new CrewLearningModel.Record("rules", "profile", "Crew " + index + " A + Crew " + index + " B",
                index % 2 == 0, 100L + index, hasContext, hasPrediction, 0.7, 0.6);
    }
}
