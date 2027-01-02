package com.blacklotos0.pixelstarships.core;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
public final class AiVariantOptimizerTest {
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    public static void main(String[] args){
        List<AiVariantOptimizer.Candidate> c=Arrays.asList(
            new AiVariantOptimizer.Candidate("help",Arrays.asList(AiVariantOptimizer.Evaluation.VERY_HELPFUL,AiVariantOptimizer.Evaluation.HELPFUL)),
            new AiVariantOptimizer.Candidate("bad",Arrays.asList(AiVariantOptimizer.Evaluation.INVALID,AiVariantOptimizer.Evaluation.HARMFUL)),
            new AiVariantOptimizer.Candidate("unknown",Arrays.asList(AiVariantOptimizer.Evaluation.UNKNOWN,AiVariantOptimizer.Evaluation.UNKNOWN)));
        AiVariantOptimizer.Result result=AiVariantOptimizer.search(c,10,3,500);
        check(result.top.get(0).rows.equals(Arrays.asList(0))&&result.top.get(0).score==1.5,"Incorrect optimal known utility");
        check(result.evaluated==15&&!result.truncated,"Small pool should exhaust all 15 permutations");
        check(result.top.get(0).useful==20&&result.top.get(0).unknown==0,"Wrong explicit scenario counts");
        List<AiVariantOptimizer.Candidate> large=new ArrayList<>();
        for(int i=0;i<50;i++)large.add(new AiVariantOptimizer.Candidate("x"+i,Arrays.asList(AiVariantOptimizer.Evaluation.UNKNOWN)));
        AiVariantOptimizer.Result bounded=AiVariantOptimizer.search(large,500,50,500);
        check(bounded.evaluated<=500&&bounded.truncated&&!bounded.hasKnownInput,"Search bound or unknown evidence failed");
        check(bounded.top.get(0).score==-0.25,"Unknown must incur only explicit uncertainty penalty");
        check(bounded.top.get(0).rows.equals(AiVariantOptimizer.search(large,500,50,500).top.get(0).rows),"Search not deterministic");
        for(AiVariantOptimizer.Variant variant:result.bestByLength){
            int points=0;
            for(int t=0;t<10;t++)for(AiVariantOptimizer.Evaluation evaluation:c.get(variant.rows.get(t%variant.rows.size())).states)
                points+=evaluation.quarterPoints;
            check(variant.score==points/80.0,"Fast closed-form score differs from tick-by-tick reference");
            check(variant.useful+variant.inactive+variant.unknown+variant.harmful+variant.invalid==20,"Event counts not exhaustive");
        }
        List<AiVariantOptimizer.Candidate> phases=Arrays.asList(
                new AiVariantOptimizer.Candidate("early",Arrays.asList(AiVariantOptimizer.Evaluation.VERY_HELPFUL,AiVariantOptimizer.Evaluation.INACTIVE)),
                new AiVariantOptimizer.Candidate("late",Arrays.asList(AiVariantOptimizer.Evaluation.INACTIVE,AiVariantOptimizer.Evaluation.VERY_HELPFUL)));
        AiVariantOptimizer.Result timeline=AiVariantOptimizer.search(phases,2,2,500,1,false);
        check(timeline.top.get(0).rows.equals(Arrays.asList(0,1))&&timeline.top.get(0).score==2,
                "Continuous A→B scheduler must prefer ordered two-row script");
        check(timeline.top.get(0).useful==2&&timeline.top.get(0).worstScenarioScore==2,"Phase counts or score incorrect");
        for(int ticks=2;ticks<=25;ticks++)for(int split=1;split<ticks;split++){
            AiVariantOptimizer.Result time=AiVariantOptimizer.search(c,ticks,3,500,split,true);
            for(AiVariantOptimizer.Variant v:time.bestByLength){
                int[] points={0,0};
                for(int t=0;t<ticks;t++){
                    int phase=t<split?0:1;
                    points[phase]+=c.get(v.rows.get(t%v.rows.size())).states.get(phase).quarterPoints;
                }
                check(v.score==(points[0]+points[1])/(4.0*ticks),"Timeline score differs from reference");
                check(v.scenarioScores.get(0)==points[0]/(4.0*split)&&v.scenarioScores.get(1)==points[1]/(4.0*(ticks-split)),
                        "Phase score differs from reference");
                check(v.useful+v.inactive+v.unknown+v.harmful+v.invalid==ticks,"Timeline event counts");
            }
        }
        List<AiVariantOptimizer.Candidate> risk=Arrays.asList(
                new AiVariantOptimizer.Candidate("risky",Arrays.asList(AiVariantOptimizer.Evaluation.VERY_HELPFUL,AiVariantOptimizer.Evaluation.HARMFUL)),
                new AiVariantOptimizer.Candidate("safe",Arrays.asList(AiVariantOptimizer.Evaluation.INACTIVE,AiVariantOptimizer.Evaluation.INACTIVE)));
        check(AiVariantOptimizer.search(risk,10,1,500,0,false).top.get(0).rows.equals(Arrays.asList(0)),"Mean utility rank");
        check(AiVariantOptimizer.search(risk,10,1,500,0,true).top.get(0).rows.equals(Arrays.asList(1)),"Worst scenario rank");
        try{AiVariantOptimizer.search(phases,2,2,500,2,false);throw new AssertionError("Empty phase allowed");}
        catch(IllegalArgumentException expected){}
        long start=System.nanoTime();
        for(int i=0;i<20;i++)AiVariantOptimizer.search(large,500,50,500);
        System.out.printf("20 searches with max 50 rows / 500 evaluations: %.1f ms%n",(System.nanoTime()-start)/1e6);
        System.out.println("AiVariantOptimizerTest passed");
    }
}
