package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Search of explicit user assumptions under the observed circular ROOM AI scheduler.
 * No live game behavior, compatibility, hits, damage or enemy response is inferred.
 * Scores are hypothetical utility, not win rates or verified tactical performance.
 */
public final class AiVariantOptimizer {
    public static final int MAX_CANDIDATES=50, MAX_EVALUATIONS=500, MAX_TICKS=500, MAX_SCENARIOS=32;
    public enum Evaluation {
        UNKNOWN(-1), INACTIVE(0), HELPFUL(4), VERY_HELPFUL(8), HARMFUL(-4), INVALID(-8);
        final int quarterPoints;
        Evaluation(int quarterPoints){this.quarterPoints=quarterPoints;}
    }
    public static final class Candidate {
        public final String key;
        public final List<Evaluation> states;
        public Candidate(String key,List<Evaluation> states){
            if(key==null||key.trim().isEmpty()||states==null||states.isEmpty()||states.size()>MAX_SCENARIOS||states.contains(null))
                throw new IllegalArgumentException("Candidate requires a key and 1–32 explicit scenario evaluations");
            this.key=key;this.states=Collections.unmodifiableList(new ArrayList<>(states));
        }
    }
    public static final class Variant {
        public final List<Integer> rows;
        public final double score, worstScenarioScore;
        public final int useful, inactive, unknown, harmful, invalid;
        public final List<Double> scenarioScores;
        private final int points;
        Variant(List<Integer> rows,int points,int useful,int inactive,int unknown,int harmful,int invalid,List<Double> scores,int total){
            this.rows=Collections.unmodifiableList(new ArrayList<>(rows));this.points=points;this.score=points/(4.0*total);
            this.useful=useful;this.inactive=inactive;this.unknown=unknown;this.harmful=harmful;this.invalid=invalid;
            this.scenarioScores=Collections.unmodifiableList(scores);
            this.worstScenarioScore=Collections.min(scores);
        }
    }
    public static final class Result {
        public final List<Variant> top, bestByLength;
        public final int evaluated;
        public final boolean truncated, hasKnownInput, prioritizeWorst;
        public final int ticks, firstPhaseTicks;
        Result(List<Variant> top,List<Variant> bestByLength,int evaluated,boolean truncated,boolean hasKnownInput,int ticks,int firstPhaseTicks,boolean prioritizeWorst){
            this.top=Collections.unmodifiableList(top);this.bestByLength=Collections.unmodifiableList(bestByLength);
            this.evaluated=evaluated;this.truncated=truncated;this.hasKnownInput=hasKnownInput;
            this.ticks=ticks;this.firstPhaseTicks=firstPhaseTicks;this.prioritizeWorst=prioritizeWorst;
        }
    }
    private static final Comparator<Variant> ORDER=(a,b)->{
        int n=Integer.compare(b.points,a.points);if(n!=0)return n;
        n=Integer.compare(a.unknown,b.unknown);if(n!=0)return n;
        n=Integer.compare(a.invalid,b.invalid);if(n!=0)return n;
        n=Integer.compare(a.rows.size(),b.rows.size());if(n!=0)return n;
        for(int i=0;i<a.rows.size();i++){n=Integer.compare(a.rows.get(i),b.rows.get(i));if(n!=0)return n;}
        return 0;
    };
    private AiVariantOptimizer(){}
    public static Result search(List<Candidate> input,int ticks,int maxRows,int evaluationLimit){
        return search(input,ticks,maxRows,evaluationLimit,0,false);
    }
    /**
     * firstPhaseTicks=0: independent scenarios with identical horizon.
     * Otherwise exactly two states, A then B within ticks; row pointer never resets.
     * prioritizeWorst: maximin phase/scenario score, then aggregate utility.
     */
    public static Result search(List<Candidate> input,int ticks,int maxRows,int evaluationLimit,int firstPhaseTicks,boolean prioritizeWorst){
        if(input==null||input.isEmpty()||input.size()>MAX_CANDIDATES||ticks<1||ticks>MAX_TICKS||
                maxRows<1||maxRows>input.size()||evaluationLimit<input.size()||evaluationLimit>MAX_EVALUATIONS)
            throw new IllegalArgumentException("Search bounds: 1–50 candidates, 1–500 ticks, 1–500 evaluations");
        List<Candidate> candidates=new ArrayList<>(input);
        int states=candidates.get(0).states.size();boolean known=false;
        if(firstPhaseTicks<0||firstPhaseTicks>=ticks||(firstPhaseTicks>0&&states!=2))
            throw new IllegalArgumentException("Timeline requires two non-empty phases A and B");
        Comparator<Variant> orderByScore=prioritizeWorst?
                Comparator.comparingDouble((Variant v)->v.worstScenarioScore).reversed().thenComparing(ORDER):ORDER;
        HashSet<String> keys=new HashSet<>();
        for(Candidate c:candidates){
            if(c.states.size()!=states||!keys.add(c.key))throw new IllegalArgumentException("Candidates must have unique keys and the same states");
            for(Evaluation e:c.states)if(e!=Evaluation.UNKNOWN)known=true;
        }
        List<Variant> all=new ArrayList<>(),beam=new ArrayList<>(),bestByLength=new ArrayList<>();
        for(int i=0;i<candidates.size();i++)beam.add(score(candidates,Collections.singletonList(i),ticks,firstPhaseTicks));
        beam.sort(orderByScore);all.addAll(beam);bestByLength.add(beam.get(0));int count=beam.size();
        // Expand highest single-row utility first. The budget is shared across
        // lengths rather than exhausted at depth two by a large candidate pool.
        List<Integer> order=new ArrayList<>();for(Variant v:beam)order.add(v.rows.get(0));
        boolean truncated=false;
        for(int size=2;size<=maxRows;size++){
            if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
            if(count>=evaluationLimit){truncated=true;break;}
            if(beam.size()>16){beam=new ArrayList<>(beam.subList(0,16));truncated=true;}
            int allowance=Math.max(1,(evaluationLimit-count)/(maxRows-size+1));
            List<Variant> next=new ArrayList<>();
            int possible=0;for(Variant parent:beam)possible+=candidates.size()-parent.rows.size();
            expand:for(int idx:order)for(Variant parent:beam){
                if(parent.rows.contains(idx))continue;
                if(next.size()>=allowance){truncated=true;break expand;}
                ArrayList<Integer> rows=new ArrayList<>(parent.rows);rows.add(idx);
                next.add(score(candidates,rows,ticks,firstPhaseTicks));count++;
            }
            if(next.size()<possible)truncated=true;
            if(next.isEmpty())break;
            next.sort(orderByScore);bestByLength.add(next.get(0));all.addAll(next);beam=next;
        }
        all.sort(orderByScore);
        return new Result(new ArrayList<>(all.subList(0,Math.min(5,all.size()))),bestByLength,count,truncated,known,ticks,firstPhaseTicks,prioritizeWorst);
    }
    /** Score a caller-provided ordered proposal against the same bounded independent scenarios. */
    public static Variant evaluateVariant(List<Candidate> candidates,List<Integer> rows,int ticks){
        if(candidates==null||candidates.isEmpty()||candidates.size()>MAX_CANDIDATES||rows==null||rows.isEmpty()||
                rows.size()>candidates.size()||ticks<1||ticks>MAX_TICKS)throw new IllegalArgumentException("Invalid variant");
        int states=candidates.get(0).states.size();Set<Integer> seen=new HashSet<>();
        for(Candidate c:candidates)if(c.states.size()!=states)throw new IllegalArgumentException("Scenario count mismatch");
        for(Integer r:rows)if(r==null||r<0||r>=candidates.size()||!seen.add(r))throw new IllegalArgumentException("Invalid distinct row");
        return score(candidates,rows,ticks,0);
    }
    /** Number of visits to row i in [0,end) under the circular scheduler. */
    private static int visits(int end,int size,int i){return end/size+(i<end%size?1:0);}
    /** Exact O(rows × scenarios) scoring, using difference of prefix visits for each phase. */
    private static Variant score(List<Candidate> candidates,List<Integer> rows,int ticks,int firstPhaseTicks){
        int points=0,useful=0,inactive=0,unknown=0,harmful=0,invalid=0,scenarios=candidates.get(0).states.size();
        List<Double> perScenario=new ArrayList<>(scenarios);
        for(int s=0;s<scenarios;s++){
            int start=firstPhaseTicks>0&&s==1?firstPhaseTicks:0;
            int end=firstPhaseTicks>0&&s==0?firstPhaseTicks:ticks;
            int statePoints=0;
            for(int i=0;i<rows.size();i++){
                int times=visits(end,rows.size(),i)-visits(start,rows.size(),i);Evaluation state=candidates.get(rows.get(i)).states.get(s);
                statePoints+=times*state.quarterPoints;
                switch(state){
                    case HELPFUL:case VERY_HELPFUL: useful+=times;break;
                    case INACTIVE:inactive+=times;break;
                    case UNKNOWN:unknown+=times;break;
                    case HARMFUL:harmful+=times;break;
                    case INVALID:invalid+=times;break;
                }
            }
            points+=statePoints;perScenario.add(statePoints/(4.0*(end-start)));
        }
        return new Variant(rows,points,useful,inactive,unknown,harmful,invalid,perScenario,firstPhaseTicks>0?ticks:ticks*scenarios);
    }
}
