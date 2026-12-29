package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Deterministic two-ship tick engine. It never invents missing weapon, HP or energy values. */
public final class ShipBattleEngine {
    public static final int TICKS_PER_SECOND=40;
    public enum EventType { ENERGY_ALLOCATED, POWER_STARVED, WEAPON_READY, WEAPON_FIRED, DAMAGE_APPLIED, ROOM_DESTROYED, UNSUPPORTED_MECHANIC, BATTLE_FINISHED }
    public static final class Event {
        public final int tick; public final String shipId,roomId,targetRoomId,message; public final EventType type;
        Event(int tick,String shipId,String roomId,String targetRoomId,EventType type,String message) {
            this.tick=tick; this.shipId=shipId; this.roomId=roomId; this.targetRoomId=targetRoomId; this.type=type; this.message=message;
        }
    }
    public static final class Result {
        public final int ticksRun; public final String winnerShipId; public final boolean draw;
        public final List<Event> events; public final List<String> limitations;
        Result(int ticks,String winner,boolean draw,List<Event> events,List<String> limitations) {
            this.ticksRun=ticks; this.winnerShipId=winner; this.draw=draw;
            this.events=Collections.unmodifiableList(new ArrayList<>(events));
            this.limitations=Collections.unmodifiableList(new ArrayList<>(limitations));
        }
    }
    private static final class RuntimeRoom {
        final BattleShipModel.Room source; double hp; int allocated,reload,cooldown; boolean destroyed;
        RuntimeRoom(BattleShipModel.Room room) { source=room; hp=room.hitPoints==null?-1.0:room.hitPoints.doubleValue(); reload=room.weapon==null?0:room.weapon.reloadTicks; cooldown=0; }
    }
    private static final class RuntimeShip {
        final BattleShipModel source; final Map<String,RuntimeRoom> rooms=new LinkedHashMap<>();
        RuntimeShip(BattleShipModel ship) { source=ship; for (BattleShipModel.Room room:ship.rooms) rooms.put(room.id,new RuntimeRoom(room)); }
    }

    public Result simulate(BattleShipModel attacker,BattleShipModel defender,int durationTicks,int energyCap) {
        if (attacker==null || defender==null) throw new IllegalArgumentException("Both ship snapshots are required");
        if (attacker.id.equals(defender.id)) throw new IllegalArgumentException("Attacker and defender must be different ships");
        if (durationTicks<1 || durationTicks>40*60*30) throw new IllegalArgumentException("Battle duration must be between 1 tick and 30 minutes");
        if (energyCap<1) throw new IllegalArgumentException("Energy cap must be positive");
        RuntimeShip a=new RuntimeShip(attacker), d=new RuntimeShip(defender);
        List<Event> events=new ArrayList<>(); List<String> limitations=new ArrayList<>();
        boolean[] unknown={false};
        validateShipData(a,limitations); validateShipData(d,limitations);
        for (int tick=0;tick<durationTicks;tick++) {
            allocateEnergy(a,energyCap,tick,events,unknown); allocateEnergy(d,energyCap,tick,events,unknown);
            fireReadyWeapons(a,d,tick,events,unknown); fireReadyWeapons(d,a,tick,events,unknown);
            boolean aDead=allCombatRoomsDestroyed(a), dDead=allCombatRoomsDestroyed(d);
            if (aDead || dDead) {
                String winner=aDead?(dDead?null:d.source.id):a.source.id;
                events.add(new Event(tick,"","","",EventType.BATTLE_FINISHED,winner==null?"Оба корабля потеряли все комнаты с подтверждёнными HP.":"Победитель: "+winner));
                return new Result(tick+1,winner,winner==null,events,limitations);
            }
        }
        if (unknown[0]) limitations.add("Часть боевых механик пропущена: для них отсутствуют подтверждённые значения.");
        return new Result(durationTicks,null,true,events,limitations);
    }

    private static void validateShipData(RuntimeShip ship,List<String> limitations) {
        if (ship.rooms.isEmpty()) limitations.add(ship.source.name+": макет не содержит отсеков.");
        for (RuntimeRoom room:ship.rooms.values()) {
            if (room.source.hitPoints==null) limitations.add(ship.source.name+" / "+room.source.name+": HP неизвестно; уничтожение отсека не рассчитывается.");
            if (room.source.requestedPower<0 && room.source.generatorOutput==null) limitations.add(ship.source.name+" / "+room.source.name+": роль/мощность неизвестна.");
            if (room.source.weapon!=null && room.source.weapon.damage==null) limitations.add(ship.source.name+" / "+room.source.name+": урон неизвестен; попадания не наносят расчётный урон.");
        }
    }

    private static void allocateEnergy(RuntimeShip ship,int cap,int tick,List<Event> events,boolean[] unknown) {
        int generation=0; boolean incomplete=false;
        List<RuntimeRoom> consumers=new ArrayList<>();
        for (RuntimeRoom room:ship.rooms.values()) {
            room.allocated=0;
            if (room.destroyed) continue;
            if (room.source.generatorOutput!=null) generation+=room.source.generatorOutput;
            else if (room.source.requestedPower<0) incomplete=true;
            if (room.source.generatorOutput==null && room.source.requestedPower>=0) consumers.add(room);
        }
        int available=Math.min(cap,generation);
        consumers.sort(Comparator.comparingInt((RuntimeRoom r)->r.source.priority).thenComparing(r->r.source.id));
        int index=0;
        while (index<consumers.size()) {
            int end=index+1, priority=consumers.get(index).source.priority;
            while (end<consumers.size() && consumers.get(end).source.priority==priority) end++;
            int demand=0; for (int i=index;i<end;i++) demand+=consumers.get(i).source.requestedPower;
            if (demand>available) {
                unknown[0]=true;
                events.add(new Event(tick,ship.source.id,"","",EventType.UNSUPPORTED_MECHANIC,
                        "Не хватает энергии для группы Priority "+priority+"; порядок распределения внутри равной группы не подтверждён."));
                break;
            }
            for (int i=index;i<end;i++) { RuntimeRoom room=consumers.get(i); room.allocated=room.source.requestedPower; available-=room.allocated; }
            index=end;
        }
        if (incomplete) unknown[0]=true;
        for (RuntimeRoom room:consumers) {
            if (room.allocated<room.source.requestedPower) events.add(new Event(tick,ship.source.id,room.source.id,"",EventType.POWER_STARVED,
                    "Запрошено "+room.source.requestedPower+", выделено "+room.allocated+"."));
        }
    }

    private static void fireReadyWeapons(RuntimeShip attacker,RuntimeShip defender,int tick,List<Event> events,boolean[] unknown) {
        for (RuntimeRoom room:attacker.rooms.values()) {
            if (room.destroyed || room.source.weapon==null) continue;
            if (room.allocated<=0) { if (room.reload!=room.source.weapon.reloadTicks) room.reload=room.source.weapon.reloadTicks; continue; }
            if (room.cooldown>0) { room.cooldown--; continue; }
            if (room.reload>0) { room.reload--; continue; }
            String targetId=room.source.targetRoomId;
            RuntimeRoom target=defender.rooms.get(targetId);
            if (target==null || target.destroyed) {
                unknown[0]=true; events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.UNSUPPORTED_MECHANIC,
                        "Цель отсутствует или уничтожена; автоматический fallback target не задан."));
                room.reload=room.source.weapon.reloadTicks; room.cooldown=room.source.weapon.cooldownTicks; continue;
            }
            events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.WEAPON_FIRED,"Орудие произвело выстрел."));
            if (room.source.weapon.damage==null || target.hp<0) {
                unknown[0]=true; events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.UNSUPPORTED_MECHANIC,
                        "Попадание не рассчитано: отсутствует точный урон или HP цели."));
            } else {
                target.hp=Math.max(0.0,target.hp-room.source.weapon.damage.doubleValue());
                events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.DAMAGE_APPLIED,
                        "Нанесено "+room.source.weapon.damage+"; HP цели осталось "+target.hp+"."));
                if (target.hp<=0.0000001) { target.destroyed=true; events.add(new Event(tick,attacker.source.id,room.source.id,targetId,EventType.ROOM_DESTROYED,"Отсек уничтожен.")); }
            }
            room.reload=room.source.weapon.reloadTicks; room.cooldown=room.source.weapon.cooldownTicks;
        }
    }
    private static boolean allCombatRoomsDestroyed(RuntimeShip ship) {
        boolean hasCombatRoom=false;
        for (RuntimeRoom room:ship.rooms.values()) if (room.source.weapon!=null || room.source.hitPoints!=null) {
            hasCombatRoom=true; if (!room.destroyed) return false;
        }
        return hasCombatRoom;
    }
}
