package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** User-observed PSS1 ROOM AI scheduler hypothesis; no in-game actions or state changes. */
public final class AiSchedulePreview {
    public static final int MAX_ROWS = 50;
    public static final int MAX_TICKS = 500;

    public enum Truth { UNKNOWN, FALSE, TRUE }
    public enum Validity { UNKNOWN, INVALID, VALID }
    public enum Outcome { CONDITION_UNKNOWN, CONDITION_FALSE, ACTION_UNKNOWN, ACTION_INVALID, WOULD_EXECUTE }

    public static final class Row {
        public final Truth truth;
        public final Validity validity;
        public Row(Truth truth, Validity validity) {
            this.truth = Objects.requireNonNull(truth);
            this.validity = Objects.requireNonNull(validity);
        }
    }

    public static final class Step {
        public final int tick, line;
        public final Outcome outcome;
        Step(int tick, int line, Outcome outcome) { this.tick=tick; this.line=line; this.outcome=outcome; }
    }

    public static List<Step> run(List<Row> input, int ticks) {
        if (input == null || input.isEmpty() || input.size() > MAX_ROWS)
            throw new IllegalArgumentException("AI preview expects 1–50 rows");
        if (ticks < 1 || ticks > MAX_TICKS) throw new IllegalArgumentException("AI preview expects 1–500 ticks");
        List<Row> rows = new ArrayList<>(input);
        for (Row row : rows) Objects.requireNonNull(row, "row");
        List<Step> result = new ArrayList<>(ticks);
        for (int tick=0; tick<ticks; tick++) {
            int index = tick % rows.size();
            Row row = rows.get(index);
            Outcome outcome = row.truth == Truth.UNKNOWN ? Outcome.CONDITION_UNKNOWN
                    : row.truth == Truth.FALSE ? Outcome.CONDITION_FALSE
                    : row.validity == Validity.UNKNOWN ? Outcome.ACTION_UNKNOWN
                    : row.validity == Validity.INVALID ? Outcome.ACTION_INVALID : Outcome.WOULD_EXECUTE;
            result.add(new Step(tick + 1, index + 1, outcome));
        }
        return Collections.unmodifiableList(result);
    }
    private AiSchedulePreview() {}
}
