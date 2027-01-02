package com.blacklotos0.pixelstarships.core;

import java.util.*;
import java.util.concurrent.CancellationException;
import static com.blacklotos0.pixelstarships.core.AiConditionCoverage.*;
import com.blacklotos0.pixelstarships.core.AiSchedulePreview.Validity;
import com.blacklotos0.pixelstarships.core.AiSchedulePreview.Truth;
import com.blacklotos0.pixelstarships.core.AiSchedulePreview.Step;

public final class AiConditionCoverageTest {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    private static Row row(String cc,String cn,String ac,String an,Integer max){
        return new Row(cc,cn,ac,an,Validity.VALID,"room@1,1",max);
    }
    private static Scenario state(Boolean shield,Double hp){
        return new Scenario("state",new AiObjectiveEstimator.State(shield,null,null,null,hp));
    }
    public static void main(String[] args){
        Row zero=row("C001","None","A036","Set Zero Power",2),max=row("C001","None","A035","Set Maximum Power",2);
        Result r=audit(Arrays.asList(zero,max),Arrays.asList(state(null,null)),1);
        check(r.rows.get(1).trueStates==1&&r.rows.get(1).visits==0,"unvisited TRUE is not unreachable");
        check(r.conflicts.get(0).kind==ConflictKind.OVERLAPPING_PREDICATES_ONLY,"no alternating visits");
        r=audit(Arrays.asList(zero,max),Arrays.asList(state(null,null)),2);
        check(r.conflicts.get(0).kind==ConflictKind.ALTERNATING_POWER_INTENT,"opposing fixed values both visited");
        Row fixed=row("C001","None","A038","Set Power To 2",2);
        check(audit(Arrays.asList(max,fixed),Arrays.asList(state(null,null)),2).conflicts.isEmpty(),"equal fixed values");
        Row unknownMax=row("C001","None","A035","Set Maximum Power",null);
        Row unknownZero=row("C001","None","A036","Set Zero Power",null);
        check(audit(Arrays.asList(unknownMax,unknownZero),Arrays.asList(state(null,null)),2).conflicts.get(0).kind==ConflictKind.UNRESOLVED_INTENT,"unknown maximum");
        Row absent=row("C326","Your Ship has no Active Shields","A036","Set Zero Power",2);
        Row present=row("C327","Your Ship has Active Shields","A035","Set Maximum Power",2);
        r=audit(Arrays.asList(absent,present),Arrays.asList(state(true,null),state(false,null),state(null,null)),3);
        check(r.rows.get(0).trueStates==1&&r.rows.get(0).falseStates==1&&r.rows.get(0).unknownStates==1,"tri-state condition count");
        check(r.conflicts.size()==1&&r.conflicts.get(0).kind==ConflictKind.UNRESOLVED_INTENT&&r.conflicts.get(0).scenarioIndexes.equals(Collections.singletonList(2)),"exclusive conditions only uncertain in unknown state");
        Row wrong=row("C327","wrong label","A035","Set Maximum Power",2);
        check(audit(Collections.singletonList(wrong),Arrays.asList(state(true,null)),3).rows.get(0).unknownVisits==3,"exact code/name");
        Map<Integer,Validity> overrides=new HashMap<>();overrides.put(0,Validity.INVALID);overrides.put(1,Validity.UNKNOWN);
        r=audit(Arrays.asList(zero,max),Arrays.asList(new Scenario("overrides",null,overrides)),2);
        check(r.rows.get(0).invalidVisits==1&&r.rows.get(1).actionUnknownVisits==1&&r.conflicts.isEmpty(),"explicit validity overrides");
        Row low=row("C108","Target Room HP <= 50%","A001","Set No Target",2),high=row("C109","Target Room HP > 50%","A093","Target Enemy Shield Room",2);
        r=audit(Arrays.asList(low,high),Arrays.asList(state(null,25.0),state(null,50.0),state(null,75.0),state(null,100.0)),2);
        check(r.rows.get(0).trueStates==2&&r.rows.get(1).trueStates==2&&r.conflicts.isEmpty(),"threshold and complementary target conditions");
        Row target=row("C001","None","A093","Target Enemy Shield Room",2),clear=row("C001","None","A001","Set No Target",2);
        check(audit(Arrays.asList(target,clear),Arrays.asList(state(null,null)),2).conflicts.get(0).kind==ConflictKind.ALTERNATING_TARGET_INTENT,"target intent only");
        Row other=new Row("C001","None","A036","Set Zero Power",Validity.VALID,"other",2);
        check(audit(Arrays.asList(max,other),Arrays.asList(state(null,null)),2).conflicts.isEmpty(),"no cross-room finding");
        Row unbound=new Row("C001","None","A036","Set Zero Power",Validity.VALID,null,2);
        check(audit(Arrays.asList(max,unbound),Arrays.asList(state(null,null)),2).conflicts.isEmpty(),"no missing scope finding");
        List<Row> crowded=new ArrayList<>();
        for(int i=0;i<50;i++)crowded.add(i%2==0?zero:max);
        r=audit(crowded,Arrays.asList(state(null,null)),500);
        check(r.conflicts.size()==MAX_CONFLICT_FINDINGS&&r.omittedConflictCount==625-MAX_CONFLICT_FINDINGS,"bounded conflict aggregation");
        Random rng=new Random(25);
        for(int k=0;k<300;k++){
            int n=1+rng.nextInt(50),ticks=1+rng.nextInt(500);
            List<Row> input=new ArrayList<>();List<AiSchedulePreview.Row> preview=new ArrayList<>();
            for(int i=0;i<n;i++){
                input.add(new Row("C001","None","A004","Keep Current Power",Validity.values()[i%3],"one",2));
                preview.add(new AiSchedulePreview.Row(Truth.TRUE,Validity.values()[i%3]));
            }
            int[] expected=new int[n];
            for(Step step:AiSchedulePreview.run(preview,ticks))expected[step.line-1]++;
            r=audit(input,Arrays.asList(state(null,null)),ticks);
            for(int i=0;i<n;i++)check(r.rows.get(i).visits==expected[i],"quotient visits match scheduler");
        }
        try{Thread.currentThread().interrupt();audit(Arrays.asList(zero,max),Arrays.asList(state(null,null)),1);throw new AssertionError("cancel");}
        catch(CancellationException expected){}finally{Thread.interrupted();}
        System.out.println("AiConditionCoverageTest: all checks passed (300 scheduler comparisons)");
    }
}
