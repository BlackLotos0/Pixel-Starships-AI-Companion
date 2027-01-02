package com.blacklotos0.pixelstarships.core;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.CancellationException;

/** Bounded reproducible heuristic over caller-validated rows and explicit objective values.
 * No game-specific scoring, compatibility inference, learning, or source modification. */
public final class AiEvolutionSearch {
    public static final int MAX_CANDIDATES=50,MAX_ROWS=50,MAX_EVALUATIONS=500,
        MAX_GENERATIONS=100,MAX_POPULATION=50,MAX_OBJECTIVES=8;
    public enum Direction { MAXIMIZE, MINIMIZE }
    public static final class Objective {
        public final String name;
        public final Direction direction;
        /** Explicit utility weight in the caller's scale; zero excludes this objective from utility only. */
        public final double weight;
        public Objective(String name,Direction direction,double weight) {
            if(name==null||name.trim().isEmpty()||!Double.isFinite(weight)||weight<0)
                throw new IllegalArgumentException("Invalid objective");
            this.name=name;this.direction=Objects.requireNonNull(direction);this.weight=weight;
        }
    }
    public static final class Config {
        public final long seed;
        public final int populationSize,generations,evaluationBudget,maxRows;
        public Config(long seed,int populationSize,int generations,int evaluationBudget,int maxRows) {
            if(populationSize<1||populationSize>MAX_POPULATION||generations<0||generations>MAX_GENERATIONS||
                evaluationBudget<1||evaluationBudget>MAX_EVALUATIONS||maxRows<1||maxRows>MAX_ROWS)
                throw new IllegalArgumentException("Invalid evolutionary search limits");
            this.seed=seed;this.populationSize=populationSize;this.generations=generations;
            this.evaluationBudget=evaluationBudget;this.maxRows=maxRows;
        }
    }
    /** Return one finite score per objective, null entry = UNKNOWN. The immutable rows are original pool indexes. */
    @FunctionalInterface public interface Evaluator { List<Double> evaluate(List<Integer> orderedRows); }
    public static final class Variant {
        public final List<Integer> rows;
        public final List<Double> values;
        public final int generation;
        public final boolean complete;
        /** Signed weighted sum (higher is better); absent if any objective unknown or no weights selected. */
        public final BigDecimal weightedScore;
        private Variant(List<Integer> rows,List<Double> values,int generation,List<Objective> objectives) {
            this.rows=rows;this.values=Collections.unmodifiableList(new ArrayList<>(values));this.generation=generation;
            boolean known=true,weighted=false;BigDecimal sum=BigDecimal.ZERO;
            for(int i=0;i<values.size();i++){
                Double v=values.get(i);Objective objective=objectives.get(i);
                if(v==null){known=false;continue;}
                if(!Double.isFinite(v))throw new IllegalArgumentException("Nonfinite objective: "+objective.name);
                if(objective.weight>0){
                    weighted=true;BigDecimal part=BigDecimal.valueOf(v).multiply(BigDecimal.valueOf(objective.weight));
                    sum=sum.add(objective.direction==Direction.MAXIMIZE?part:part.negate());
                }
            }
            complete=known;weightedScore=known&&weighted?sum:null;
        }
    }
    public static final class Result {
        public final List<String> candidateKeys;
        public final List<Objective> objectives;
        public final List<Variant> evaluated,paretoFront,unknownVariants;
        /** Null when no fully known result or all objective weights are zero. */
        public final Variant weightedBest;
        public final int evaluations,generationsRun,duplicatesSkipped;
        public final boolean budgetReached,stagnated;
        public final long seed;
        private Result(List<String> keys,List<Objective> objectives,Search search,int generationsRun,boolean stagnated) {
            candidateKeys=Collections.unmodifiableList(new ArrayList<>(keys));
            this.objectives=Collections.unmodifiableList(new ArrayList<>(objectives));
            evaluated=immutable(search.archive);unknownVariants=immutable(search.unknown);
            List<Variant> front=new ArrayList<>(search.front);front.sort(AiEvolutionSearch::lexical);
            paretoFront=immutable(front);
            Variant best=null;
            for(Variant v:front)if(v.weightedScore!=null&&(best==null||v.weightedScore.compareTo(best.weightedScore)>0))best=v;
            weightedBest=best;
            evaluations=search.archive.size();this.generationsRun=generationsRun;
            duplicatesSkipped=search.duplicates;budgetReached=evaluations==search.config.evaluationBudget;
            this.stagnated=stagnated;seed=search.config.seed;
        }
    }
    private static List<Variant> immutable(List<Variant> values){return Collections.unmodifiableList(new ArrayList<>(values));}
    /** Known vectors only: dominance maximizes/minimizes each objective separately, independent of weights. */
    public static boolean dominates(Variant a,Variant b,List<Objective> objectives){
        if(!a.complete||!b.complete)return false;
        boolean strict=false;
        for(int i=0;i<objectives.size();i++){
            double av=a.values.get(i),bv=b.values.get(i);
            int comparison=av==bv?0:(av>bv?1:-1);
            if(objectives.get(i).direction==Direction.MINIMIZE)comparison=-comparison;
            if(comparison<0)return false;
            if(comparison>0)strict=true;
        }
        return strict;
    }
    /** Baselines are evaluated unchanged before exploration. Indexes remain tied to the caller's immutable candidate order. */
    public static Result search(List<String> candidateKeys,List<List<Integer>> baselineVariants,
            List<Objective> objectives,Config config,Evaluator evaluator){
        Objects.requireNonNull(config);Objects.requireNonNull(evaluator);
        if(candidateKeys==null||candidateKeys.isEmpty()||candidateKeys.size()>MAX_CANDIDATES||
            objectives==null||objectives.isEmpty()||objectives.size()>MAX_OBJECTIVES||
            baselineVariants==null||baselineVariants.size()>MAX_EVALUATIONS)
            throw new IllegalArgumentException("Invalid evolutionary search input");
        List<String> keys=new ArrayList<>(candidateKeys);
        Set<String> unique=new HashSet<>();
        for(String key:keys)if(key==null||key.trim().isEmpty()||!unique.add(key))
            throw new IllegalArgumentException("Distinct nonempty candidate keys required");
        List<Objective> goals=new ArrayList<>(objectives);unique.clear();
        for(Objective goal:goals)if(goal==null||!unique.add(goal.name))
            throw new IllegalArgumentException("Distinct objective names required");
        int maxRows=Math.min(config.maxRows,keys.size());
        List<List<Integer>> seeds=new ArrayList<>();
        for(List<Integer> rows:baselineVariants)seeds.add(checkedRows(rows,keys.size(),maxRows));
        if(new HashSet<>(seeds).size()>config.evaluationBudget)throw new IllegalArgumentException("Budget cannot evaluate all distinct baselines");
        Search s=new Search(keys.size(),maxRows,goals,config,evaluator);
        for(List<Integer> rows:seeds)s.offer(rows,0);
        // Fill starting population with deterministic singletons then bounded random sequences.
        int target=Math.min(config.populationSize,config.evaluationBudget);
        for(int i=0;i<keys.size()&&s.archive.size()<target;i++)s.offer(Collections.singletonList(i),0);
        for(int i=0;i<config.populationSize*8&&s.archive.size()<target;i++)s.offer(s.randomRows(),0);
        int executed=0;boolean stagnated=false;
        for(int generation=1;generation<=config.generations&&!s.full();generation++){
            checkInterrupted();
            int before=s.archive.size(),goal=Math.min(config.evaluationBudget,before+config.populationSize);
            // Archive-wide exploration plus Pareto parent selection; no unknown objective assigned a fitness value.
            List<Variant> parents=new ArrayList<>(s.front.isEmpty()?s.archive:s.front);
            for(int attempt=0;attempt<config.populationSize*12&&s.archive.size()<goal;attempt++){
                checkInterrupted();
                Variant a=parents.get(s.random.nextInt(parents.size()));
                Variant b=s.archive.get(s.random.nextInt(s.archive.size()));
                List<Integer> child;
                switch(s.random.nextInt(4)){
                    case 0:child=s.randomRows();break;
                    case 1:child=s.recombine(a.rows,b.rows);break;
                    case 2:child=s.mutate(a.rows);break;
                    default:child=s.mutate(s.recombine(a.rows,b.rows));break;
                }
                s.offer(child,generation);
            }
            if(s.archive.size()==before){stagnated=true;break;}
            executed++;
        }
        return new Result(keys,goals,s,executed,stagnated);
    }
    private static List<Integer> checkedRows(List<Integer> rows,int pool,int maxRows){
        if(rows==null||rows.isEmpty()||rows.size()>maxRows)throw new IllegalArgumentException("Invalid row sequence length");
        Set<Integer> seen=new HashSet<>();
        for(Integer row:rows)if(row==null||row<0||row>=pool||!seen.add(row))
            throw new IllegalArgumentException("Rows must be distinct valid pool indexes");
        return Collections.unmodifiableList(new ArrayList<>(rows));
    }
    private static void checkInterrupted(){if(Thread.currentThread().isInterrupted())throw new CancellationException("Evolution search interrupted");}
    private static int lexical(Variant a,Variant b){
        for(int i=0;i<Math.min(a.rows.size(),b.rows.size());i++){
            int c=Integer.compare(a.rows.get(i),b.rows.get(i));if(c!=0)return c;
        }
        return Integer.compare(a.rows.size(),b.rows.size());
    }
    private static final class Search {
        final int pool,maxRows;
        final Config config;final List<Objective> objectives;final Evaluator evaluator;final Random random;
        final Set<List<Integer>> seen=new HashSet<>();
        final List<Variant> archive=new ArrayList<>(),front=new ArrayList<>(),unknown=new ArrayList<>();
        int duplicates;
        Search(int pool,int maxRows,List<Objective> objectives,Config config,Evaluator evaluator){
            this.pool=pool;this.maxRows=maxRows;this.objectives=objectives;this.config=config;this.evaluator=evaluator;random=new Random(config.seed);
        }
        boolean full(){return archive.size()>=config.evaluationBudget;}
        void offer(List<Integer> rows,int generation){
            checkInterrupted();
            if(full())return;
            List<Integer> key=checkedRows(rows,pool,maxRows);
            if(!seen.add(key)){duplicates++;return;}
            List<Double> values=evaluator.evaluate(key);checkInterrupted();
            if(values==null||values.size()!=objectives.size())throw new IllegalArgumentException("Evaluator must return one value per objective");
            Variant v=new Variant(key,values,generation,objectives);archive.add(v);
            if(!v.complete){unknown.add(v);return;}
            for(Variant old:front)if(dominates(old,v,objectives))return;
            front.removeIf(old->dominates(v,old,objectives));front.add(v);
        }
        List<Integer> randomRows(){
            List<Integer> rows=new ArrayList<>(pool);for(int i=0;i<pool;i++)rows.add(i);
            Collections.shuffle(rows,random);return new ArrayList<>(rows.subList(0,1+random.nextInt(maxRows)));
        }
        List<Integer> recombine(List<Integer> a,List<Integer> b){
            List<Integer> child=new ArrayList<>(a.subList(0,random.nextInt(a.size()+1)));
            for(int i=random.nextInt(b.size()+1);i<b.size()&&child.size()<maxRows;i++)
                if(!child.contains(b.get(i)))child.add(b.get(i));
            if(child.isEmpty())child.add(a.get(random.nextInt(a.size())));
            return child;
        }
        List<Integer> mutate(List<Integer> source){
            List<Integer> rows=new ArrayList<>(source);
            int operation=random.nextInt(4);
            if(operation==0&&rows.size()>1){
                Collections.swap(rows,random.nextInt(rows.size()),random.nextInt(rows.size()));
            }else if(operation==1&&rows.size()>1){
                rows.remove(random.nextInt(rows.size()));
            }else{
                List<Integer> unused=new ArrayList<>();for(int i=0;i<pool;i++)if(!rows.contains(i))unused.add(i);
                if(!unused.isEmpty()){
                    int add=unused.get(random.nextInt(unused.size()));
                    if(operation==2&&rows.size()<maxRows)rows.add(random.nextInt(rows.size()+1),add);
                    else rows.set(random.nextInt(rows.size()),add);
                }else if(rows.size()>1)Collections.swap(rows,random.nextInt(rows.size()),random.nextInt(rows.size()));
            }
            return rows;
        }
    }
    private AiEvolutionSearch(){}
}
