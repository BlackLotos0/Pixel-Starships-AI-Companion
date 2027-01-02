package com.blacklotos0.pixelstarships.core;
import java.util.*;
public final class AiScenarioMatrixTest {
    private static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args){
        List<AiScenarioMatrix.Scenario> matrix=AiScenarioMatrix.build(AiScenarioMatrix.Axis.OWN_SHIELD,"A035","A036");
        check(matrix.size()==32,"matrix count");
        Set<String> labels=new HashSet<>();int yes=0,no=0;
        for(AiScenarioMatrix.Scenario s:matrix){
            labels.add(s.label);check(s.state.targetDestroyed==(s.state.targetHpPercent==0),"inconsistent destroyed/HP");
            if(s.desiredAction.equals("A035"))yes++;else no++;
        }
        check(labels.size()==32&&yes==16&&no==16,"matrix diversity/goal split");
        List<AiVariantOptimizer.Evaluation> high=AiScenarioMatrix.evaluate(matrix,"C327","Your Ship has Active Shields","A035",true);
        List<AiVariantOptimizer.Evaluation> low=AiScenarioMatrix.evaluate(matrix,"C326","Your Ship has no Active Shields","A036",true);
        int helpful=0,inactive=0;for(AiVariantOptimizer.Evaluation e:high){if(e==AiVariantOptimizer.Evaluation.VERY_HELPFUL)helpful++;if(e==AiVariantOptimizer.Evaluation.INACTIVE)inactive++;}
        check(helpful==16&&inactive==16,"explicit predicate evaluations");
        List<AiVariantOptimizer.Evaluation> unsupported=AiScenarioMatrix.evaluate(matrix,"C999","Unsupported","A035",true);
        check(new HashSet<>(unsupported).equals(Collections.singleton(AiVariantOptimizer.Evaluation.UNKNOWN)),"unsupported not unknown");
        check(!AiScenarioMatrix.evaluate(matrix,"C001","None","A035",false).contains(AiVariantOptimizer.Evaluation.VERY_HELPFUL),"explicit compatibility assumption");
        List<AiVariantOptimizer.Candidate> candidates=Arrays.asList(new AiVariantOptimizer.Candidate("high",high),new AiVariantOptimizer.Candidate("low",low));
        AiVariantOptimizer.Result result=AiVariantOptimizer.search(candidates,20,2,500,0,true);
        check(result.top.get(0).rows.equals(Arrays.asList(0,1))&&result.top.get(0).worstScenarioScore==1.0,"robust matrix should use both alternatives");
        check(result.top.get(0).scenarioScores.size()==32&&result.top.get(0).useful+result.top.get(0).inactive==640,"matrix accounting");
        for(AiScenarioMatrix.Axis axis:AiScenarioMatrix.Axis.values()){
            List<AiScenarioMatrix.Scenario> extended=AiScenarioMatrix.build(axis,"Y","N");
            Set<String> names=new HashSet<>();int trueCount=0;
            for(AiScenarioMatrix.Scenario x:extended){names.add(x.label);if("Y".equals(x.desiredAction))trueCount++;}
            check(extended.size()==32&&names.size()==32,"Distinct states for "+axis);
            // HP destroyed in the original matrix has eight true states; all binary axes are balanced.
            check(trueCount==(axis==AiScenarioMatrix.Axis.TARGET_DESTROYED?8:16),"Goal split for "+axis);
        }
        List<AiVariantOptimizer.Candidate> bounded=new ArrayList<>();
        for(int i=0;i<50;i++)bounded.add(new AiVariantOptimizer.Candidate("c"+i,high));
        long start=System.nanoTime();
        AiVariantOptimizer.Result max=AiVariantOptimizer.search(bounded,500,50,500,0,true);
        check(max.evaluated<=500&&max.top.get(0).scenarioScores.size()==32,"bound with matrix");
        System.out.printf("32-state maximum search: %.1f ms (JVM)%n",(System.nanoTime()-start)/1e6);
        System.out.println("AiScenarioMatrixTest passed");
    }
}
