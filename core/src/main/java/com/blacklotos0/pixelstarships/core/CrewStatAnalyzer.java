package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Compares official stat values only. It does not simulate room speed or battle outcomes. */
public final class CrewStatAnalyzer {
    public List<CrewDesign> rankByFinalStat(List<CrewDesign> candidates, CrewStat stat) {
        if (candidates == null || stat == null) throw new IllegalArgumentException("Crew and stat are required");
        List<CrewDesign> ranked = new ArrayList<>(candidates);
        ranked.sort(Comparator.comparingDouble((CrewDesign crew) -> crew.getFinalStat(stat)).reversed()
                .thenComparing(CrewDesign::getId));
        return Collections.unmodifiableList(ranked);
    }

    public PairComparison comparePair(CrewDesign first, CrewDesign second, CrewStat stat) {
        if (first == null || second == null || stat == null) throw new IllegalArgumentException("Two crew members and a stat are required");
        double firstValue = first.getFinalStat(stat);
        double secondValue = second.getFinalStat(stat);
        return new PairComparison(first, second, stat, firstValue, secondValue, firstValue + secondValue);
    }

    public static final class PairComparison {
        private final CrewDesign first;
        private final CrewDesign second;
        private final CrewStat stat;
        private final double firstValue;
        private final double secondValue;
        private final double sum;

        private PairComparison(CrewDesign first, CrewDesign second, CrewStat stat,
                               double firstValue, double secondValue, double sum) {
            this.first = first; this.second = second; this.stat = stat;
            this.firstValue = firstValue; this.secondValue = secondValue; this.sum = sum;
        }
        public CrewDesign getFirst() { return first; }
        public CrewDesign getSecond() { return second; }
        public CrewStat getStat() { return stat; }
        public double getFirstValue() { return firstValue; }
        public double getSecondValue() { return secondValue; }
        public double getSum() { return sum; }
    }
}
