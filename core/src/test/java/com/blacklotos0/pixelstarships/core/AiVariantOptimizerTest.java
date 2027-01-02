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
        long start=System.nanoTime();
        for(int i=0;i<20;i++)AiVariantOptimizer.search(large,500,50,500);
        System.out.printf("20 searches with max 50 rows / 500 evaluations: %.1f ms%n",(System.nanoTime()-start)/1e6);
        System.out.println("AiVariantOptimizerTest passed");
    }
}
