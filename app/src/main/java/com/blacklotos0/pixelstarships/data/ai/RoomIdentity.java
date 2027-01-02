package com.blacklotos0.pixelstarships.data.ai;
import org.json.*;
import java.util.*;

/** Stable local layout/room UUIDs. Existing ambiguous IDs are never silently inherited. */
public final class RoomIdentity {
    public static String newId(){return UUID.randomUUID().toString();}
    public static boolean valid(String value){
        if(value==null||value.isEmpty())return false;
        try{return UUID.fromString(value).toString().equals(value);}catch(IllegalArgumentException invalid){return false;}
    }
    public static Map<String,Integer> counts(JSONArray rooms){
        Map<String,Integer> counts=new HashMap<>();
        if(rooms!=null)for(int i=0;i<rooms.length();i++){
            JSONObject r=rooms.optJSONObject(i);if(r==null)continue;String id=r.optString("instance_id","");
            if(valid(id))counts.put(id,counts.getOrDefault(id,0)+1);
        }
        return counts;
    }
    public static void ensureUniqueIds(JSONArray rooms)throws JSONException{
        Map<String,Integer> counts=counts(rooms);
        if(rooms!=null)for(int i=0;i<rooms.length();i++){
            JSONObject r=rooms.optJSONObject(i);if(r==null)continue;
            String id=r.optString("instance_id","");
            if(!valid(id)||counts.getOrDefault(id,0)!=1)r.put("instance_id",newId());
        }
    }
    public static boolean hasBinding(JSONObject row){return row!=null&&(!row.optString("room_layout_id","").isEmpty()||!row.optString("room_instance_id","").isEmpty());}
    public static boolean validBinding(JSONObject row){return row!=null&&valid(row.optString("room_layout_id",""))&&valid(row.optString("room_instance_id",""));}
    public static String bindingKey(JSONObject row){return row.optString("room_layout_id","")+"|"+row.optString("room_instance_id","");}
    /** Only exact installed layout+instance+name+level; legacy explicit group rows remain group-scoped. */
    public static boolean matches(JSONObject row,JSONObject room,String layoutId,Map<String,Integer> counts){
        if(row==null||room==null||row.optString("room_name","").trim().isEmpty())return false;
        if(!row.optString("room_name","").trim().equalsIgnoreCase(room.optString("name","").trim())
                ||row.optInt("room_level",0)<1||row.optInt("room_level",0)!=room.optInt("level",0))return false;
        if(!hasBinding(row))return true;
        String id=room.optString("instance_id","");
        return validBinding(row)&&valid(layoutId)&&layoutId.equals(row.optString("room_layout_id"))&&id.equals(row.optString("room_instance_id"))&&counts.getOrDefault(id,0)==1;
    }
    private RoomIdentity(){}
}
