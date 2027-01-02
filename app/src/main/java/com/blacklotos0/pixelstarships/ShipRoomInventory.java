package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.core.ShipHullGrid;
import com.blacklotos0.pixelstarships.data.ai.RoomIdentity;
import org.json.*;
import java.util.*;

/** Per-layout storage of removed room instances, separate from the reusable catalogue. */
final class ShipRoomInventory {
    static final String KEY="room_inventory";
    final JSONArray installed, stored;
    private ShipRoomInventory(JSONArray installed,JSONArray stored){this.installed=installed;this.stored=stored;}
    static ShipRoomInventory capture(JSONArray installed,JSONArray stored)throws JSONException{
        return new ShipRoomInventory(copy(installed),copy(stored));
    }
    static ShipRoomInventory read(String encoded)throws JSONException{
        JSONObject state=new JSONObject(encoded);return capture(state.optJSONArray("rooms"),state.optJSONArray(KEY));
    }
    String encode()throws JSONException{
        return new JSONObject().put("rooms",installed).put(KEY,stored).toString();
    }
    private static JSONArray copy(JSONArray a)throws JSONException{return a==null?new JSONArray():new JSONArray(a.toString());}
    static void ensureUniqueIds(JSONArray installed,JSONArray stored)throws JSONException{
        JSONArray both=new JSONArray();
        for(JSONArray a:new JSONArray[]{installed,stored})for(int i=0;i<a.length();i++){
            JSONObject room=a.optJSONObject(i);if(room!=null)both.put(room);
        }
        RoomIdentity.ensureUniqueIds(both);
    }
    static ShipRoomInventory remove(JSONArray installed,JSONArray stored,int index)throws JSONException{
        ShipRoomInventory state=capture(installed,stored);JSONObject room=state.installed.optJSONObject(index);
        if(room==null)throw new IllegalArgumentException("Отсек отсутствует.");
        ensureUniqueIds(state.installed,state.stored);
        state.stored.put(room);state.installed.remove(index);return state;
    }
    static ShipRoomInventory place(JSONArray installed,JSONArray stored,String id,int x,int y,int hullLevel,int columns,int rows,String mask)throws JSONException{
        ShipRoomInventory state=capture(installed,stored);
        JSONObject room=null;int index=-1;
        if(!RoomIdentity.valid(id))throw new IllegalArgumentException("Экземпляр отсека неизвестен.");
        for(int i=0;i<state.stored.length();i++){
            JSONObject candidate=state.stored.optJSONObject(i);
            if(candidate!=null&&id.equals(candidate.optString("instance_id"))){
                if(room!=null)throw new IllegalArgumentException("Повтор экземпляра в инвентаре.");
                room=candidate;index=i;
            }
        }
        if(room==null||RoomIdentity.counts(state.installed).containsKey(id))throw new IllegalArgumentException("Отсек отсутствует в инвентаре или уже установлен.");
        String limit=RoomLimitPolicy.violation(state.installed,hullLevel,room.optString("name"));
        if(limit!=null)throw new IllegalArgumentException(limit);
        int w=room.optInt("width",0),h=room.optInt("height",0);
        if(w<1||h<1||x<0||y<0||(long)x+w>columns||(long)y+h>rows)
            throw new IllegalArgumentException("Отсек не помещается внутри корпуса.");
        ShipHullGrid hull=new ShipHullGrid(columns,rows,mask);
        for(int dy=0;dy<h;dy++)for(int dx=0;dx<w;dx++)if(!hull.isPlayable(x+dx,y+dy))
            throw new IllegalArgumentException("Часть отсека находится вне формы корпуса.");
        for(int i=0;i<state.installed.length();i++){
            JSONObject other=state.installed.optJSONObject(i);if(other==null)continue;
            int ox=other.optInt("x"),oy=other.optInt("y"),ow=Math.max(1,other.optInt("width")),oh=Math.max(1,other.optInt("height"));
            if(x<(long)ox+ow&&(long)x+w>ox&&y<(long)oy+oh&&(long)y+h>oy)
                throw new IllegalArgumentException("Отсеки не должны перекрываться.");
        }
        // Stored crew assignments are frozen; don't allow the same person in two installed rooms.
        JSONArray crew=room.optJSONArray(CrewRoomPlacement.KEY);
        if(crew!=null){
            Set<String> occupied=CrewRoomPlacement.occupiedElsewhere(state.installed,-1);
            for(int i=0;i<crew.length();i++){
                JSONObject m=crew.optJSONObject(i);
                if(m!=null&&occupied.contains(m.optString("instance_id")))throw new IllegalArgumentException("Член экипажа уже назначен в другой установленный отсек.");
            }
        }
        room.put("x",x).put("y",y);
        state.installed.put(room);state.stored.remove(index);
        return state;
    }
}
