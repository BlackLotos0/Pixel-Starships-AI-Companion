package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.data.ai.CrewAiStore;
import org.json.*;
import java.util.*;

/** Immutable starting crew observations stored with a ship snapshot, never inferred from catalogue base stats. */
final class CrewRoomPlacement {
    static final String KEY="initial_crew";
    static JSONObject snapshot(CrewAiStore.Member m)throws JSONException{
        JSONObject value=new JSONObject().put("instance_id",m.instanceId).put("alias",m.alias);
        if(m.repairStat!=null)value.put("repair_stat",m.repairStat);
        return value;
    }
    private static String id(JSONObject member){
        if(member==null)throw new IllegalArgumentException("Некорректная запись экипажа.");
        String id=member.optString("instance_id","");
        if(!UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException("Некорректный идентификатор экипажа.");
        return id;
    }
    static Map<String,Integer> counts(JSONArray placements){
        Map<String,Integer> result=new HashMap<>();
        for(int i=0;i<placements.length();i++){
            JSONObject room=placements.optJSONObject(i);if(room==null)continue;JSONArray crew=room.optJSONArray(KEY);
            if(crew==null)continue;
            for(int j=0;j<crew.length();j++)try{result.merge(id(crew.optJSONObject(j)),1,Integer::sum);}catch(IllegalArgumentException ignored){}
        }
        return result;
    }
    static Set<String> occupiedElsewhere(JSONArray placements,int skip){
        Set<String> result=new HashSet<>();
        for(int i=0;i<placements.length();i++){
            if(i==skip)continue;JSONObject room=placements.optJSONObject(i);if(room==null)continue;
            JSONArray crew=room.optJSONArray(KEY);if(crew==null)continue;
            for(int j=0;j<crew.length();j++)try{result.add(id(crew.optJSONObject(j)));}catch(IllegalArgumentException ignored){}
        }
        return result;
    }
    static double[] stats(JSONObject room,Map<String,Integer> counts){
        if(!room.has(KEY))return null;
        JSONArray crew=room.optJSONArray(KEY);
        if(crew==null||crew.length()>CrewAiStore.MAX_INSTANCES)throw new IllegalArgumentException("Некорректное назначение экипажа.");
        double[] stats=new double[crew.length()];
        for(int i=0;i<crew.length();i++){
            JSONObject m=crew.optJSONObject(i);String id=id(m);
            if(counts.getOrDefault(id,0)!=1)throw new IllegalArgumentException("Один член экипажа назначен в несколько мест.");
            Object raw=m.opt("repair_stat");
            if(!(raw instanceof Number))throw new IllegalArgumentException("Repair назначенного члена экипажа неизвестен.");
            double value=((Number)raw).doubleValue();
            if(!Double.isFinite(value)||value<0||value>100000)throw new IllegalArgumentException("Некорректный Repair.");
            stats[i]=value;
        }
        return stats;
    }
}
