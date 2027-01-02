package com.blacklotos0.pixelstarships.core;
import java.util.*;
import java.util.concurrent.CancellationException;
import static com.blacklotos0.pixelstarships.core.AiEvolutionSearch.*;
public final class AiEvolutionSearchTest {
    static void check(boolean v,String message){if(!v)throw new AssertionError(message);}
    static List<Objective> goals(double a,double b){
        return Arrays.asList(new Objective("utility",Direction.MAXIMIZE,a),new Objective("cost",Direction.MINIMIZE,b));
    }
    public static void main(String[] args){
        List<String> pool=Arrays.asList("A","B","C","D","E");
        List<Integer> baseline=new ArrayList<>(Arrays.asList(2,1));
        Config cfg=new Config(42L,9,10,60,4);
        Evaluator e=rows->Arrays.asList(rows.contains(4)?null:(double)rows.size()+rows.get(0), (double)rows.size());
        Result r=search(pool,Arrays.asList(baseline),goals(1,1),cfg,e);
        Result repeat=search(pool,Arrays.asList(baseline),goals(1,1),cfg,e);
        check(r.evaluations<=60&&r.generationsRun<=10&&r.evaluations==repeat.evaluations,"bounded reproducible count");
        for(int i=0;i<r.evaluations;i++){
            Variant v=r.evaluated.get(i);
            check(v.rows.equals(repeat.evaluated.get(i).rows)&&v.values.equals(repeat.evaluated.get(i).values),"deterministic search");
            check(v.rows.size()<=4&&new HashSet<>(v.rows).size()==v.rows.size(),"ordered distinct bounded rows");
        }
        check(r.evaluated.get(0).rows.equals(Arrays.asList(2,1))&&baseline.equals(Arrays.asList(2,1)),"baseline untouched");
        check(!r.unknownVariants.isEmpty()&&r.unknownVariants.stream().allMatch(v->!v.complete&&v.weightedScore==null),"unknown values never scored");
        for(Variant a:r.paretoFront){
            check(a.complete,"known Pareto front");
            for(Variant b:r.evaluated)check(!dominates(b,a,r.objectives),"nondominated front");
        }
        check(r.weightedBest!=null&&r.paretoFront.contains(r.weightedBest),"weighted result belongs to front");
        Result zero=search(pool,Collections.emptyList(),goals(0,0),cfg,e);
        check(zero.weightedBest==null&&!zero.paretoFront.isEmpty(),"Pareto only without weights");
        Result unknown=search(pool,Collections.emptyList(),goals(1,1),new Config(1,5,2,10,2),rows->Arrays.asList(null,1.0));
        check(unknown.paretoFront.isEmpty()&&unknown.weightedBest==null&&unknown.unknownVariants.size()==unknown.evaluations,"all unknown remains unranked");
        Result tiny=search(Collections.singletonList("A"),Collections.emptyList(),goals(1,1),cfg,rows->Arrays.asList(1.0,1.0));
        check(tiny.evaluations==1&&tiny.stagnated&&!tiny.budgetReached,"bounded exhaustion of tiny search space");
        Result both=search(Arrays.asList("A","B"),Arrays.asList(Arrays.asList(0,1),Arrays.asList(1,0)),goals(1,1),new Config(1,1,0,2,2),
            rows->rows.get(0)==0?Arrays.asList(10.0,9.0):Arrays.asList(8.0,1.0));
        check(both.paretoFront.size()==2&&both.weightedBest.rows.equals(Arrays.asList(1,0)),"tradeoff front separate from utility");
        try{search(pool,Arrays.asList(Arrays.asList(1,1)),goals(1,1),cfg,e);throw new AssertionError("duplicate");}
        catch(IllegalArgumentException expected){}
        try{search(pool,Collections.emptyList(),goals(1,1),cfg,rows->Arrays.asList(Double.NaN,1.0));throw new AssertionError("nonfinite");}
        catch(IllegalArgumentException expected){}
        try{Thread.currentThread().interrupt();search(pool,Collections.emptyList(),goals(1,1),cfg,e);throw new AssertionError("cancel");}
        catch(CancellationException expected){}finally{Thread.interrupted();}
        System.out.println("AiEvolutionSearchTest: all checks passed ("+r.evaluations+" deterministic evaluations)");
    }
}
