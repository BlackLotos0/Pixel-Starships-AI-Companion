package com.blacklotos0.pixelstarships.core;
import java.util.*;

/** A deterministic, explicitly hypothetical state matrix; never infers actual combat outcomes. */
public final class AiScenarioMatrix {
    public enum Axis { OWN_SHIELD, ENEMY_SHIELD, SPECIAL_AVAILABLE, TARGET_ABOVE_HALF, TARGET_DESTROYED,
        OWN_CLOAK_ACTIVE, ENEMY_CLOAK_ACTIVE, CURRENT_ENEMY_PRESENT, TARGET_ENEMY_PRESENT, CURRENT_ROOM_ABOVE_HALF,
        OWN_HULL_ABOVE_HALF, ENEMY_HULL_ABOVE_HALF }
    public static final class Scenario {
        public final AiObjectiveEstimator.State state;
        public final String desiredAction,label;
        private Scenario(AiObjectiveEstimator.State state,String desiredAction,String label){
            this.state=state;this.desiredAction=desiredAction;this.label=label;
        }
    }
    public static List<Scenario> build(Axis axis,String trueAction,String falseAction){
        if(axis==null||trueAction==null||trueAction.isEmpty()||falseAction==null||falseAction.isEmpty())
            throw new IllegalArgumentException("Two explicit goal actions required");
        if(axis.ordinal()>=Axis.OWN_CLOAK_ACTIVE.ordinal())return buildExtended(axis,trueAction,falseAction);
        List<Scenario> result=new ArrayList<>(32);
        for(boolean own:new boolean[]{false,true})for(boolean enemy:new boolean[]{false,true})
            for(boolean special:new boolean[]{false,true})for(double hp:new double[]{0,25,75,100}){
                boolean destroyed=hp==0;
                boolean active;
                switch(axis){
                    case OWN_SHIELD:active=own;break;case ENEMY_SHIELD:active=enemy;break;
                    case SPECIAL_AVAILABLE:active=special;break;case TARGET_ABOVE_HALF:active=hp>50;break;
                    case TARGET_DESTROYED:active=destroyed;break;default:throw new IllegalArgumentException("Axis");
                }
                result.add(new Scenario(new AiObjectiveEstimator.State(own,enemy,special,destroyed,hp),
                    active?trueAction:falseAction,"Щиты свои "+(own?"+":"−")+", противника "+(enemy?"+":"−")+
                    ", способность "+(special?"+":"−")+", HP цели "+(int)hp+"%"));
            }
        return Collections.unmodifiableList(result);
    }
    private static List<Scenario> buildExtended(Axis axis,String yes,String no){
        List<Scenario> result=new ArrayList<>(32);
        if(axis==Axis.OWN_HULL_ABOVE_HALF||axis==Axis.ENEMY_HULL_ABOVE_HALF){
            for(double ownHp:new double[]{25,75})for(double enemyHp:new double[]{25,75})
                for(boolean own:new boolean[]{false,true})for(boolean enemy:new boolean[]{false,true})for(boolean special:new boolean[]{false,true}){
                    AiObjectiveEstimator.Details details=new AiObjectiveEstimator.Details(null,null,null,null,null,null,null,
                        null,null,null,null,null,null,ownHp,enemyHp);
                    boolean branch=axis==Axis.OWN_HULL_ABOVE_HALF?ownHp>50:enemyHp>50;
                    result.add(new Scenario(new AiObjectiveEstimator.State(own,enemy,special,null,null,details),branch?yes:no,
                        "Hull "+(int)ownHp+"/"+(int)enemyHp+"%, щиты "+own+"/"+enemy+", способность "+special));
                }
        }else{
            for(boolean own:new boolean[]{false,true})for(boolean enemy:new boolean[]{false,true})
                for(boolean current:new boolean[]{false,true})for(boolean target:new boolean[]{false,true})for(double hp:new double[]{25,75}){
                    AiObjectiveEstimator.Details details=new AiObjectiveEstimator.Details(true,current,null,target,null,own,enemy,hp,false,null,null,null,null,null,null);
                    boolean branch;
                    switch(axis){
                        case OWN_CLOAK_ACTIVE:branch=own;break;case ENEMY_CLOAK_ACTIVE:branch=enemy;break;
                        case CURRENT_ENEMY_PRESENT:branch=current;break;case TARGET_ENEMY_PRESENT:branch=target;break;
                        case CURRENT_ROOM_ABOVE_HALF:branch=hp>50;break;default:throw new IllegalArgumentException("Axis");
                    }
                    result.add(new Scenario(new AiObjectiveEstimator.State(null,null,null,null,null,details),branch?yes:no,
                        "Cloak "+own+"/"+enemy+", враги в своём/целевом отсеке "+current+"/"+target+", HP "+(int)hp+"%"));
                }
        }
        return Collections.unmodifiableList(result);
    }
    public static List<AiVariantOptimizer.Evaluation> evaluate(List<Scenario> matrix,String condition,String name,String action,boolean assumePairValid){
        if(matrix==null||matrix.isEmpty()||matrix.size()>AiVariantOptimizer.MAX_SCENARIOS)throw new IllegalArgumentException("Matrix size");
        List<AiVariantOptimizer.Evaluation> values=new ArrayList<>(matrix.size());
        for(Scenario scenario:matrix)values.add(AiObjectiveEstimator.estimate(condition,name,action,scenario.desiredAction,scenario.state,assumePairValid));
        return Collections.unmodifiableList(values);
    }
    private AiScenarioMatrix(){}
}
