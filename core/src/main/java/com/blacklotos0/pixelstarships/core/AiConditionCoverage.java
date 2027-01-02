package com.blacklotos0.pixelstarships.core;

import java.util.*;
import java.util.concurrent.CancellationException;

/** Static coverage under explicitly supplied states and a circular schedule hypothesis.
 * No proof of in-game reachability, compatibility, actual state transitions, or allocation. */
public final class AiConditionCoverage {
    public static final int MAX_ROWS=50,MAX_SCENARIOS=32,MAX_TICKS=500,MAX_CONFLICT_FINDINGS=256;
    public static final class Row {
        public final String conditionCode,conditionName,actionCode,actionName,scopeKey;
        public final AiSchedulePreview.Validity validity;
        public final Integer maxPower;
        public Row(String conditionCode,String conditionName,String actionCode,String actionName,
                   AiSchedulePreview.Validity validity,String scopeKey,Integer maxPower){
            this.conditionCode=Objects.requireNonNull(conditionCode);this.conditionName=Objects.requireNonNull(conditionName);
            this.actionCode=Objects.requireNonNull(actionCode);this.actionName=Objects.requireNonNull(actionName);
            this.validity=validity==null?AiSchedulePreview.Validity.UNKNOWN:validity;
            this.scopeKey=scopeKey==null?"":scopeKey.trim();
            if(maxPower!=null&&(maxPower<0||maxPower>1000))throw new IllegalArgumentException("Invalid explicit max power");
            this.maxPower=maxPower;
        }
    }
    public static final class Scenario {
        public final String label;
        public final AiObjectiveEstimator.State state;
        public final Map<Integer,AiSchedulePreview.Validity> validityOverrides;
        public Scenario(String label,AiObjectiveEstimator.State state){this(label,state,Collections.emptyMap());}
        /** Explicit per-scenario assumptions override the row's default validity (zero-based row index). */
        public Scenario(String label,AiObjectiveEstimator.State state,Map<Integer,AiSchedulePreview.Validity> validityOverrides){
            this.label=Objects.requireNonNull(label);this.state=state==null?new AiObjectiveEstimator.State(null,null,null,null,null):state;
            Map<Integer,AiSchedulePreview.Validity> copy=new HashMap<>();
            for(Map.Entry<Integer,AiSchedulePreview.Validity> e:Objects.requireNonNull(validityOverrides).entrySet()){
                if(e.getKey()==null||e.getKey()<0||e.getKey()>=MAX_ROWS)throw new IllegalArgumentException("Invalid row override index");
                copy.put(e.getKey(),e.getValue()==null?AiSchedulePreview.Validity.UNKNOWN:e.getValue());
            }
            this.validityOverrides=Collections.unmodifiableMap(copy);
        }
    }
    public static final class ScenarioCoverage {
        public final int scenarioIndex,visits;
        public final AiSchedulePreview.Truth truth;
        public final AiSchedulePreview.Validity validity;
        /** Conditional outcome if visited; visits may be zero. */
        public final AiSchedulePreview.Outcome outcome;
        private ScenarioCoverage(int index,int visits,AiSchedulePreview.Truth truth,AiSchedulePreview.Validity validity){
            this.scenarioIndex=index;this.visits=visits;this.truth=truth;this.validity=validity;
            outcome=truth==AiSchedulePreview.Truth.UNKNOWN?AiSchedulePreview.Outcome.CONDITION_UNKNOWN:
                truth==AiSchedulePreview.Truth.FALSE?AiSchedulePreview.Outcome.CONDITION_FALSE:
                validity==AiSchedulePreview.Validity.INVALID?AiSchedulePreview.Outcome.ACTION_INVALID:
                validity==AiSchedulePreview.Validity.UNKNOWN?AiSchedulePreview.Outcome.ACTION_UNKNOWN:
                AiSchedulePreview.Outcome.WOULD_EXECUTE;
        }
    }
    public static final class RowCoverage {
        public final int index,trueStates,falseStates,unknownStates,visits,trueVisits,falseVisits,unknownVisits,
            wouldExecuteVisits,invalidVisits,actionUnknownVisits;
        public final List<ScenarioCoverage> scenarios;
        private RowCoverage(int index,List<ScenarioCoverage> states){
            this.index=index;this.scenarios=Collections.unmodifiableList(new ArrayList<>(states));
            int ts=0,fs=0,us=0,total=0,tv=0,fv=0,uv=0,exec=0,invalid=0,actionUnknown=0;
            for(ScenarioCoverage s:states){
                total+=s.visits;
                switch(s.truth){
                    case TRUE:ts++;tv+=s.visits;break;
                    case FALSE:fs++;fv+=s.visits;break;
                    case UNKNOWN:us++;uv+=s.visits;break;
                }
                switch(s.outcome){
                    case WOULD_EXECUTE:exec+=s.visits;break;
                    case ACTION_INVALID:invalid+=s.visits;break;
                    case ACTION_UNKNOWN:actionUnknown+=s.visits;break;
                    default:break;
                }
            }
            trueStates=ts;falseStates=fs;unknownStates=us;visits=total;
            trueVisits=tv;falseVisits=fv;unknownVisits=uv;wouldExecuteVisits=exec;invalidVisits=invalid;actionUnknownVisits=actionUnknown;
        }
    }
    public enum ConflictKind { ALTERNATING_POWER_INTENT, ALTERNATING_TARGET_INTENT, OVERLAPPING_PREDICATES_ONLY, UNRESOLVED_INTENT }
    public static final class Conflict {
        public final int firstIndex,secondIndex;
        public final ConflictKind kind;
        public final List<Integer> scenarioIndexes;
        public final String detail;
        private Conflict(int i,int j,ConflictKind kind,List<Integer> states,String detail){
            firstIndex=i;secondIndex=j;this.kind=kind;scenarioIndexes=Collections.unmodifiableList(new ArrayList<>(states));
            this.detail=detail;
        }
    }
    public static final class Result {
        public final List<RowCoverage> rows;
        public final List<Conflict> conflicts;
        public final int scenarioCount,ticks,omittedConflictCount;
        /** If the input contains multiple scopes or a mix of known/unknown scopes, linear scheduling is only a supplied-list hypothesis. */
        public final boolean mixedScope;
        private Result(List<RowCoverage> rows,List<Conflict> conflicts,int scenarioCount,int ticks,int omitted,boolean mixedScope){
            this.rows=Collections.unmodifiableList(new ArrayList<>(rows));
            this.conflicts=Collections.unmodifiableList(new ArrayList<>(conflicts));this.scenarioCount=scenarioCount;
            this.ticks=ticks;omittedConflictCount=omitted;this.mixedScope=mixedScope;
        }
    }
    /** Independent scenario states; circular pointer starts at row zero in every scenario. */
    public static Result audit(List<Row> rows,List<Scenario> scenarios,int ticks){
        if(rows==null||rows.isEmpty()||rows.size()>MAX_ROWS||scenarios==null||scenarios.isEmpty()||
            scenarios.size()>MAX_SCENARIOS||ticks<1||ticks>MAX_TICKS)throw new IllegalArgumentException("Audit limits exceeded");
        List<Row> input=new ArrayList<>(rows);List<Scenario> states=new ArrayList<>(scenarios);
        Set<String> scopes=new HashSet<>();
        for(Row row:input)scopes.add(Objects.requireNonNull(row).scopeKey);
        for(Scenario scenario:states){
            Objects.requireNonNull(scenario);
            for(int index:scenario.validityOverrides.keySet())if(index>=input.size())throw new IllegalArgumentException("Override row does not exist");
        }
        boolean mixedScope=scopes.size()>1;
        List<RowCoverage> coverage=new ArrayList<>();
        for(int i=0;i<input.size();i++){
            checkInterrupted();
            Row row=input.get(i);List<ScenarioCoverage> perState=new ArrayList<>();
            int visits=visits(ticks,input.size(),i);
            for(int j=0;j<states.size();j++){
                Scenario scenario=states.get(j);
                AiSchedulePreview.Truth truth=AiObjectiveEstimator.evaluate(row.conditionCode,row.conditionName,scenario.state);
                AiSchedulePreview.Validity validity=scenario.validityOverrides.getOrDefault(i,row.validity);
                perState.add(new ScenarioCoverage(j,visits,truth,validity));
            }
            coverage.add(new RowCoverage(i,perState));
        }
        // Bounded, pairwise grouped observations; no cross-room findings.
        List<Conflict> conflicts=new ArrayList<>();int omitted=0;
        for(int i=0;i<input.size();i++)for(int j=i+1;j<input.size();j++){
            checkInterrupted();
            Row a=input.get(i),b=input.get(j);
            if(a.scopeKey.isEmpty()||!a.scopeKey.equals(b.scopeKey))continue;
            Relation relation=relation(a,b);
            if(relation==Relation.NONE)continue;
            Map<ConflictKind,List<Integer>> byKind=new EnumMap<>(ConflictKind.class);
            for(int s=0;s<states.size();s++){
                ScenarioCoverage x=coverage.get(i).scenarios.get(s),y=coverage.get(j).scenarios.get(s);
                if(x.truth==AiSchedulePreview.Truth.FALSE||y.truth==AiSchedulePreview.Truth.FALSE||
                    x.validity==AiSchedulePreview.Validity.INVALID||y.validity==AiSchedulePreview.Validity.INVALID)continue;
                ConflictKind kind;
                if(x.truth!=AiSchedulePreview.Truth.TRUE||y.truth!=AiSchedulePreview.Truth.TRUE||
                    x.validity!=AiSchedulePreview.Validity.VALID||y.validity!=AiSchedulePreview.Validity.VALID||
                    relation==Relation.UNRESOLVED_POWER)kind=ConflictKind.UNRESOLVED_INTENT;
                else if(x.visits==0||y.visits==0||mixedScope)kind=ConflictKind.OVERLAPPING_PREDICATES_ONLY;
                else kind=relation==Relation.POWER?ConflictKind.ALTERNATING_POWER_INTENT:ConflictKind.ALTERNATING_TARGET_INTENT;
                byKind.computeIfAbsent(kind,k->new ArrayList<>()).add(s);
            }
            for(Map.Entry<ConflictKind,List<Integer>> e:byKind.entrySet()){
                if(conflicts.size()>=MAX_CONFLICT_FINDINGS){omitted++;continue;}
                conflicts.add(new Conflict(i,j,e.getKey(),e.getValue(),detail(e.getKey())));
            }
        }
        return new Result(coverage,conflicts,states.size(),ticks,omitted,mixedScope);
    }
    private static int visits(int ticks,int rows,int index){return ticks/rows+(index<ticks%rows?1:0);}
    private static void checkInterrupted(){if(Thread.currentThread().isInterrupted())throw new CancellationException("Condition audit interrupted");}
    private enum Relation { NONE, POWER, TARGET, UNRESOLVED_POWER }
    private static Relation relation(Row a,Row b){
        int aa=power(a),bb=power(b);
        // -2 unsupported; -1 MAX symbolic, 0..6 fixed.
        if(aa>=-1&&bb>=-1){
            if(aa==bb)return Relation.NONE;
            // Same exact scope; conflicting maximum evidence never guessed.
            if(a.maxPower!=null&&b.maxPower!=null&&!a.maxPower.equals(b.maxPower))return Relation.UNRESOLVED_POWER;
            Integer max=a.maxPower!=null?a.maxPower:b.maxPower;
            if(max==null||aa>max||bb>max)return Relation.UNRESOLVED_POWER;
            int left=aa==-1?max:aa,right=bb==-1?max:bb;
            return left!=right?Relation.POWER:Relation.NONE;
        }
        String x=a.actionCode+"|"+a.actionName,y=b.actionCode+"|"+b.actionName;
        if((x.equals("A001|Set No Target")&&y.equals("A093|Target Enemy Shield Room"))||
           (y.equals("A001|Set No Target")&&x.equals("A093|Target Enemy Shield Room")))return Relation.TARGET;
        return Relation.NONE;
    }
    private static int power(Row r){
        switch(r.actionCode+"|"+r.actionName){
            case "A035|Set Maximum Power":return -1;
            case "A036|Set Zero Power":return 0;
            case "A037|Set Power To 1":return 1;
            case "A038|Set Power To 2":return 2;
            case "A039|Set Power To 3":return 3;
            case "A040|Set Power To 4":return 4;
            case "A041|Set Power To 5":return 5;
            case "A042|Set Power To 6":return 6;
            default:return -2;
        }
    }
    private static String detail(ConflictKind kind){
        switch(kind){
            case ALTERNATING_POWER_INTENT:return "Opposing requested power values on separate hypothetical visits; actual allocation and reload effects not proved.";
            case ALTERNATING_TARGET_INTENT:return "Opposing target intents on separate hypothetical visits; actual target changes not proved.";
            case OVERLAPPING_PREDICATES_ONLY:return "Both predicates true under supplied state; alternating visits not established within this horizon/scope.";
            default:return "Potential opposing intents remain unresolved because condition, validity or exact power bounds are unknown/inconsistent.";
        }
    }
    private AiConditionCoverage(){}
}
