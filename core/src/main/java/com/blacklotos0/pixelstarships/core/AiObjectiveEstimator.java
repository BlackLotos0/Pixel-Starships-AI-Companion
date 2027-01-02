package com.blacklotos0.pixelstarships.core;

/** Conditional what-if mapper for an explicit subset of known/user-observed predicates.
 * No catalogue entry becomes runtime-verified here, and no command compatibility is inferred.
 */
public final class AiObjectiveEstimator {
    /** Explicit hypothetical state only. Null means unknown; no values are inferred. */
    public static final class Details {
        public final Boolean targetExists;
        public final Boolean currentEnemyPresent;
        public final Boolean currentFriendlyPresent;
        public final Boolean targetEnemyPresent;
        public final Boolean targetFriendlyPresent;
        public final Boolean ownCloakActive;
        public final Boolean enemyCloakActive;
        public final Double currentRoomHpPercent;
        public final Boolean currentRoomDestroyed;
        public final Boolean currentRoomAnyStatus;
        public final Boolean targetRoomAnyStatus;
        public final Boolean currentRoomReloadFull;
        public final Boolean currentRoomOnCooldown;
        public final Double ownShipHpPercent;
        public final Double enemyShipHpPercent;
        public Details(Boolean targetExists,
                       Boolean currentEnemyPresent,
                       Boolean currentFriendlyPresent,
                       Boolean targetEnemyPresent,
                       Boolean targetFriendlyPresent,
                       Boolean ownCloakActive,
                       Boolean enemyCloakActive,
                       Double currentRoomHpPercent,
                       Boolean currentRoomDestroyed,
                       Boolean currentRoomAnyStatus,
                       Boolean targetRoomAnyStatus,
                       Boolean currentRoomReloadFull,
                       Boolean currentRoomOnCooldown,
                       Double ownShipHpPercent,
                       Double enemyShipHpPercent){
            validatePercent(currentRoomHpPercent, "currentRoomHpPercent");
            validatePercent(ownShipHpPercent, "ownShipHpPercent");
            validatePercent(enemyShipHpPercent, "enemyShipHpPercent");
            this.targetExists=targetExists;
            this.currentEnemyPresent=currentEnemyPresent;
            this.currentFriendlyPresent=currentFriendlyPresent;
            this.targetEnemyPresent=targetEnemyPresent;
            this.targetFriendlyPresent=targetFriendlyPresent;
            this.ownCloakActive=ownCloakActive;
            this.enemyCloakActive=enemyCloakActive;
            this.currentRoomHpPercent=currentRoomHpPercent;
            this.currentRoomDestroyed=currentRoomDestroyed;
            this.currentRoomAnyStatus=currentRoomAnyStatus;
            this.targetRoomAnyStatus=targetRoomAnyStatus;
            this.currentRoomReloadFull=currentRoomReloadFull;
            this.currentRoomOnCooldown=currentRoomOnCooldown;
            this.ownShipHpPercent=ownShipHpPercent;
            this.enemyShipHpPercent=enemyShipHpPercent;
        }
    }
    private static void validatePercent(Double value,String name){
        if(value!=null&&(!Double.isFinite(value)||value<0||value>100))
            throw new IllegalArgumentException(name+" must be 0–100");
    }
    public static final class State {
        public final Boolean ownShield,enemyShield,specialPower,targetDestroyed;
        public final Double targetHpPercent;
        public final Details details;
        public State(Boolean ownShield,Boolean enemyShield,Boolean specialPower,Boolean targetDestroyed,Double targetHpPercent){
            this(ownShield,enemyShield,specialPower,targetDestroyed,targetHpPercent,null);
        }
        public State(Boolean ownShield,Boolean enemyShield,Boolean specialPower,Boolean targetDestroyed,Double targetHpPercent,
                     Details details){
            validatePercent(targetHpPercent,"Target HP");
            this.ownShield=ownShield;this.enemyShield=enemyShield;this.specialPower=specialPower;
            this.targetDestroyed=targetDestroyed;this.targetHpPercent=targetHpPercent;this.details=details;
        }
    }
    private static AiSchedulePreview.Truth truth(Boolean value){
        return value==null?AiSchedulePreview.Truth.UNKNOWN:value?AiSchedulePreview.Truth.TRUE:AiSchedulePreview.Truth.FALSE;
    }
    private static Boolean not(Boolean value){return value==null?null:!value;}
    /** Exact code AND exact English label required; conflicting or unsupported labels remain unknown. */
    public static AiSchedulePreview.Truth evaluate(String code,String name,State state){
        if(code==null||name==null||state==null)return AiSchedulePreview.Truth.UNKNOWN;
        Details details=state.details;
        // Legacy callers supplied target HP/destroyed directly. New callers must
        // explicitly establish that a target exists rather than infer it.
        boolean targetKnown=details==null||Boolean.TRUE.equals(details.targetExists);
        Boolean value=null;
        Double hp=targetKnown?state.targetHpPercent:null;
        Double currentHp=details==null?null:details.currentRoomHpPercent;
        Double ownHp=details==null?null:details.ownShipHpPercent;
        Double enemyHp=details==null?null:details.enemyShipHpPercent;
        switch(code+"|"+name){
            case "C001|None":value=true;break;
            case "C065|Special Power Not Available":value=not(state.specialPower);break;
            case "C066|Special Power Available":value=state.specialPower;break;
            case "C104|Target Room Destroyed":value=targetKnown?state.targetDestroyed:null;break;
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
            case "C151|Current Room Has Enemy Crew":value=(details==null?null:details.currentEnemyPresent);break;
            case "C152|Current Room Has No Enemy Crew":value=not((details==null?null:details.currentEnemyPresent));break;
            case "C154|Current Room Has Friendly Crew":value=(details==null?null:details.currentFriendlyPresent);break;
            case "C155|Current Room Has No Friendly Crew":value=not((details==null?null:details.currentFriendlyPresent));break;
            case "C099|Target Room Has Enemy Crew":value=(details==null||!targetKnown?null:details.targetEnemyPresent);break;
            case "C100|Target Room Has No Enemy Crew":value=not((details==null||!targetKnown?null:details.targetEnemyPresent));break;
            case "C102|Target Room Has Friendly Crew":value=(details==null||!targetKnown?null:details.targetFriendlyPresent);break;
            case "C103|Target Room Has No Friendly Crew":value=not((details==null||!targetKnown?null:details.targetFriendlyPresent));break;
            case "C261|Your Ship Has Cloak":value=(details==null?null:details.ownCloakActive);break;
            case "C262|Your Ship Has No Cloak":value=not((details==null?null:details.ownCloakActive));break;
            case "C545|Enemy Ship Has Cloak":value=(details==null?null:details.enemyCloakActive);break;
            case "C546|Enemy Ship Has No Cloak":value=not((details==null?null:details.enemyCloakActive));break;
            case "C157|Current Room Destroyed":value=details==null?null:details.currentRoomDestroyed;break;
            case "C158|Current Room HP > 0%":value=currentHp==null?null:currentHp>0;break;
            case "C159|Current Room HP <= 25%":value=currentHp==null?null:currentHp<=25;break;
            case "C160|Current Room HP > 25%":value=currentHp==null?null:currentHp>25;break;
            case "C161|Current Room HP <= 50%":value=currentHp==null?null:currentHp<=50;break;
            case "C162|Current Room HP > 50%":value=currentHp==null?null:currentHp>50;break;
            case "C163|Current Room HP <= 75%":value=currentHp==null?null:currentHp<=75;break;
            case "C164|Current Room HP > 75%":value=currentHp==null?null:currentHp>75;break;
            case "C165|Current Room HP < 100%":value=currentHp==null?null:currentHp<100;break;
            case "C166|Current Room has Full HP":value=currentHp==null?null:currentHp==100;break;
            case "C183|Current Room Has Status Effect":value=details==null?null:details.currentRoomAnyStatus;break;
            case "C118|Target Room Has Status Effect":value=details==null||!targetKnown?null:details.targetRoomAnyStatus;break;
            case "C181|Current Room Reload Full":value=(details==null?null:details.currentRoomReloadFull);break;
            case "C180|Current Room Reload Not Full":value=not((details==null?null:details.currentRoomReloadFull));break;
            case "C143|Current Room On Cooldown":value=(details==null?null:details.currentRoomOnCooldown);break;
            case "C142|Current Room Not On Cooldown":value=not((details==null?null:details.currentRoomOnCooldown));break;
            case "C309|Your Ship HP <= 25%":value=ownHp==null?null:ownHp<=25;break;
            case "C310|Your Ship HP > 25%":value=ownHp==null?null:ownHp>25;break;
            case "C311|Your Ship HP <= 50%":value=ownHp==null?null:ownHp<=50;break;
            case "C312|Your Ship HP > 50%":value=ownHp==null?null:ownHp>50;break;
            case "C313|Your Ship HP <= 75%":value=ownHp==null?null:ownHp<=75;break;
            case "C314|Your Ship HP > 75%":value=ownHp==null?null:ownHp>75;break;
            case "C315|Your Ship HP < 100%":value=ownHp==null?null:ownHp<100;break;
            case "C316|Your Ship HP Undamaged":value=ownHp==null?null:ownHp==100;break;
            case "C593|Enemy Ship HP <= 25%":value=enemyHp==null?null:enemyHp<=25;break;
            case "C594|Enemy Ship HP > 25%":value=enemyHp==null?null:enemyHp>25;break;
            case "C595|Enemy Ship HP <= 50%":value=enemyHp==null?null:enemyHp<=50;break;
            case "C596|Enemy Ship HP > 50%":value=enemyHp==null?null:enemyHp>50;break;
            case "C597|Enemy Ship HP <= 75%":value=enemyHp==null?null:enemyHp<=75;break;
            case "C598|Enemy Ship HP > 75%":value=enemyHp==null?null:enemyHp>75;break;
            case "C599|Enemy Ship HP < 100%":value=enemyHp==null?null:enemyHp<100;break;
            case "C600|Enemy Ship HP Undamaged":value=enemyHp==null?null:enemyHp==100;break;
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
