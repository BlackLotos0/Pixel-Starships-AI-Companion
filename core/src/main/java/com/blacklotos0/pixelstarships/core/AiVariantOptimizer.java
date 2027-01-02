package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/**
 * Search of explicit user assumptions under the observed circular ROOM AI scheduler.
 * No live game behavior, compatibility, hits, damage or enemy response is inferred.
 * Scores are hypothetical utility, not win rates or verified tactical performance.
 */
public final class AiVariantOptimizer {
    public static final int MAX_CANDIDATES=50, MAX_EVALUATIONS=500, MAX_TICKS=500, MAX_SCENARIOS=8;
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
                throw new IllegalArgumentException("Candidate requires a key and 1–8 explicit scenario evaluations");
            this.key=key;this.states=Collections.unmodifiableList(new ArrayList<>(states));
        }
    }
    public static final class Variant {
        public final List<Integer> rows;
        public final double score;
        public final int useful, inactive, unknown, harmful, invalid;
        public final List<Double> scenarioScores;
        private final int points;
        Variant(List<Integer> rows,int points,int useful,int inactive,int unknown,int harmful,int invalid,List<Double> scores,int total){
            this.rows=Collections.unmodifiableList(new ArrayList<>(rows));this.points=points;this.score=points/(4.0*total);
            this.useful=useful;this.inactive=inactive;this.unknown=unknown;this.harmful=harmful;this.invalid=invalid;
            this.scenarioScores=Collections.unmodifiableList(scores);
        }
    }
    public static final class Result {
        public final List<Variant> top, bestByLength;
        public final int evaluated;
        public final boolean truncated, hasKnownInput;
        Result(List<Variant> top,List<Variant> bestByLength,int evaluated,boolean truncated,boolean hasKnownInput){
            this.top=Collections.unmodifiableList(top);this.bestByLength=Collections.unmodifiableList(bestByLength);
            this.evaluated=evaluated;this.truncated=truncated;this.hasKnownInput=hasKnownInput;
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
        if(input==null||input.isEmpty()||input.size()>MAX_CANDIDATES||ticks<1||ticks>MAX_TICKS||
                maxRows<1||maxRows>input.size()||evaluationLimit<input.size()||evaluationLimit>MAX_EVALUATIONS)
            throw new IllegalArgumentException("Search bounds: 1–50 candidates, 1–500 ticks, 1–500 evaluations");
        List<Candidate> candidates=new ArrayList<>(input);
        int states=candidates.get(0).states.size();boolean known=false;
        HashSet<String> keys=new HashSet<>();
        for(Candidate c:candidates){
            if(c.states.size()!=states||!keys.add(c.key))throw new IllegalArgumentException("Candidates must have unique keys and the same states");
            for(Evaluation e:c.states)if(e!=Evaluation.UNKNOWN)known=true;
        }
        List<Variant> all=new ArrayList<>(),beam=new ArrayList<>(),bestByLength=new ArrayList<>();
        for(int i=0;i<candidates.size();i++)beam.add(score(candidates,Collections.singletonList(i),ticks));
        beam.sort(ORDER);all.addAll(beam);bestByLength.add(beam.get(0));int count=beam.size();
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
                next.add(score(candidates,rows,ticks));count++;
            }
            if(next.size()<possible)truncated=true;
            if(next.isEmpty())break;
            next.sort(ORDER);bestByLength.add(next.get(0));all.addAll(next);beam=next;
        }
        all.sort(ORDER);
        return new Result(new ArrayList<>(all.subList(0,Math.min(5,all.size()))),bestByLength,count,truncated,known);
    }
    /** Exact O(rows × scenarios) scoring instead of re-running each tick; assumptions are constant. */
    private static Variant score(List<Candidate> candidates,List<Integer> rows,int ticks){
        int points=0,useful=0,inactive=0,unknown=0,harmful=0,invalid=0,scenarios=candidates.get(0).states.size();
        List<Double> perScenario=new ArrayList<>(scenarios);
        int base=ticks/rows.size(),extra=ticks%rows.size();
        for(int s=0;s<scenarios;s++){
            int statePoints=0;
            for(int i=0;i<rows.size();i++){
                int times=base+(i<extra?1:0);Evaluation state=candidates.get(rows.get(i)).states.get(s);
                statePoints+=times*state.quarterPoints;
                switch(state){
                    case HELPFUL:case VERY_HELPFUL: useful+=times;break;
                    case INACTIVE:inactive+=times;break;
                    case UNKNOWN:unknown+=times;break;
                    case HARMFUL:harmful+=times;break;
                    case INVALID:invalid+=times;break;
                }
            }
            points+=statePoints;perScenario.add(statePoints/(4.0*ticks));
        }
        return new Variant(rows,points,useful,inactive,unknown,harmful,invalid,perScenario,ticks*scenarios);
    }
}
