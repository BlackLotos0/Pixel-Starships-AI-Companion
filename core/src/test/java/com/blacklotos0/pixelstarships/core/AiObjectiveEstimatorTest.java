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
        expandedPredicates();
        System.out.println("AiObjectiveEstimatorTest passed");
    }
    private static void expandedPredicates(){
        AiObjectiveEstimator.Details d=new AiObjectiveEstimator.Details(true,true,true,true,true,true,true,
                50.0,true,true,true,true,true,50.0,50.0);
        AiObjectiveEstimator.State s=new AiObjectiveEstimator.State(null,null,null,true,50.0,d);
        String[][] cases={
            {"C151","Current Room Has Enemy Crew","TRUE"},
            {"C152","Current Room Has No Enemy Crew","FALSE"},
            {"C154","Current Room Has Friendly Crew","TRUE"},
            {"C155","Current Room Has No Friendly Crew","FALSE"},
            {"C099","Target Room Has Enemy Crew","TRUE"},
            {"C100","Target Room Has No Enemy Crew","FALSE"},
            {"C102","Target Room Has Friendly Crew","TRUE"},
            {"C103","Target Room Has No Friendly Crew","FALSE"},
            {"C261","Your Ship Has Cloak","TRUE"},
            {"C262","Your Ship Has No Cloak","FALSE"},
            {"C545","Enemy Ship Has Cloak","TRUE"},
            {"C546","Enemy Ship Has No Cloak","FALSE"},
            {"C157","Current Room Destroyed","TRUE"},
            {"C158","Current Room HP > 0%","TRUE"},
            {"C159","Current Room HP <= 25%","FALSE"},
            {"C160","Current Room HP > 25%","TRUE"},
            {"C161","Current Room HP <= 50%","TRUE"},
            {"C162","Current Room HP > 50%","FALSE"},
            {"C163","Current Room HP <= 75%","TRUE"},
            {"C164","Current Room HP > 75%","FALSE"},
            {"C165","Current Room HP < 100%","TRUE"},
            {"C166","Current Room has Full HP","FALSE"},
            {"C183","Current Room Has Status Effect","TRUE"},
            {"C118","Target Room Has Status Effect","TRUE"},
            {"C181","Current Room Reload Full","TRUE"},
            {"C180","Current Room Reload Not Full","FALSE"},
            {"C143","Current Room On Cooldown","TRUE"},
            {"C142","Current Room Not On Cooldown","FALSE"},
            {"C309","Your Ship HP <= 25%","FALSE"},
            {"C310","Your Ship HP > 25%","TRUE"},
            {"C311","Your Ship HP <= 50%","TRUE"},
            {"C312","Your Ship HP > 50%","FALSE"},
            {"C313","Your Ship HP <= 75%","TRUE"},
            {"C314","Your Ship HP > 75%","FALSE"},
            {"C315","Your Ship HP < 100%","TRUE"},
            {"C316","Your Ship HP Undamaged","FALSE"},
            {"C593","Enemy Ship HP <= 25%","FALSE"},
            {"C594","Enemy Ship HP > 25%","TRUE"},
            {"C595","Enemy Ship HP <= 50%","TRUE"},
            {"C596","Enemy Ship HP > 50%","FALSE"},
            {"C597","Enemy Ship HP <= 75%","TRUE"},
            {"C598","Enemy Ship HP > 75%","FALSE"},
            {"C599","Enemy Ship HP < 100%","TRUE"},
            {"C600","Enemy Ship HP Undamaged","FALSE"}
        };
        check(cases.length==44,"all new predicates covered");
        AiObjectiveEstimator.Details unknown=new AiObjectiveEstimator.Details(null,null,null,null,null,null,null,
                null,null,null,null,null,null,null,null);
        AiObjectiveEstimator.State u=new AiObjectiveEstimator.State(null,null,null,null,null,unknown);
        AiObjectiveEstimator.State legacy=new AiObjectiveEstimator.State(null,null,null,null,null);
        for(String[] row:cases){
            check(AiObjectiveEstimator.evaluate(row[0],row[1],s)==AiSchedulePreview.Truth.valueOf(row[2]),row[0]+" exact mapping");
            check(AiObjectiveEstimator.evaluate(row[0],row[1]+" ",s)==AiSchedulePreview.Truth.UNKNOWN,row[0]+" mismatched label");
            check(AiObjectiveEstimator.evaluate("UNKNOWN",row[1],s)==AiSchedulePreview.Truth.UNKNOWN,row[0]+" mismatched ID");
            check(AiObjectiveEstimator.evaluate(row[0],row[1],u)==AiSchedulePreview.Truth.UNKNOWN,row[0]+" unknown");
            check(AiObjectiveEstimator.evaluate(row[0],row[1],legacy)==AiSchedulePreview.Truth.UNKNOWN,row[0]+" legacy unknown");
        }
        AiObjectiveEstimator.Details absent=new AiObjectiveEstimator.Details(false,false,false,true,true,false,false,
                0.0,false,false,true,false,false,100.0,0.0);
        AiObjectiveEstimator.State a=new AiObjectiveEstimator.State(null,null,null,true,0.0,absent);
        check(AiObjectiveEstimator.evaluate("C100","Target Room Has No Enemy Crew",a)==AiSchedulePreview.Truth.UNKNOWN,"absent target cannot prove negative");
        check(AiObjectiveEstimator.evaluate("C118","Target Room Has Status Effect",a)==AiSchedulePreview.Truth.UNKNOWN,"absent target status unknown");
        check(AiObjectiveEstimator.evaluate("C104","Target Room Destroyed",a)==AiSchedulePreview.Truth.UNKNOWN,"absent target destroyed unknown");
        check(AiObjectiveEstimator.evaluate("C106","Target Room HP <= 25%",a)==AiSchedulePreview.Truth.UNKNOWN,"absent target HP unknown");
        check(AiObjectiveEstimator.evaluate("C152","Current Room Has No Enemy Crew",a)==AiSchedulePreview.Truth.TRUE,"explicit no crew");
        check(AiObjectiveEstimator.evaluate("C262","Your Ship Has No Cloak",a)==AiSchedulePreview.Truth.TRUE,"explicit no cloak");
        check(AiObjectiveEstimator.evaluate("C157","Current Room Destroyed",a)==AiSchedulePreview.Truth.FALSE,"destroyed identity independent of HP");
        check(AiObjectiveEstimator.evaluate("C158","Current Room HP > 0%",a)==AiSchedulePreview.Truth.FALSE,"zero HP boundary");
        check(AiObjectiveEstimator.evaluate("C316","Your Ship HP Undamaged",a)==AiSchedulePreview.Truth.TRUE,"full hull");
        check(AiObjectiveEstimator.evaluate("C593","Enemy Ship HP <= 25%",a)==AiSchedulePreview.Truth.TRUE,"zero hull");
        check(AiObjectiveEstimator.evaluate("C142","Current Room Not On Cooldown",a)==AiSchedulePreview.Truth.TRUE,"cooldown complement");
        check(AiObjectiveEstimator.evaluate("C180","Current Room Reload Not Full",a)==AiSchedulePreview.Truth.TRUE,"reload complement");
        for(double bad:new double[]{-1,101,Double.NaN,Double.POSITIVE_INFINITY}){
            reject(()->new AiObjectiveEstimator.Details(null,null,null,null,null,null,null,bad,null,null,null,null,null,null,null));
            reject(()->new AiObjectiveEstimator.Details(null,null,null,null,null,null,null,null,null,null,null,null,null,bad,null));
            reject(()->new AiObjectiveEstimator.Details(null,null,null,null,null,null,null,null,null,null,null,null,null,null,bad));
        }
        check(AiObjectiveEstimator.evaluate("C098","Target Room Is EMPed",s)==AiSchedulePreview.Truth.UNKNOWN,"unverified status predicate not enabled");
        check(AiObjectiveEstimator.evaluate("C060","Has No Assigned Power",s)==AiSchedulePreview.Truth.UNKNOWN,"ambiguous power subject not enabled");
        check(AiObjectiveEstimator.estimate("C151","Current Room Has Enemy Crew","A1","A1",s,false)==AiVariantOptimizer.Evaluation.UNKNOWN,"truth does not infer action validity");
    }
    private static void reject(Runnable test){
        try{test.run();}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("Expected percentage rejection");
    }
}
