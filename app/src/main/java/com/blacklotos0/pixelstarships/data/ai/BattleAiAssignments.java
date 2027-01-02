package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Battle-local assignment of one ordered script per installed room, never mutating saved scripts/layouts. */
public final class BattleAiAssignments {
    public static final String ACTIVE = "Текущий открытый AI";
    public static final String NONE = "Без AI";
    public static final class Option {
        public final String label;
        private final JSONArray rows;
        Option(String label, JSONArray rows) { this.label=label; this.rows=rows; }
        public int size(){return rows.length();}
    }
    public static final class Room {
        public final String label;
        public final List<Option> options;
        public final int defaultIndex;
        private final JSONObject placement;
        Room(String label,JSONObject placement,List<Option> options,int defaultIndex){
            this.label=label;this.placement=placement;this.options=Collections.unmodifiableList(options);this.defaultIndex=defaultIndex;
        }
    }
    public static final class Plan {
        public final JSONObject snapshot;
        public final List<Room> rooms;
        Plan(JSONObject snapshot,List<Room> rooms){this.snapshot=snapshot;this.rooms=Collections.unmodifiableList(rooms);}
        public JSONArray assemble(int[] selection)throws JSONException {
            if(selection==null||selection.length!=rooms.size())throw new IllegalArgumentException("Choose one option per room");
            JSONArray result=new JSONArray();
            for(int i=0;i<rooms.size();i++){
                Room room=rooms.get(i);
                if(selection[i]<0||selection[i]>=room.options.size())throw new IllegalArgumentException("Invalid script choice");
                JSONArray source=room.options.get(selection[i]).rows;
                for(int j=0;j<source.length();j++){
                    JSONObject row=new JSONObject(source.getJSONObject(j).toString());
                    row.put("room_layout_id",snapshot.getString("layout_id"));
                    row.put("room_instance_id",room.placement.getString("instance_id"));
                    result.put(row);
                }
            }
            return result;
        }
    }
    public static Plan prepare(JSONObject original,JSONArray active,Map<String,JSONArray> saved,boolean preferActive)throws JSONException {
        if(original==null)throw new IllegalArgumentException("Missing ship layout");
        JSONObject copy=new JSONObject(original.toString());
        JSONArray raw=original.optJSONArray("rooms"), placements=copy.optJSONArray("rooms");
        if(raw==null||raw.length()==0)throw new IllegalArgumentException("В макете нет отсеков.");
        if(raw.length()>256)throw new IllegalArgumentException("Не более 256 размещений на корабль.");
        String oldLayout=original.optString("layout_id","");
        Map<String,Integer> counts=RoomIdentity.counts(raw);
        if(!RoomIdentity.valid(oldLayout))copy.put("layout_id",RoomIdentity.newId());
        RoomIdentity.ensureUniqueIds(placements);
        Map<String,JSONArray> sources=saved==null?Collections.emptyMap():new LinkedHashMap<>(saved);
        List<Room> rooms=new ArrayList<>();
        for(int i=0;i<raw.length();i++){
            JSONObject placement=raw.optJSONObject(i);
            if(placement==null||placement.optString("name","").trim().isEmpty()||placement.optInt("level",0)<1)continue;
            List<Option> options=new ArrayList<>();
            options.add(new Option(NONE,new JSONArray()));
            JSONArray current=matching(active,placement,oldLayout,counts);
            if(current.length()>0)options.add(new Option(ACTIVE,current));
            for(Map.Entry<String,JSONArray> entry:sources.entrySet()){
                JSONArray matched=matching(entry.getValue(),placement,oldLayout,counts);
                if(matched.length()>0)options.add(new Option("Сценарий: "+entry.getKey(),matched));
            }
            String label=placement.optString("name")+" Lv"+placement.optInt("level")+" ("+placement.optInt("x")+","+placement.optInt("y")+")";
            rooms.add(new Room(label,placements.getJSONObject(i),options,preferActive&&current.length()>0?1:0));
        }
        return new Plan(copy,rooms);
    }
    private static JSONArray matching(JSONArray script,JSONObject room,String layout,Map<String,Integer> counts)throws JSONException{
        JSONArray exact=new JSONArray(),group=new JSONArray();
        if(script!=null)for(int i=0;i<script.length();i++){
            JSONObject row=script.optJSONObject(i);
            if(!RoomIdentity.matches(row,room,layout,counts))continue;
            if(row.optString("condition_code","").trim().isEmpty()||row.optString("action_code","").trim().isEmpty())continue;
            (RoomIdentity.hasBinding(row)?exact:group).put(new JSONObject(row.toString()));
        }
        // Exact individual script replaces generic group fallback; never concatenate competing scripts.
        return exact.length()>0?exact:group;
    }
    /** Nullable shield state, avoiding Java's mixed primitive/boxed ternary unboxing. */
    public static Boolean shieldState(Double hp,Double percent,Boolean explicitlyActive){
        if(hp!=null)return hp>0;
        if(percent!=null)return percent>0;
        return explicitlyActive;
    }
    private BattleAiAssignments(){}
}
