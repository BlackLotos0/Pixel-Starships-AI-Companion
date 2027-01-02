package com.blacklotos0.pixelstarships.core;

import java.util.*;

public final class ResearchLabTest {
    public static void main(String[] args) {
        revisionsAndScope();
        conflictsAndSources();
        rejectsMalformed();
        System.out.println("ResearchLabTest passed");
    }

    private static ResearchLab.Experiment plan(String id,int rev,long time,String profile,String version,List<ResearchLab.Step> steps) {
        return new ResearchLab.Experiment(id,rev,time,profile,version,"Hypothesis","Test context",steps);
    }
    private static List<ResearchLab.Step> steps() {
        return Collections.singletonList(new ResearchLab.Step("C001","A001","Explicit precondition","Record actual behavior"));
    }
    private static ResearchLab.Observation evidence(String id,int rev,long time,String exp,int expRev,
                                                     ResearchLab.SourceKind source,ResearchLab.Result result) {
        return new ResearchLab.Observation(id,rev,time,exp,expRev,"Manually observed result",source,
                "Manual source reference",ResearchLab.Confidence.UNKNOWN,result);
    }
    private static void revisionsAndScope() {
        List<ResearchLab.Step> mutable = new ArrayList<>(steps());
        ResearchLab.Experiment e = plan("e",1,10,"profile","script-v1",mutable); mutable.clear();
        check(e.plan.size()==1,"defensive plan copy");
        ResearchLab.Journal original=new ResearchLab.Journal();
        ResearchLab.Journal j=original.appendExperiment(e);
        check(original.experiments.isEmpty(),"append must not mutate previous snapshot");
        ResearchLab.Observation o=evidence("o",1,11,"e",1,ResearchLab.SourceKind.SCREENSHOT,ResearchLab.Result.SUPPORTS);
        j=j.appendObservation(o).appendExperiment(plan("e",2,12,"profile","script-v1",steps()));
        check(j.summarize("e",1).directSupports==1 && j.summarize("e",2).evidenceCount==0,"exact plan revision scope");
        j=j.appendObservation(evidence("o",2,13,"e",1,ResearchLab.SourceKind.SCREENSHOT,ResearchLab.Result.INCONCLUSIVE));
        check(j.observations.size()==2 && j.summarize("e",1).directInconclusive==1 && j.summarize("e",1).supersededCount==1,
                "observation revisions supersede but preserve originals");
        ResearchLab.Journal restored=new ResearchLab.Journal(j.experiments,j.observations);
        check(restored.latestExperiment("e").revision==2 && restored.latestObservation("o").revision==2,"round-trip core reconstruction");
        reject(()->restored.appendExperiment(plan("e",3,14,"profile","script-v2",steps())));
        reject(()->restored.appendObservation(evidence("o",3,14,"e",2,ResearchLab.SourceKind.SCREENSHOT,ResearchLab.Result.SUPPORTS)));
    }
    private static void conflictsAndSources() {
        ResearchLab.Journal j=new ResearchLab.Journal().appendExperiment(plan("e",1,10,"p","v",steps()))
                .appendObservation(evidence("a",1,11,"e",1,ResearchLab.SourceKind.USER_OBSERVATION,ResearchLab.Result.SUPPORTS))
                .appendObservation(evidence("b",1,12,"e",1,ResearchLab.SourceKind.SIMULATION,ResearchLab.Result.CONTRADICTS));
        ResearchLab.Summary s=j.summarize("e",1);
        check(s.conflictingReportedInterpretations && !s.conflictingDirectObservations && s.simulationCount==1,"simulation never becomes observed conflict");
        j=j.appendObservation(evidence("c",1,13,"e",1,ResearchLab.SourceKind.REPLAY,ResearchLab.Result.CONTRADICTS));
        j=j.appendObservation(evidence("d",1,14,"e",1,ResearchLab.SourceKind.EXTERNAL_REPORT,ResearchLab.Result.SUPPORTS));
        s=j.summarize("e",1);
        check(s.conflictingDirectObservations && s.directCount==2 && s.externalCount==1 && s.evidenceCount==4,"explicit source-specific conflict counts");
        check(s.directSupports==1 && s.directContradicts==1,"conflict not resolved by external report");
    }
    private static void rejectsMalformed() {
        reject(()->plan("e",1,10,"p","v",Collections.emptyList()));
        reject(()->new ResearchLab.Step("","A001","state","expected"));
        reject(()->new ResearchLab.Step("C001","A001","","expected"));
        ResearchLab.Journal j=new ResearchLab.Journal().appendExperiment(plan("e",1,10,"p","v",steps()));
        reject(()->j.appendExperiment(plan("e",1,11,"p","v",steps())));
        reject(()->j.appendExperiment(plan("e",3,11,"p","v",steps())));
        reject(()->j.appendObservation(evidence("o",1,10,"e",1,ResearchLab.SourceKind.OTHER,ResearchLab.Result.SUPPORTS)));
        reject(()->j.appendObservation(evidence("o",1,11,"e",2,ResearchLab.SourceKind.OTHER,ResearchLab.Result.SUPPORTS)));
        reject(()->j.summarize("missing",1));
        check(!ResearchLab.newId().equals(ResearchLab.newId()),"unique record IDs");
    }
    private static void reject(Runnable r) { try { r.run(); } catch (IllegalArgumentException expected) { return; } throw new AssertionError("Expected rejection"); }
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
}
