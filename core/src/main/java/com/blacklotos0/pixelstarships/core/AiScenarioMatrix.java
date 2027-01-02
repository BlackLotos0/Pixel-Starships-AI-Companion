package com.blacklotos0.pixelstarships.core;
import java.util.*;

/** A deterministic, explicitly hypothetical state matrix; never infers actual combat outcomes. */
public final class AiScenarioMatrix {
    public enum Axis { OWN_SHIELD, ENEMY_SHIELD, SPECIAL_AVAILABLE, TARGET_ABOVE_HALF, TARGET_DESTROYED }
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
    public static List<AiVariantOptimizer.Evaluation> evaluate(List<Scenario> matrix,String condition,String name,String action,boolean assumePairValid){
        if(matrix==null||matrix.isEmpty()||matrix.size()>AiVariantOptimizer.MAX_SCENARIOS)throw new IllegalArgumentException("Matrix size");
        List<AiVariantOptimizer.Evaluation> values=new ArrayList<>(matrix.size());
        for(Scenario scenario:matrix)values.add(AiObjectiveEstimator.estimate(condition,name,action,scenario.desiredAction,scenario.state,assumePairValid));
        return Collections.unmodifiableList(values);
    }
    private AiScenarioMatrix(){}
}
