package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A local roster: a design identifies a catalogue entry, not an individual crew member. */
public final class CrewAiStore {
    public interface Backend {
        String read(String profile);
        void write(String profile, String document);
    }
    public static final int MAX_INSTANCES=100;
    private static final int MAX_DOCUMENT=2*1024*1024;
    private final Backend backend;
    public CrewAiStore(Backend backend){
        if(backend==null)throw new IllegalArgumentException("Backend required");
        this.backend=backend;
    }
    public static final class Member {
        public final String instanceId, designId, characterName, alias;
        public final Double repairStat;
        private final JSONArray rows;
        private Member(JSONObject o)throws JSONException{
            instanceId=o.getString("instance_id");
            UUID.fromString(instanceId);
            designId=checked(o.getString("design_id"),80);
            characterName=checked(o.getString("character_name"),180);
            alias=checked(o.getString("alias"),80);
            repairStat=o.has("repair_stat")?checkedRepair(o.opt("repair_stat")):null;
            rows=new JSONArray(o.getJSONArray("rows").toString());
            if(rows.length()>AiScenarioTools.MAX_IMPORT_ROWS)throw new IllegalArgumentException("Слишком много строк экипажа");
        }
        public JSONArray rows()throws JSONException{return new JSONArray(rows.toString());}
    }
    private static String checked(String v,int maximum){
        if(v==null||v.trim().isEmpty()||v.trim().length()>maximum)throw new IllegalArgumentException("Пустое или слишком длинное поле");
        return v.trim();
    }
    private static String profile(String p){return checked(p,60).toLowerCase(Locale.ROOT);}
    private JSONArray load(String p)throws JSONException{
        String raw=backend.read(profile(p));
        if(raw==null||raw.isEmpty())return new JSONArray();
        if(raw.length()>MAX_DOCUMENT)throw new IllegalArgumentException("Хранилище экипажа слишком велико");
        JSONObject root=new JSONObject(raw);
        if(root.optInt("version",-1)!=1)throw new IllegalArgumentException("Неизвестная версия хранилища экипажа");
        JSONArray rows=root.getJSONArray("members");
        if(rows.length()>MAX_INSTANCES)throw new IllegalArgumentException("Слишком много экземпляров экипажа");
        Set<String> ids=new HashSet<>(),aliases=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            Member m=new Member(rows.getJSONObject(i));
            if(!ids.add(m.instanceId)||!aliases.add(m.alias.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Повтор экземпляра или имени экипажа");
        }
        return rows;
    }
    private void save(String p,JSONArray members)throws JSONException{
        String raw=new JSONObject().put("version",1).put("members",members).toString();
        if(raw.length()>MAX_DOCUMENT)throw new IllegalArgumentException("Хранилище экипажа слишком велико");
        backend.write(profile(p),raw);
    }
    private static int locate(JSONArray members,String id)throws JSONException{
        for(int i=0;i<members.length();i++)if(id.equals(members.getJSONObject(i).getString("instance_id")))return i;
        throw new IllegalArgumentException("Экземпляр экипажа не найден");
    }
    private static void checkAlias(JSONArray members,String alias,String excluded)throws JSONException{
        for(int i=0;i<members.length();i++){
            JSONObject member=members.getJSONObject(i);
            if(!member.getString("instance_id").equals(excluded)&&member.getString("alias").equalsIgnoreCase(alias))
                throw new IllegalArgumentException("Имя экземпляра уже занято");
        }
    }
    public synchronized List<Member> list(String profile)throws JSONException{
        JSONArray rows=load(profile);List<Member> out=new ArrayList<>();
        for(int i=0;i<rows.length();i++)out.add(new Member(rows.getJSONObject(i)));
        return Collections.unmodifiableList(out);
    }
    public synchronized Member create(String profile,String designId,String name,String alias)throws JSONException{
        JSONArray members=load(profile);
        if(members.length()>=MAX_INSTANCES)throw new IllegalArgumentException("Лимит локальных экземпляров: "+MAX_INSTANCES);
        String cleanAlias=checked(alias,80);checkAlias(members,cleanAlias,"");
        JSONObject row=new JSONObject().put("instance_id",UUID.randomUUID().toString())
                .put("design_id",checked(designId,80)).put("character_name",checked(name,180))
                .put("alias",cleanAlias).put("rows",new JSONArray());
        members.put(row);Member result=new Member(row);save(profile,members);return result;
    }
    private static Double checkedRepair(Object value){
        if(!(value instanceof Number))throw new IllegalArgumentException("Repair должен быть числом.");
        double stat=((Number)value).doubleValue();
        if(!Double.isFinite(stat)||stat<0||stat>100000)throw new IllegalArgumentException("Недопустимое значение Repair.");
        return stat;
    }
    public synchronized void setRepairStat(String profile,String id,Double value)throws JSONException{
        JSONArray members=load(profile);JSONObject row=members.getJSONObject(locate(members,id));
        if(value==null)row.remove("repair_stat");else row.put("repair_stat",checkedRepair(value));
        save(profile,members);
    }
    public synchronized void rename(String profile,String id,String alias)throws JSONException{
        JSONArray members=load(profile);int i=locate(members,id);String clean=checked(alias,80);
        checkAlias(members,clean,id);members.getJSONObject(i).put("alias",clean);save(profile,members);
    }
    public synchronized void replaceRows(String profile,String id,JSONArray source,Map<String,JSONObject> conditions,
                                         Map<String,JSONObject> actions,Set<String> researched)throws JSONException{
        if(source==null)throw new IllegalArgumentException("Строки отсутствуют");
        JSONArray normalized=source.length()==0?new JSONArray():
                AiScenarioTools.prepareImport(source.toString(),conditions,actions,researched);
        for(int i=0;i<normalized.length();i++){
            JSONObject row=normalized.getJSONObject(i);
            row.remove("room_name");row.remove("room_level");row.remove("room_instance_id");row.remove("room_layout_id");
        }
        JSONArray members=load(profile);members.getJSONObject(locate(members,id)).put("rows",normalized);save(profile,members);
    }
    public synchronized void remove(String profile,String id)throws JSONException{
        JSONArray members=load(profile);members.remove(locate(members,id));save(profile,members);
    }
}
