package com.blacklotos0.pixelstarships.core;

import java.util.Arrays;
import java.util.Collections;

public final class ConfirmedBattleEvidenceTest {
    private static final ConfirmedBattleEvidence.Context C = context("P", "v1", "A+B", "stats", "model1");

    public static void main(String[] args) {
        rejectsMalformedAndRetrospective();
        exactVersionAndContext();
        metricsAndAbstentions();
        duplicatesAndConflicts();
        emptyAndBounds();
        System.out.println("ConfirmedBattleEvidenceTest passed");
    }

    private static void rejectsMalformedAndRetrospective() {
        ConfirmedBattleEvidence.Prediction p = forecast("x", C, 0.8);
        reject(() -> ConfirmedBattleEvidence.confirm(p, C, null, 101));
        reject(() -> ConfirmedBattleEvidence.confirm(p, C, "true", 101));
        reject(() -> ConfirmedBattleEvidence.confirm(p, C, 1, 101));
        reject(() -> ConfirmedBattleEvidence.confirm(null, C, true, 101));
        reject(() -> ConfirmedBattleEvidence.confirm(p, C, true, 100));
        reject(() -> ConfirmedBattleEvidence.confirm(p, C, true, 99));
        reject(() -> ConfirmedBattleEvidence.restorePrediction("x", C, 0.8, 100, "retrospective"));
        reject(() -> ConfirmedBattleEvidence.restorePrediction("x", C, 0.8, 100, null));
        reject(() -> ConfirmedBattleEvidence.restorePrediction("x", C, 0.8, 0, ConfirmedBattleEvidence.PREDICTION_ORIGIN));
    }

    private static void exactVersionAndContext() {
        ConfirmedBattleEvidence.Prediction p = forecast("x", C, 0.8);
        for (ConfirmedBattleEvidence.Context mismatch : Arrays.asList(context("Other","v1","A+B","stats","model1"),
                context("P","v2","A+B","stats","model1"), context("P","v1","A+C","stats","model1"),
                context("P","v1","A+B","new-stats","model1"), context("P","v1","A+B","stats","model2"),
                context("p","v1","A+B","stats","model1"))) {
            reject(() -> ConfirmedBattleEvidence.confirm(p, mismatch, true, 101));
        }
        ConfirmedBattleEvidence.Context other = context("P","v2","A+B","stats","model1");
        ConfirmedBattleEvidence.Summary s = ConfirmedBattleEvidence.evaluate(
                Arrays.asList(evidence("x", C, 0.8, true), evidence("y", other, 0.9, false)), C);
        check(s.admitted == 1 && s.rejected == 1, "exact version scope");
    }

    private static void metricsAndAbstentions() {
        ConfirmedBattleEvidence.Summary s = ConfirmedBattleEvidence.evaluate(Arrays.asList(
                evidence("x", C, 0.8, true), evidence("y", C, 0.2, true), evidence("z", C, 0.5, false)), C);
        check(s.admitted == 3 && s.decisive == 2 && s.abstentions == 1 && s.correct == 1, "counts");
        close(s.brierScore, (0.04 + 0.64 + 0.25) / 3.0);
        close(s.accuracy, 0.5);
    }

    private static void duplicatesAndConflicts() {
        ConfirmedBattleEvidence.Evidence x = evidence("x", C, 0.8, true);
        ConfirmedBattleEvidence.Summary exact = ConfirmedBattleEvidence.evaluate(Arrays.asList(x, x));
        check(exact.admitted == 1 && exact.duplicates == 1, "exact duplicate counted once");
        ConfirmedBattleEvidence.Evidence conflicting = evidence("x", C, 0.8, false);
        ConfirmedBattleEvidence.Summary a = ConfirmedBattleEvidence.evaluate(Arrays.asList(x, conflicting));
        ConfirmedBattleEvidence.Summary b = ConfirmedBattleEvidence.evaluate(Arrays.asList(conflicting, x));
        check(a.admitted == 0 && b.admitted == 0 && a.conflictingIds == 1 && b.conflictingIds == 1, "conflicting IDs rejected both ways");
        ConfirmedBattleEvidence.Summary three = ConfirmedBattleEvidence.evaluate(Arrays.asList(x, x, conflicting));
        ConfirmedBattleEvidence.Summary reversed = ConfirmedBattleEvidence.evaluate(Arrays.asList(conflicting, x, x));
        check(three.rejected == 3 && reversed.rejected == 3 && three.duplicates == 0 && reversed.duplicates == 0,
                "conflict counts are order independent");
        ConfirmedBattleEvidence.Context other = context("P","v2","A+B","stats","model1");
        ConfirmedBattleEvidence.Summary scoped = ConfirmedBattleEvidence.evaluate(Arrays.asList(x, evidence("x", other, 0.8, true)), C);
        check(scoped.admitted == 0 && scoped.conflictingIds == 1, "scope cannot conceal ID conflict");
    }

    private static void emptyAndBounds() {
        ConfirmedBattleEvidence.Summary e = ConfirmedBattleEvidence.evaluate(Collections.emptyList());
        check(e.admitted == 0 && Double.isNaN(e.accuracy) && Double.isNaN(e.brierScore), "no inferred metrics for empty data");
        reject(() -> forecast("x", C, Double.NaN));
        reject(() -> forecast("x", C, Double.POSITIVE_INFINITY));
        reject(() -> forecast("x", C, -0.01));
        reject(() -> forecast("x", C, 1.01));
        ConfirmedBattleEvidence.Summary s = ConfirmedBattleEvidence.evaluate(Arrays.asList(evidence("x", C, 0, false), evidence("y", C, 1, true)));
        close(s.brierScore, 0);
        close(s.accuracy, 1);
        ConfirmedBattleEvidence.Prediction p = ConfirmedBattleEvidence.capture(C, 0.5, 100);
        ConfirmedBattleEvidence.Prediction q = ConfirmedBattleEvidence.capture(C, 0.5, 100);
        check(!p.id.equals(q.id) && ConfirmedBattleEvidence.PREDICTION_ORIGIN.equals(p.origin), "capture identity/provenance");
        ConfirmedBattleEvidence.Summary tie = ConfirmedBattleEvidence.evaluate(Collections.singletonList(evidence("z", C, 0.5, true)));
        check(Double.isNaN(tie.accuracy) && tie.abstentions == 1, "tie is abstention");
    }

    private static ConfirmedBattleEvidence.Context context(String profile, String script, String crew, String stats, String model) {
        return new ConfirmedBattleEvidence.Context(profile, script, crew, stats, model);
    }
    private static ConfirmedBattleEvidence.Prediction forecast(String id, ConfirmedBattleEvidence.Context c, double p) {
        return ConfirmedBattleEvidence.restorePrediction(id, c, p, 100, ConfirmedBattleEvidence.PREDICTION_ORIGIN);
    }
    private static ConfirmedBattleEvidence.Evidence evidence(String id, ConfirmedBattleEvidence.Context c, double p, boolean won) {
        return ConfirmedBattleEvidence.confirm(forecast(id, c, p), c, won, 101);
    }
    private static void reject(Runnable fn) {
        try { fn.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    private static void close(double actual, double expected) {
        check(Math.abs(actual - expected) < 1e-12, "metric differs: " + actual + " != " + expected);
    }
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
