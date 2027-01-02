package com.blacklotos0.pixelstarships.core;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
/** Repeatable semantic equivalence check and indicative microbenchmark; no wall-clock assertion. */
public final class BattleSimulatorPerfTest {
    public static void main(String[] args) {
        List<CrewCandidate> candidates=new ArrayList<>();
        for(int i=0;i<12;i++)candidates.add(new CrewCandidate("Crew"+i,60+i%3));
        BattleSimulator simulator=new BattleSimulator();
        List<SimulationResult> all=simulator.compareCrew(candidates,65,60,55,50);
        if(all.size()!=66)throw new AssertionError("Pair count changed");
        for(int i=0;i<candidates.size();i++)for(int j=i+1;j<candidates.size();j++){
            CrewCandidate a=candidates.get(i),b=candidates.get(j);
            SimulationResult result=all.stream().filter(r->r.getCrew().equals(a.getName()+" + "+b.getName())).findFirst().orElseThrow();
            SimulationResult isolated=simulator.compareCrew(Arrays.asList(a,b),65,60,55,50).get(0);
            if(result.getModelWinRate()!=isolated.getModelWinRate()||result.getTrials()!=isolated.getTrials()
                    ||result.getEstimatedWinRate()!=isolated.getEstimatedWinRate())throw new AssertionError("Cache changed deterministic result");
        }
        // Benchmark warm JVM / same inputs; ratios reported as indicative, not a mobile speed measurement.
        simulator.compareCrew(candidates,65,60,55,50);
        long t=System.nanoTime();
        for(int i=0;i<4;i++)simulator.compareCrew(candidates,65,60,55,50);
        System.out.printf("Benchmark 4×66 pairs: %.1f ms%n",(System.nanoTime()-t)/1e6);
    }
}
