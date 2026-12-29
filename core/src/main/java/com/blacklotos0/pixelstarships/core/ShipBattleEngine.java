package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Iterator;
import java.util.Random;

/** Deterministic two-ship tick engine. It never invents missing weapon, HP or energy values. */
public final class ShipBattleEngine {
    public static final int TICKS_PER_SECOND=40;
    public enum EventType { AI_ROW_EXECUTED, AI_ROW_SKIPPED, AI_ROW_UNKNOWN, AI_ROW_UNSUPPORTED, ENERGY_ALLOCATED, POWER_STARVED, WEAPON_READY, WEAPON_FIRED, PROJECTILE_HIT, PROJECTILE_MISSED, DAMAGE_APPLIED, ROOM_DESTROYED, UNSUPPORTED_MECHANIC, BATTLE_FINISHED }
    public static final class Event {
        public final int tick; public final String shipId,roomId,targetRoomId,message; public final EventType type;
        Event(int tick,String shipId,String roomId,String targetRoomId,EventType type,String message) {
            this.tick=tick; this.shipId=shipId; this.roomId=roomId; this.targetRoomId=targetRoomId; this.type=type; this.message=message;
        }
    }
    public static final class Result {
        public final int ticksRun; public final String winnerShipId; public final boolean durationExpired;
        public final List<Event> events; public final List<String> limitations;
        Result(int ticks,String winner,boolean durationExpired,List<Event> events,List<String> limitations) {
            this.ticksRun=ticks; this.winnerShipId=winner; this.durationExpired=durationExpired;
            this.events=Collections.unmodifiableList(new ArrayList<>(events));
            this.limitations=Collections.unmodifiableList(new ArrayList<>(limitations));
        }
    }
    private static final class PendingProjectile {
        final String attackerShipId,sourceRoomId,targetRoomId; final int impactTick; final double damage,hitChance;
        PendingProjectile(String a,String s,String t,int impact,double damage,double chance) {
            attackerShipId=a;sourceRoomId=s;targetRoomId=t;impactTick=impact;this.damage=damage;hitChance=chance;
        }
    }
    private static final class RuntimeRoom {
        final BattleShipModel.Room source; double hp; int allocated,reload,cooldown,requestedPower,aiPointer; String targetRoomId; boolean destroyed;
        RuntimeRoom(BattleShipModel.Room room) { source=room; hp=room.hitPoints==null?-1.0:room.hitPoints.doubleValue(); reload=room.weapon==null?0:room.weapon.reloadTicks; cooldown=0; requestedPower=room.requestedPower; targetRoomId=room.targetRoomId; }
    }
    private static final class RuntimeShip {
        final BattleShipModel source; final Map<String,RuntimeRoom> rooms=new LinkedHashMap<>();
        Boolean specialPowerAvailable;
        RuntimeShip(BattleShipModel ship) { source=ship; specialPowerAvailable=ship.flags.specialPowerAvailable; for (BattleShipModel.Room room:ship.rooms) rooms.put(room.id,new RuntimeRoom(room)); }
    }

    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int energyCap) {
        if (attacker==null || defender==null) throw new IllegalArgumentException("Both ship snapshots are required");
        if (attacker.id.equals(defender.id)) throw new IllegalArgumentException("Attacker and defender must be different ships");
        if (durationTicks<1 || durationTicks>40*60*30) throw new IllegalArgumentException("Battle duration must be between 1 tick and 30 minutes");
        if (energyCap<1) throw new IllegalArgumentException("Energy cap must be positive");
        RuntimeShip a=new RuntimeShip(attacker), d=new RuntimeShip(defender);
        List<Event> events=new ArrayList<>(); List<String> limitations=new ArrayList<>();
        boolean[] unknown={false};
        List<PendingProjectile> projectiles=new ArrayList<>();
        Random hitRandom=new Random((attacker.id+"|"+defender.id).hashCode());
        validateShipData(a,limitations); validateShipData(d,limitations);
        for (int tick=0;tick<durationTicks;tick++) {
            resolveProjectiles(projectiles,a,d,tick,events,hitRandom);
            executeAiRows(a,tick,events,unknown); executeAiRows(d,tick,events,unknown);
            allocateEnergy(a,energyCap,tick,events,unknown); allocateEnergy(d,energyCap,tick,events,unknown);
            fireReadyWeapons(a,d,tick,events,unknown,projectiles); fireReadyWeapons(d,a,tick,events,unknown,projectiles);
            resolveProjectiles(projectiles,a,d,tick,events,hitRandom);
        }
        if (unknown[0]) limitations.add("Часть боевых механик пропущена: для них отсутствуют подтверждённые значения.");
        limitations.add("Условие победы не рассчитывается: отсутствует подтверждённая модель Hull HP и завершения боя.");
        events.add(new Event(durationTicks,"","","",EventType.BATTLE_FINISHED,"Достигнут лимит времени симуляции; победитель не определён."));
        return new Result(durationTicks,null,true,events,limitations);
    }

    private static void validateShipData(RuntimeShip ship,List<String> limitations) {
        if (ship.rooms.isEmpty()) limitations.add(ship.source.name+": макет не содержит отсеков.");
        for (RuntimeRoom room:ship.rooms.values()) {
            if (room.source.hitPoints==null) limitations.add(ship.source.name+" / "+room.source.name+": HP неизвестно; уничтожение отсека не рассчитывается.");
            if (room.requestedPower<0 && room.source.generatorOutput==null) limitations.add(ship.source.name+" / "+room.source.name+": роль/мощность неизвестна.");
            if (room.source.weapon!=null && room.source.weapon.damage==null) limitations.add(ship.source.name+" / "+room.source.name+": урон неизвестен; попадания не наносят расчётный урон.");
        }
    }

    private static void resolveProjectiles(List<PendingProjectile> projectiles,RuntimeShip a,RuntimeShip b,int tick,
                                           List<Event> events,Random random) {
        Iterator<PendingProjectile> iterator=projectiles.iterator();
        while(iterator.hasNext()) {
            PendingProjectile projectile=iterator.next(); if(projectile.impactTick>tick)continue;
            RuntimeShip defender=projectile.attackerShipId.equals(a.source.id)?b:a;
            RuntimeRoom target=defender.rooms.get(projectile.targetRoomId);
            if(target==null || target.destroyed) {
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.UNSUPPORTED_MECHANIC,"Projectile impact: target absent or already destroyed."));
            } else if(random.nextDouble()>projectile.hitChance) {
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.PROJECTILE_MISSED,"Projectile missed using the supplied hit chance."));
            } else {
                target.hp=Math.max(0.0,target.hp-projectile.damage);
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.PROJECTILE_HIT,"Projectile hit."));
                events.add(new Event(tick,projectile.attackerShipId,projectile.sourceRoomId,projectile.targetRoomId,
                        EventType.DAMAGE_APPLIED,"Damage "+projectile.damage+"; target HP "+target.hp+"."));
                if(target.hp<=0.0000001) { target.destroyed=true; events.add(new Event(tick,projectile.attackerShipId,
                        projectile.sourceRoomId,projectile.targetRoomId,EventType.ROOM_DESTROYED,"Room destroyed.")); }
            }
            iterator.remove();
        }
    }

    private static void executeAiRows(RuntimeShip ship,int tick,List<Event> events,boolean[] unknown) {
        for (RuntimeRoom room:ship.rooms.values()) {
            List<BattleShipModel.AiRow> rows=room.source.aiRows;
            if (rows.isEmpty()) continue;
            BattleShipModel.AiRow row=rows.get(room.aiPointer%rows.size());
            room.aiPointer=(room.aiPointer+1)%rows.size();
            Boolean condition=evaluateCondition(row.conditionCode,ship);
            if (condition==null) {
                unknown[0]=true; events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_UNKNOWN,
                        "AI row "+(row.order+1)+": Condition "+row.conditionCode+" требует неизвестного battle state."));
                continue;
            }
            if (!condition) {
                events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_SKIPPED,
                        "AI row "+(row.order+1)+": Condition=false."));
                continue;
            }
            String outcome=executeAction(row.actionCode,room,ship);
            if (outcome==null) {
                unknown[0]=true; events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_UNSUPPORTED,
                        "AI row "+(row.order+1)+": Action "+row.actionCode+" не поддержан или не хватает точных параметров."));
            } else events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.AI_ROW_EXECUTED,
                    "AI row "+(row.order+1)+" "+row.conditionCode+" → "+row.actionCode+": "+outcome));
        }
    }

    private static Boolean evaluateCondition(String code,RuntimeShip ship) {
        BattleShipModel.BattleFlags flags=ship.source.flags;
        switch(code) {
            case "C001": return true;
            case "C065": return ship.specialPowerAvailable==null?null:!ship.specialPowerAvailable;
            case "C066": return ship.specialPowerAvailable;
            case "C261": return flags.ownCloakActive;
            case "C262": return flags.ownCloakActive==null?null:!flags.ownCloakActive;
            case "C326": return flags.ownShieldActive==null?null:!flags.ownShieldActive;
            case "C327": return flags.ownShieldActive;
            case "C545": return flags.enemyCloakActive;
            case "C546": return flags.enemyCloakActive==null?null:!flags.enemyCloakActive;
            case "C601": return flags.enemyShieldActive==null?null:!flags.enemyShieldActive;
            case "C602": return flags.enemyShieldActive;
            default: return null;
        }
    }

    private static String executeAction(String code,RuntimeRoom room,RuntimeShip ship) {
        if ("A001".equals(code)) { room.targetRoomId=""; return "target cleared"; }
        if ("A004".equals(code) || "A006".equals(code)) return "power/special power unchanged";
        if ("A005".equals(code)) {
            if (ship.specialPowerAvailable==null || !ship.specialPowerAvailable) return null;
            ship.specialPowerAvailable=false; return "special power consumed; its effect is not modelled without ability-specific data";
        }
        if (room.source.generatorOutput!=null || room.source.maxPower<0) return null;
        int requested;
        switch(code) {
            case "A033": if(room.requestedPower<0)return null; requested=room.requestedPower+1; break;
            case "A034": if(room.requestedPower<0)return null; requested=Math.max(0,room.requestedPower-1); break;
            case "A035": requested=room.source.maxPower; break;
            case "A036": requested=0; break;
            case "A037": requested=1; break;
            case "A038": requested=2; break;
            case "A039": requested=3; break;
            case "A040": requested=4; break;
            case "A041": requested=5; break;
            case "A042": requested=6; break;
            default: return null;
        }
        int applied=Math.min(requested,room.source.maxPower);
        int previous=room.requestedPower; room.requestedPower=applied;
        if(previous>0 && applied==0 && room.source.weapon!=null) room.reload=room.source.weapon.reloadTicks;
        return "Power "+previous+" → "+applied+(requested>applied?" (clamped to exact maxPower)":"");
    }

    private static void allocateEnergy(RuntimeShip ship,int cap,int tick,List<Event> events,boolean[] unknown) {
        int generation=0; boolean incomplete=false;
        List<RuntimeRoom> consumers=new ArrayList<>();
        for (RuntimeRoom room:ship.rooms.values()) {
            room.allocated=0;
            if (room.destroyed) continue;
            if (room.source.generatorOutput!=null) generation+=room.source.generatorOutput;
            else if (room.requestedPower<0) incomplete=true;
            if (room.source.generatorOutput==null) {
                if (room.requestedPower>=0 && room.source.priority>=1 && room.source.priority<=50) consumers.add(room);
                else incomplete=true;
            }
        }
        int available=Math.min(cap,generation);
        consumers.sort(Comparator.comparingInt((RuntimeRoom r)->r.source.priority).thenComparing(r->r.source.id));
        int index=0;
        while (index<consumers.size()) {
            int end=index+1, priority=consumers.get(index).source.priority;
            while (end<consumers.size() && consumers.get(end).source.priority==priority) end++;
            int demand=0; for (int i=index;i<end;i++) demand+=consumers.get(i).requestedPower;
            if (demand>available) {
                unknown[0]=true;
                events.add(new Event(tick,ship.source.id,"","",EventType.UNSUPPORTED_MECHANIC,
                        "Не хватает энергии для группы Priority "+priority+"; порядок распределения внутри равной группы не подтверждён."));
                break;
            }
            for (int i=index;i<end;i++) { RuntimeRoom room=consumers.get(i); room.allocated=room.requestedPower; available-=room.allocated; }
            index=end;
        }
        if (incomplete) unknown[0]=true;
        for (RuntimeRoom room:consumers) {
            if (room.allocated<room.requestedPower) events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.POWER_STARVED,
                    "Запрошено "+room.requestedPower+", выделено "+room.allocated+"."));
        }
    }

    private static void fireReadyWeapons(RuntimeShip attacker,RuntimeShip defender,int tick,List<Event> events,boolean[] unknown,List<PendingProjectile> projectiles) {
        for (RuntimeRoom room:attacker.rooms.values()) {
            if (room.destroyed || room.source.weapon==null) continue;
            if (room.allocated<=0) { if (room.reload!=room.source.weapon.reloadTicks) room.reload=room.source.weapon.reloadTicks; continue; }
            if (room.cooldown>0) { room.cooldown--; continue; }
            if (room.reload>0) { room.reload--; continue; }
            String targetId=room.targetRoomId;
            RuntimeRoom target=defender.rooms.get(targetId);
            if (target==null || target.destroyed) {
                unknown[0]=true; events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.UNSUPPORTED_MECHANIC,
                        "Цель отсутствует или уничтожена; автоматический fallback target не задан."));
                room.reload=room.source.weapon.reloadTicks; room.cooldown=room.source.weapon.cooldownTicks; continue;
            }
            events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.WEAPON_FIRED,"Орудие произвело выстрел."));
            if (room.source.weapon.damage==null || room.source.weapon.travelTicks==null
                    || room.source.weapon.hitChance==null || target.hp<0) {
                unknown[0]=true; events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.UNSUPPORTED_MECHANIC,
                        "Урон не применён: нужны точные damage, projectile travel ticks, hit chance и HP цели."));
            } else {
                projectiles.add(new PendingProjectile(attacker.source.id,room.source.id,targetId,
                        tick+room.source.weapon.travelTicks,room.source.weapon.damage,room.source.weapon.hitChance));
            }
            room.reload=room.source.weapon.reloadTicks; room.cooldown=room.source.weapon.cooldownTicks;
        }
    }
}
