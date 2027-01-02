package com.blacklotos0.pixelstarships.data.ai;
import com.blacklotos0.pixelstarships.core.ResearchLab;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class ResearchLabStoreTest {
    @Test public void roundtripRetainsConflictAndRevisions()throws Exception{
        ResearchLab.Step step=new ResearchLab.Step("C001","A035","State","Expected");
        ResearchLab.Experiment e=new ResearchLab.Experiment("id",1,100,"P","v1","Hypothesis","Room",Collections.singletonList(step));
        ResearchLab.Journal j=new ResearchLab.Journal().appendExperiment(e)
            .appendObservation(new ResearchLab.Observation("a",1,200,"id",1,"yes",ResearchLab.SourceKind.USER_OBSERVATION,"battle",ResearchLab.Confidence.HIGH,ResearchLab.Result.SUPPORTS))
            .appendObservation(new ResearchLab.Observation("b",1,201,"id",1,"no",ResearchLab.SourceKind.SCREENSHOT,"image",ResearchLab.Confidence.LOW,ResearchLab.Result.CONTRADICTS));
        ResearchLab.Journal copy=ResearchLabStore.decode(ResearchLabStore.encode(j));
        assertEquals(2,copy.observations.size());assertTrue(copy.summarize("id",1).conflictingDirectObservations);
        assertEquals("Expected",copy.experiment("id",1).plan.get(0).expectedObservation);
    }
}
