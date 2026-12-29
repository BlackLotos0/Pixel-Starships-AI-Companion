package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable, typed ship snapshot consumed by the deterministic battle engine. Null stats mean unknown. */
public final class BattleShipModel {
    public final String id, name;
    public final List<Room> rooms;

    public BattleShipModel(String id, String name, List<Room> rooms) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("Ship id is required");
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Ship name is required");
        this.id=id.trim(); this.name=name.trim();
        this.rooms=Collections.unmodifiableList(new ArrayList<>(rooms == null ? Collections.<Room>emptyList() : rooms));
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for (Room room:this.rooms) {
            if (room==null) throw new IllegalArgumentException("Ship room cannot be null");
            if (!ids.add(room.id)) throw new IllegalArgumentException("Duplicate room instance id: "+room.id);
        }
    }

    public static final class Room {
        public final String id, name, type, targetRoomId;
        public final int level, x, y, width, height, requestedPower, priority;
        public final Integer generatorOutput, hitPoints;
        public final Weapon weapon;
        public Room(String id,String name,String type,int level,int x,int y,int width,int height,
                    int requestedPower,int priority,Integer generatorOutput,Integer hitPoints,
                    String targetRoomId,Weapon weapon) {
            if (id==null || id.trim().isEmpty()) throw new IllegalArgumentException("Room id is required");
            if (name==null || name.trim().isEmpty()) throw new IllegalArgumentException("Room name is required");
            if (level<0 || x<0 || y<0 || width<0 || height<0 || requestedPower < -1) throw new IllegalArgumentException("Invalid room geometry or power");
            if (generatorOutput!=null && generatorOutput<0) throw new IllegalArgumentException("Generator output cannot be negative");
            if (hitPoints!=null && hitPoints<=0) throw new IllegalArgumentException("Room HP must be positive");
            this.id=id.trim(); this.name=name.trim(); this.type=type==null?"":type.trim(); this.level=level;
            this.x=x; this.y=y; this.width=width; this.height=height; this.requestedPower=requestedPower;
            this.priority=priority; this.generatorOutput=generatorOutput; this.hitPoints=hitPoints;
            this.targetRoomId=targetRoomId==null?"":targetRoomId.trim(); this.weapon=weapon;
        }
    }

    public static final class Weapon {
        public final int reloadTicks, cooldownTicks;
        public final Double damage;
        public final String damageType;
        public Weapon(int reloadTicks,int cooldownTicks,Double damage,String damageType) {
            if (reloadTicks<=0 || cooldownTicks<0) throw new IllegalArgumentException("Invalid weapon timers");
            if (damage!=null && damage<0) throw new IllegalArgumentException("Damage cannot be negative");
            this.reloadTicks=reloadTicks; this.cooldownTicks=cooldownTicks; this.damage=damage;
            this.damageType=damageType==null?"":damageType.trim();
        }
    }
}
