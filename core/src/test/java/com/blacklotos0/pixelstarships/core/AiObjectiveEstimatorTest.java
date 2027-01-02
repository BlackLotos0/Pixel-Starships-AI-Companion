package com.blacklotos0.pixelstarships.core;
public final class AiObjectiveEstimatorTest {
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    public static void main(String[] args){
        AiObjectiveEstimator.State s=new AiObjectiveEstimator.State(null,true,false,null,50.0);
        check(AiObjectiveEstimator.evaluate("C001","None",s)==AiSchedulePreview.Truth.TRUE,"None not true under hypothesis");
        check(AiObjectiveEstimator.evaluate("C108","Target Room HP <= 50%",s)==AiSchedulePreview.Truth.TRUE,"Threshold wrong");
        check(AiObjectiveEstimator.evaluate("C109","Target Room HP > 50%",s)==AiSchedulePreview.Truth.FALSE,"Boundary wrong");
        check(AiObjectiveEstimator.evaluate("C104","Target Room Destroyed",s)==AiSchedulePreview.Truth.UNKNOWN,"Destroyed inferred from unrelated data");
        check(AiObjectiveEstimator.evaluate("C602","Enemy Ship has Shields",s)==AiSchedulePreview.Truth.TRUE,"Shield assumption ignored");
        check(AiObjectiveEstimator.evaluate("C602","Other",s)==AiSchedulePreview.Truth.UNKNOWN,"Catalogue mismatch accepted");
        check(AiObjectiveEstimator.estimate("C001","None","A1","A1",s,false)==AiVariantOptimizer.Evaluation.UNKNOWN,"Assumed compatibility without user input");
        check(AiObjectiveEstimator.estimate("C001","None","A1","A1",s,true)==AiVariantOptimizer.Evaluation.VERY_HELPFUL,"Explicit desired action not scored");
        check(AiObjectiveEstimator.estimate("C001","None","A2","A1",s,true)==AiVariantOptimizer.Evaluation.UNKNOWN,"Unspecified action rated");
        check(AiObjectiveEstimator.estimate("C109","Target Room HP > 50%","A1","A1",s,false)==AiVariantOptimizer.Evaluation.INACTIVE,"False condition not inactive");
        System.out.println("AiObjectiveEstimatorTest passed");
    }
}
