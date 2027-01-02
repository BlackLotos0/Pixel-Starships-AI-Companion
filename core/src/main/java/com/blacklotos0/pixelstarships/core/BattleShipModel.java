package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable, typed ship snapshot consumed by the deterministic battle engine. Null stats mean unknown. */
public final class BattleShipModel {
    public final String id, name;
    public final List<Room> rooms;
    public final BattleFlags flags;
    public final Double hullHp;
    public final ShieldState shield;
    public final EvasionState evasion;

    public static final class ShieldState {
        public final Double currentHp,maxHp;
        public ShieldState(Double currentHp) {this(currentHp,null);}
        public ShieldState(Double currentHp,Double maxHp) {
            if(currentHp!=null && (!Double.isFinite(currentHp)||currentHp<0))throw new IllegalArgumentException("Shield HP cannot be negative");
            if(maxHp!=null&&(!Double.isFinite(maxHp)||maxHp<=0||(currentHp!=null&&currentHp>maxHp)))
                throw new IllegalArgumentException("Invalid max shield HP");
            this.currentHp=currentHp;this.maxHp=maxHp;
        }
    }

    public BattleShipModel(String id, String name, List<Room> rooms) { this(id,name,rooms,BattleFlags.unknown(),null,null); }
    public BattleShipModel(String id, String name, List<Room> rooms,BattleFlags flags) { this(id,name,rooms,flags,null,null); }
    public BattleShipModel(String id, String name, List<Room> rooms,BattleFlags flags,Double hullHp) { this(id,name,rooms,flags,hullHp,null); }
    public BattleShipModel(String id, String name, List<Room> rooms,BattleFlags flags,Double hullHp,ShieldState shield) {
        this(id,name,rooms,flags,hullHp,shield,null);
    }
    public BattleShipModel(String id, String name, List<Room> rooms,BattleFlags flags,Double hullHp,ShieldState shield,EvasionState evasion) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("Ship id is required");
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Ship name is required");
        if(hullHp!=null && hullHp<=0) throw new IllegalArgumentException("Hull HP must be positive when supplied");
        this.id=id.trim(); this.name=name.trim(); this.flags=flags==null?BattleFlags.unknown():flags; this.hullHp=hullHp; this.shield=shield;this.evasion=evasion;
        this.rooms=Collections.unmodifiableList(new ArrayList<>(rooms == null ? Collections.<Room>emptyList() : rooms));
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for (Room room:this.rooms) {
            if (room==null) throw new IllegalArgumentException("Ship room cannot be null");
            if (!ids.add(room.id)) throw new IllegalArgumentException("Duplicate room instance id: "+room.id);
        }
    }

    /** Explicit shared dodge fraction, not fabricated from engine count. */
    public static final class EvasionState {
        public final Double current,max;
        public EvasionState(Double current,Double max){
            if(current!=null&&(!Double.isFinite(current)||current<0||current>1)||max!=null&&(!Double.isFinite(max)||max<0||max>1)||
                current!=null&&max!=null&&current>max)throw new IllegalArgumentException("Evasion must be 0..100%");
            this.current=current;this.max=max;
        }
    }
    public static final class BattleFlags {
        public final Boolean specialPowerAvailable, ownShieldActive, ownCloakActive, enemyShieldActive, enemyCloakActive;
        public final Double ownShieldPercent, enemyShieldPercent;
        public final boolean applyCommunityArmorFormula;
        public final Boolean ownHasCloak, enemyHasCloak;
        public BattleFlags(Boolean specialPowerAvailable,Boolean ownShieldActive,Boolean ownCloakActive,
                           Boolean enemyShieldActive,Boolean enemyCloakActive) {
            this(specialPowerAvailable,ownShieldActive,ownCloakActive,enemyShieldActive,enemyCloakActive,null,null,false,null,null);
        }
        public BattleFlags(Boolean specialPowerAvailable,Boolean ownShieldActive,Boolean ownCloakActive,
                           Boolean enemyShieldActive,Boolean enemyCloakActive,Double ownShieldPercent,Double enemyShieldPercent) {
            this(specialPowerAvailable,ownShieldActive,ownCloakActive,enemyShieldActive,enemyCloakActive,ownShieldPercent,enemyShieldPercent,false,null,null);
        }
        public BattleFlags(Boolean specialPowerAvailable,Boolean ownShieldActive,Boolean ownCloakActive,
                           Boolean enemyShieldActive,Boolean enemyCloakActive,Double ownShieldPercent,Double enemyShieldPercent,
                           boolean applyCommunityArmorFormula) {
            this(specialPowerAvailable,ownShieldActive,ownCloakActive,enemyShieldActive,enemyCloakActive,
                    ownShieldPercent,enemyShieldPercent,applyCommunityArmorFormula,null,null);
        }
        public BattleFlags(Boolean specialPowerAvailable,Boolean ownShieldActive,Boolean ownCloakActive,
                           Boolean enemyShieldActive,Boolean enemyCloakActive,Double ownShieldPercent,Double enemyShieldPercent,
                           boolean applyCommunityArmorFormula,Boolean ownHasCloak,Boolean enemyHasCloak) {
            if(ownShieldPercent!=null && (ownShieldPercent<0 || ownShieldPercent>100)) throw new IllegalArgumentException("Own shield percent must be 0..100");
            if(enemyShieldPercent!=null && (enemyShieldPercent<0 || enemyShieldPercent>100)) throw new IllegalArgumentException("Enemy shield percent must be 0..100");
            this.specialPowerAvailable=specialPowerAvailable; this.ownShieldActive=ownShieldActive;
            this.ownCloakActive=ownCloakActive; this.enemyShieldActive=enemyShieldActive; this.enemyCloakActive=enemyCloakActive;
            this.ownShieldPercent=ownShieldPercent; this.enemyShieldPercent=enemyShieldPercent;
            this.applyCommunityArmorFormula=applyCommunityArmorFormula;
            this.ownHasCloak=ownHasCloak; this.enemyHasCloak=enemyHasCloak;
        }
        public static BattleFlags unknown() { return new BattleFlags(null,null,null,null,null); }
    }

    public static final class Room {
        public final String id, name, type, targetRoomId;
        public final int level, x, y, width, height, requestedPower, priority;
        public final Integer generatorOutput, hitPoints, maxHitPoints;
        public final int maxPower;
        public final Integer adjacentArmorBlocks;
        public final Double armorPerBlock;
        public final Weapon weapon;
        public final AndroidConfig android;
        public final RepairConfig repair;
        public final ShieldConfig shieldRecovery;
        public final EngineConfig engineRecovery;
        public final Double crewReloadStatSum;
        public final List<AiRow> aiRows;
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,
                    String targetRoomId,Weapon weapon) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,-1,null,null,targetRoomId,weapon,Collections.<AiRow>emptyList());
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,int maxPower,
                    String targetRoomId,Weapon weapon) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,maxPower,
                    null,null,targetRoomId,weapon,Collections.<AiRow>emptyList());
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,int maxPower,
                    String targetRoomId,Weapon weapon,List<AiRow> aiRows) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,maxPower,
                    null,null,targetRoomId,weapon,aiRows);
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,int maxPower,
                    Integer adjacentArmorBlocks,Double armorPerBlock,String targetRoomId,Weapon weapon,List<AiRow> aiRows) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,null,maxPower,
                    adjacentArmorBlocks,armorPerBlock,targetRoomId,weapon,aiRows);
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,Integer maxHitPoints,int maxPower,
                    Integer adjacentArmorBlocks,Double armorPerBlock,String targetRoomId,Weapon weapon,List<AiRow> aiRows) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,maxHitPoints,maxPower,
                 adjacentArmorBlocks,armorPerBlock,targetRoomId,weapon,aiRows,null);
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,Integer maxHitPoints,int maxPower,
                    Integer adjacentArmorBlocks,Double armorPerBlock,String targetRoomId,Weapon weapon,List<AiRow> aiRows,AndroidConfig android) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,maxHitPoints,maxPower,
                adjacentArmorBlocks,armorPerBlock,targetRoomId,weapon,aiRows,android,null);
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,Integer maxHitPoints,int maxPower,
                    Integer adjacentArmorBlocks,Double armorPerBlock,String targetRoomId,Weapon weapon,List<AiRow> aiRows,AndroidConfig android,RepairConfig repair) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,maxHitPoints,maxPower,
                adjacentArmorBlocks,armorPerBlock,targetRoomId,weapon,aiRows,android,repair,null);
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,Integer maxHitPoints,int maxPower,
                    Integer adjacentArmorBlocks,Double armorPerBlock,String targetRoomId,Weapon weapon,List<AiRow> aiRows,AndroidConfig android,RepairConfig repair,ShieldConfig shieldRecovery) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,maxHitPoints,maxPower,
                adjacentArmorBlocks,armorPerBlock,targetRoomId,weapon,aiRows,android,repair,shieldRecovery,null);
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,Integer maxHitPoints,int maxPower,
                    Integer adjacentArmorBlocks,Double armorPerBlock,String targetRoomId,Weapon weapon,List<AiRow> aiRows,AndroidConfig android,RepairConfig repair,ShieldConfig shieldRecovery,EngineConfig engineRecovery) {
            this(id,name,type,level,x,y,width,height,requestedPower,priority,generatorOutput,hitPoints,maxHitPoints,maxPower,adjacentArmorBlocks,armorPerBlock,targetRoomId,weapon,aiRows,android,repair,shieldRecovery,engineRecovery,null);
        }
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,Integer maxHitPoints,int maxPower,
                    Integer adjacentArmorBlocks,Double armorPerBlock,String targetRoomId,Weapon weapon,List<AiRow> aiRows,AndroidConfig android,RepairConfig repair,ShieldConfig shieldRecovery,EngineConfig engineRecovery,Double crewReloadStatSum) {
            if(crewReloadStatSum!=null)EnergyManager.crewReloadMultiplier(crewReloadStatSum);
            this.crewReloadStatSum=crewReloadStatSum;
            if (id==null || id.trim().isEmpty()) throw new IllegalArgumentException("Room id is required");
            if (name==null || name.trim().isEmpty()) throw new IllegalArgumentException("Room name is required");
            if (level<0 || x<0 || y<0 || width<0 || height<0 || requestedPower < -1) throw new IllegalArgumentException("Invalid room geometry or power");
            if (generatorOutput!=null && generatorOutput<0) throw new IllegalArgumentException("Generator output cannot be negative");
            if (hitPoints!=null && hitPoints<0) throw new IllegalArgumentException("Room HP cannot be negative");
            if (maxHitPoints!=null && maxHitPoints<=0) throw new IllegalArgumentException("Room max HP must be positive");
            if (hitPoints!=null && maxHitPoints!=null && hitPoints>maxHitPoints) throw new IllegalArgumentException("Current room HP cannot exceed max HP");
            this.id=id.trim(); this.name=name.trim(); this.type=type==null?"":type.trim(); this.level=level;
            this.x=x; this.y=y; this.width=width; this.height=height; this.requestedPower=requestedPower;
            if (maxPower < -1) throw new IllegalArgumentException("Invalid maximum power");
            if(adjacentArmorBlocks!=null && adjacentArmorBlocks<0)throw new IllegalArgumentException("Armor block count cannot be negative");
            if(armorPerBlock!=null && armorPerBlock<0)throw new IllegalArgumentException("Armor per block cannot be negative");
            this.priority=priority; this.generatorOutput=generatorOutput; this.hitPoints=hitPoints; this.maxHitPoints=maxHitPoints; this.maxPower=maxPower;
            this.adjacentArmorBlocks=adjacentArmorBlocks; this.armorPerBlock=armorPerBlock;
            this.targetRoomId=targetRoomId==null?"":targetRoomId.trim(); this.weapon=weapon;
            if(android!=null&&(weapon!=null||!EnergyManager.androidFacility(name)))throw new IllegalArgumentException("Android deployment requires exact Android facility, not a weapon");
            this.android=android;this.repair=repair;
            if(shieldRecovery!=null&&(weapon!=null||android!=null||!EnergyManager.shieldFacility(name)))
                throw new IllegalArgumentException("Shield recovery requires a shield facility");
            this.shieldRecovery=shieldRecovery;
            if(engineRecovery!=null&&(weapon!=null||android!=null||shieldRecovery!=null||!EnergyManager.engineFacility(name)))
                throw new IllegalArgumentException("Engine recovery requires an engine room");
            this.engineRecovery=engineRecovery;
            this.aiRows=Collections.unmodifiableList(new ArrayList<>(aiRows==null?Collections.<AiRow>emptyList():aiRows));
        }
    }

    public static final class AndroidConfig {
        public final int capacity,occupied,reloadTicks,initialRemaining;
        public final EnergyManager.AndroidRole role;
        public AndroidConfig(int capacity,int occupied,int reloadTicks,int initialRemaining){
            this(capacity,occupied,reloadTicks,initialRemaining,EnergyManager.AndroidRole.UNKNOWN);
        }
        public AndroidConfig(int capacity,int occupied,int reloadTicks,int initialRemaining,EnergyManager.AndroidRole role){
            if(capacity<1||capacity>100||occupied<0||occupied>capacity||reloadTicks<1||reloadTicks>72000||
                initialRemaining<0||initialRemaining>reloadTicks)throw new IllegalArgumentException("Invalid Android room capacity/reload");
            this.capacity=capacity;this.occupied=occupied;this.reloadTicks=reloadTicks;this.initialRemaining=initialRemaining;this.role=java.util.Objects.requireNonNull(role);
        }
    }
    public static final class ShieldConfig {
        /** Per-cycle restoration and max-capacity contribution are distinct. Null is unknown. */
        public final Double restoredPerCycle,capacityContribution;
        public final Boolean capacityNeedsPower;
        public final double activationThresholdPercent;
        public final int reloadTicks,initialRemaining;
        public ShieldConfig(double restoredPerCycle,int reloadTicks,int initialRemaining){
            this(restoredPerCycle,reloadTicks,initialRemaining,null,null);
        }
        public ShieldConfig(Double restoredPerCycle,int reloadTicks,int initialRemaining,Double capacityContribution,Boolean capacityNeedsPower){
            this(restoredPerCycle,reloadTicks,initialRemaining,capacityContribution,capacityNeedsPower,100.0);
        }
        public ShieldConfig(Double restoredPerCycle,int reloadTicks,int initialRemaining,Double capacityContribution,Boolean capacityNeedsPower,double activationThresholdPercent){
            if(!Double.isFinite(activationThresholdPercent)||activationThresholdPercent<0||activationThresholdPercent>100)
                throw new IllegalArgumentException("Shield activation threshold must be 0..100");
            if(restoredPerCycle!=null&&(!Double.isFinite(restoredPerCycle)||restoredPerCycle<0)||
                capacityContribution!=null&&(!Double.isFinite(capacityContribution)||capacityContribution<0))
                throw new IllegalArgumentException("Invalid shield capacity/restoration");
            if(restoredPerCycle!=null&&restoredPerCycle>0&&(reloadTicks<1||reloadTicks>72000||initialRemaining<0||initialRemaining>reloadTicks))
                throw new IllegalArgumentException("Invalid shield generator cycle");
            this.restoredPerCycle=restoredPerCycle;this.reloadTicks=reloadTicks;this.initialRemaining=initialRemaining;
            this.capacityContribution=capacityContribution;this.capacityNeedsPower=capacityNeedsPower;this.activationThresholdPercent=activationThresholdPercent;
        }
    }
    public static final class EngineConfig {
        public final Double contribution,restoredPerCycle;
        public final int reloadTicks,initialRemaining;
        public EngineConfig(Double contribution,Double restoredPerCycle,int reloadTicks,int initialRemaining){
            if(contribution!=null&&(!Double.isFinite(contribution)||contribution<0||contribution>1)||
                restoredPerCycle!=null&&(!Double.isFinite(restoredPerCycle)||restoredPerCycle<0||restoredPerCycle>1))
                throw new IllegalArgumentException("Engine evasion fractions must be 0..1");
            if(restoredPerCycle!=null&&restoredPerCycle>0&&(reloadTicks<1||reloadTicks>72000||initialRemaining<0||initialRemaining>reloadTicks))
                throw new IllegalArgumentException("Invalid engine recharge");
            this.contribution=contribution;this.restoredPerCycle=restoredPerCycle;this.reloadTicks=reloadTicks;this.initialRemaining=initialRemaining;
        }
    }
    public static final class RepairConfig {
        public final double repairStatSum;
        public final int friendlyCrew;
        public final Double hpPerTickPerStat;
        public RepairConfig(double[] repairStats,Double hpPerTickPerStat){
            repairStatSum=EnergyManager.summedRepair(repairStats);friendlyCrew=repairStats.length;
            if(hpPerTickPerStat!=null&&(!Double.isFinite(hpPerTickPerStat)||hpPerTickPerStat<0))
                throw new IllegalArgumentException("Invalid explicit repair rate");
            this.hpPerTickPerStat=hpPerTickPerStat;
        }
    }
    public static final class AiRow {
        public final int order, roomLevel;
        public final String conditionCode, actionCode;
        public AiRow(int order,int roomLevel,String conditionCode,String actionCode) {
            if(order<0 || roomLevel<0) throw new IllegalArgumentException("Invalid AI row order or room level");
            this.order=order; this.roomLevel=roomLevel; this.conditionCode=conditionCode==null?"":conditionCode.trim();
            this.actionCode=actionCode==null?"":actionCode.trim();
        }
    }

    public static final class Weapon {
        public final int reloadTicks, cooldownTicks;
        public final Integer initialReloadTicks;
        public final Double damage, hitChance, hullDamage, shieldDamage, apDamage;
        public final Integer travelTicks;
        public final boolean bypassShield;
        public final String damageType;
        public Weapon(int reloadTicks,int cooldownTicks,Double damage,String damageType) {
            this(reloadTicks,cooldownTicks,damage,null,null,damageType,null,null,null,false,null);
        }
        public Weapon(int reloadTicks,int cooldownTicks,Double damage,Integer travelTicks,Double hitChance,String damageType) {
            this(reloadTicks,cooldownTicks,damage,travelTicks,hitChance,damageType,null,null,null,false,null);
        }
        public Weapon(int reloadTicks,int cooldownTicks,Double damage,Integer travelTicks,Double hitChance,String damageType,Integer initialReloadTicks) {
            this(reloadTicks,cooldownTicks,damage,travelTicks,hitChance,damageType,initialReloadTicks,null,null,false,null);
        }
        public Weapon(int reloadTicks,int cooldownTicks,Double damage,Integer travelTicks,Double hitChance,String damageType,Integer initialReloadTicks,Double hullDamage) {
            this(reloadTicks,cooldownTicks,damage,travelTicks,hitChance,damageType,initialReloadTicks,hullDamage,null,false,null);
        }
        public Weapon(int reloadTicks,int cooldownTicks,Double damage,Integer travelTicks,Double hitChance,String damageType,
                      Integer initialReloadTicks,Double hullDamage,Double shieldDamage,boolean bypassShield) {
            this(reloadTicks,cooldownTicks,damage,travelTicks,hitChance,damageType,initialReloadTicks,hullDamage,shieldDamage,bypassShield,null);
        }
        public Weapon(int reloadTicks,int cooldownTicks,Double damage,Integer travelTicks,Double hitChance,String damageType,
                      Integer initialReloadTicks,Double hullDamage,Double shieldDamage,boolean bypassShield,Double apDamage) {
            if (reloadTicks<=0 || cooldownTicks<0) throw new IllegalArgumentException("Invalid weapon timers");
            if (initialReloadTicks!=null && (initialReloadTicks<0 || initialReloadTicks>reloadTicks)) throw new IllegalArgumentException("Initial reload ticks must be within weapon reload range");
            if (damage!=null && damage<0) throw new IllegalArgumentException("Damage cannot be negative");
            if (hullDamage!=null && hullDamage<0) throw new IllegalArgumentException("Hull damage cannot be negative");
            if (shieldDamage!=null && shieldDamage<0) throw new IllegalArgumentException("Shield damage cannot be negative");
            if (apDamage!=null && apDamage<0) throw new IllegalArgumentException("AP damage cannot be negative");
            if (travelTicks!=null && travelTicks<0) throw new IllegalArgumentException("Projectile travel ticks cannot be negative");
            if (hitChance!=null && (hitChance<0 || hitChance>1)) throw new IllegalArgumentException("Hit chance must be between 0 and 1");
            this.reloadTicks=reloadTicks; this.cooldownTicks=cooldownTicks; this.damage=damage;
            this.travelTicks=travelTicks; this.hitChance=hitChance; this.damageType=damageType==null?"":damageType.trim();
            this.initialReloadTicks=initialReloadTicks; this.hullDamage=hullDamage; this.shieldDamage=shieldDamage;
            this.bypassShield=bypassShield; this.apDamage=apDamage;
        }
    }
}
