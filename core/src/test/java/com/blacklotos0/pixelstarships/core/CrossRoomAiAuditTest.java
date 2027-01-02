package com.blacklotos0.pixelstarships.core;
import java.util.*;
import static com.blacklotos0.pixelstarships.core.CrossRoomAiAudit.*;
public final class CrossRoomAiAuditTest {
    static Row row(String code,String name){return new Row("C001","None",code,name,AiSchedulePreview.Validity.VALID);}
    static RoomGroup group(String name,int count,Role role,Integer max,Integer initial,Row... rows){
        return new RoomGroup(name,1,count,role,max,initial,Arrays.asList(rows));
    }
    static Phase phase(int n){return new Phase(n,null,null,null,Collections.emptyMap());}
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args){
        RoomGroup gen=group("Reactor",1,Role.GENERATOR,3,null);
        RoomGroup power=group("Gun",2,Role.CONSUMER,2,0,row("A035","Set Maximum Power"),row("A036","Set Zero Power"));
        Result r=audit(Arrays.asList(gen,power),Arrays.asList(phase(1),phase(2)));
        check(r.knownGeneration==3&&r.maxKnownRequest==4&&r.overCapacityTicks==2,"multiplicity and continuous ordered ticks");
        check(r.timeline.get(1).knownRequest==0&&r.timeline.get(1).pressure==Pressure.WITHIN_CAPACITY,"zero on second row");
        Result partial=audit(Arrays.asList(gen,power,group("Unknown",1,Role.UNKNOWN,null,null)),Arrays.asList(phase(1)));
        check(partial.partialPressureTicks==1&&partial.overCapacityTicks==0&&partial.unknownGenerationInstances==1,"no definite pressure with unknown generation");
        Row shield=new Row("C327","Your Ship has Active Shields","A036","Set Zero Power",AiSchedulePreview.Validity.VALID);
        RoomGroup phased=group("Room",1,Role.CONSUMER,2,2,shield,row("A035","Set Maximum Power"));
        Result uncertainty=audit(Arrays.asList(gen,phased),Arrays.asList(phase(1),phase(1),new Phase(1,false,null,null,Collections.emptyMap())));
        check(uncertainty.timeline.get(0).requests.get(phased.key)==null,"unknown predicate propagates");
        check(uncertainty.timeline.get(1).knownRequest==2&&uncertainty.timeline.get(2).knownRequest==2,"known set resolves; false condition preserves");
        RoomGroup noAssumption=group("Unverified",1,Role.CONSUMER,2,0,new Row("C001","None","A035","Set Maximum Power",AiSchedulePreview.Validity.UNKNOWN));
        check(audit(Arrays.asList(gen,noAssumption),Arrays.asList(phase(1))).unknownTicks==1,"unverified validity cannot set request");
        RoomGroup specials=group("Special",2,Role.CONSUMER,1,0,row("A005","Use Special Power"));
        Result s=audit(Arrays.asList(gen,specials),Arrays.asList(phase(1)));
        check(s.simultaneousSpecialTicks==1&&s.overCapacityTicks==0,"simultaneous special observation only");
        try{audit(Arrays.asList(gen,power),Arrays.asList(phase(500),phase(1)));throw new AssertionError("duration");}
        catch(IllegalArgumentException expected){}
        try{audit(Arrays.asList(gen,power,power),Arrays.asList(phase(1)));throw new AssertionError("duplicate");}
        catch(IllegalArgumentException expected){}
        Row wrong=row("A036","Wrong label");
        RoomGroup bad=group("Bad",1,Role.CONSUMER,2,2,wrong);
        check(audit(Arrays.asList(gen,bad),Arrays.asList(phase(1))).unknownTicks==1,"code-label mismatch");
        Row target=new Row("C108","Target Room HP <= 50%","A036","Set Zero Power",AiSchedulePreview.Validity.VALID);
        RoomGroup a=group("Alpha",1,Role.CONSUMER,2,2,target), b=group("Beta",1,Role.CONSUMER,2,2,target);
        Map<String,AiObjectiveEstimator.State> local=new HashMap<>();
        local.put(a.key,new AiObjectiveEstimator.State(null,null,null,false,25.0));
        Result specific=audit(Arrays.asList(gen,a,b),Arrays.asList(new Phase(1,null,null,null,local)));
        check(specific.timeline.get(0).requests.get(a.key)==0&&specific.timeline.get(0).requests.get(b.key)==null,"target state is per room, never shared by default");
        System.out.println("CrossRoomAiAuditTest: 10 checks passed");
    }
}
