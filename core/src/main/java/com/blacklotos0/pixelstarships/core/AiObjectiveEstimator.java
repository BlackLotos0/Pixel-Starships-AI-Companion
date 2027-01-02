package com.blacklotos0.pixelstarships.core;

/** Conditional what-if mapper for an explicit subset of known/user-observed predicates.
 * No catalogue entry becomes runtime-verified here, and no command compatibility is inferred.
 */
public final class AiObjectiveEstimator {
    public static final class State {
        public final Boolean ownShield,enemyShield,specialPower,targetDestroyed;
        public final Double targetHpPercent;
        public State(Boolean ownShield,Boolean enemyShield,Boolean specialPower,Boolean targetDestroyed,Double targetHpPercent){
            if(targetHpPercent!=null&&(!Double.isFinite(targetHpPercent)||targetHpPercent<0||targetHpPercent>100))
                throw new IllegalArgumentException("Target HP must be 0–100");
            this.ownShield=ownShield;this.enemyShield=enemyShield;this.specialPower=specialPower;
            this.targetDestroyed=targetDestroyed;this.targetHpPercent=targetHpPercent;
        }
    }
    private static AiSchedulePreview.Truth truth(Boolean value){
        return value==null?AiSchedulePreview.Truth.UNKNOWN:value?AiSchedulePreview.Truth.TRUE:AiSchedulePreview.Truth.FALSE;
    }
    private static Boolean not(Boolean value){return value==null?null:!value;}
    /** Exact code AND exact English label required; conflicting or unsupported labels remain unknown. */
    public static AiSchedulePreview.Truth evaluate(String code,String name,State state){
        if(code==null||name==null||state==null)return AiSchedulePreview.Truth.UNKNOWN;
        Boolean value=null;Double hp=state.targetHpPercent;
        switch(code+"|"+name){
            case "C001|None":value=true;break;
            case "C065|Special Power Not Available":value=not(state.specialPower);break;
            case "C066|Special Power Available":value=state.specialPower;break;
            case "C104|Target Room Destroyed":value=state.targetDestroyed;break;
            case "C105|Target Room HP > 0%":value=hp==null?null:hp>0;break;
            case "C106|Target Room HP <= 25%":value=hp==null?null:hp<=25;break;
            case "C107|Target Room HP > 25%":value=hp==null?null:hp>25;break;
            case "C108|Target Room HP <= 50%":value=hp==null?null:hp<=50;break;
            case "C109|Target Room HP > 50%":value=hp==null?null:hp>50;break;
            case "C110|Target Room HP <= 75%":value=hp==null?null:hp<=75;break;
            case "C111|Target Room HP > 75%":value=hp==null?null:hp>75;break;
            case "C112|Target Room HP < 100%":value=hp==null?null:hp<100;break;
            case "C113|Target Room HP is Full":value=hp==null?null:hp==100;break;
            case "C326|Your Ship has no Active Shields":value=not(state.ownShield);break;
            case "C327|Your Ship has Active Shields":value=state.ownShield;break;
            case "C601|Enemy Ship no Active Shields":value=not(state.enemyShield);break;
            // This mapping refers to active shields as in the user-observed
            // hypothesis, not shield room HP or an official compatibility claim.
            case "C602|Enemy Ship has Shields":value=state.enemyShield;break;
            default:break;
        }
        return truth(value);
    }
    public static AiVariantOptimizer.Evaluation estimate(String conditionCode,String conditionName,String action,String desiredAction,
                                                          State state,boolean assumePairValid){
        AiSchedulePreview.Truth t=evaluate(conditionCode,conditionName,state);
        if(t==AiSchedulePreview.Truth.FALSE)return AiVariantOptimizer.Evaluation.INACTIVE;
        if(t==AiSchedulePreview.Truth.TRUE&&assumePairValid&&action!=null&&action.equals(desiredAction))
            return AiVariantOptimizer.Evaluation.VERY_HELPFUL;
        // Other actions may be useful or hazardous; do not assign fabricated scores.
        return AiVariantOptimizer.Evaluation.UNKNOWN;
    }
    private AiObjectiveEstimator(){}
}
