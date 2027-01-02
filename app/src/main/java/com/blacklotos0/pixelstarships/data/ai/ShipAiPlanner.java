package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.*;

/** Ship snapshot context + strictly scoped candidate generator. No inferred game compatibility. */
public final class ShipAiPlanner {
    public enum Purpose { POWER, SHIELDS, TARGET, SPECIAL }
    public static final class RoomGroup {
        public final String name,type,energyRole,source,layoutId,instanceId;
        public final int level,instances,x,y;
        public final Integer maxPower;
        private RoomGroup(String name,String type,int level,int instances,Energy energy){
            this(name,type,level,instances,energy,"","",-1,-1);
        }
        private RoomGroup(String name,String type,int level,int instances,Energy energy,String layoutId,String instanceId,int x,int y){
            this.name=name;this.type=type;this.level=level;this.instances=instances;this.layoutId=layoutId;this.instanceId=instanceId;this.x=x;this.y=y;
            this.maxPower=energy==null?null:energy.power;this.energyRole=energy==null?"":energy.role;
            this.source=energy==null?"":energy.source;
        }
        public String label(){return name+" Lv"+level+" • "+(type.isEmpty()?"тип неизвестен":type)+
                (instanceId.isEmpty()?" ×"+instances:" • клетка "+x+","+y)+
                (maxPower==null?" • энергия ?":" • "+("generator".equals(energyRole)?"генерация ":"макс. потребление ")+maxPower);}
    }
    public static final class Context {
        public final List<RoomGroup> rooms,individualRooms;
        public final int knownGeneration,knownDemand,unknownEnergy,unknownContext;
        private Context(List<RoomGroup> rooms,List<RoomGroup> individualRooms,int g,int d,int unknown,int unknownContext){
            this.rooms=Collections.unmodifiableList(rooms);this.individualRooms=Collections.unmodifiableList(individualRooms);knownGeneration=g;knownDemand=d;unknownEnergy=unknown;this.unknownContext=unknownContext;
        }
        public String budget(){return "Известная генерация: "+knownGeneration+" • макс. потребление: "+knownDemand+
            " • отсеки без точных данных: "+unknownEnergy+". "+(unknownEnergy>0?
                "Это частичный баланс, не фактическое распределение.":"Баланс максимальных значений, не фактическое распределение.")+
            (unknownContext>0?" Без точного имени/уровня: "+unknownContext+".":"");}
    }
    private static final class Energy {
        final int power;final String role,source;
        Energy(int power,String role,String source){this.power=power;this.role=role;this.source=source;}
    }
    private static String key(String name,int level){return name.trim().toLowerCase(Locale.ROOT)+"|"+level;}
    /** Only exact room names and levels; conflicting source records become unknown. */
    public static Context inspect(JSONObject ship,JSONObject energySnapshot){
        Map<String,Energy> indexed=new HashMap<>();Set<String> conflicted=new HashSet<>();
        JSONArray records=energySnapshot==null?null:energySnapshot.optJSONArray("records");
        if(records!=null)for(int i=0;i<records.length();i++){
            JSONObject r=records.optJSONObject(i);if(r==null)continue;
            String name=r.optString("name","").trim(),role=r.optString("role","");int power=r.optInt("power",-1);
            JSONArray levels=r.optJSONArray("levels");
            if(name.isEmpty()||power<0||power>1000||levels==null||(!"generator".equals(role)&&!"consumer".equals(role)))continue;
            for(int j=0;j<levels.length();j++){
                int level=levels.optInt(j,0);if(level<1)continue;
                String k=key(name,level);Energy e=new Energy(power,role,r.optString("source",""));
                Energy old=indexed.putIfAbsent(k,e);
                if(old!=null&&(old.power!=e.power||!old.role.equals(e.role)))conflicted.add(k);
            }
        }
        JSONArray placed=ship==null?null:ship.optJSONArray("rooms");
        Map<String,RoomGroup> byGroup=new LinkedHashMap<>();List<RoomGroup> individual=new ArrayList<>();
        String layout=ship==null?"":ship.optString("layout_id","");Map<String,Integer> counts=RoomIdentity.counts(placed);
        int g=0,d=0,u=0,invalid=0;
        if(placed!=null)for(int i=0;i<placed.length();i++){
            JSONObject r=placed.optJSONObject(i);
            String name=r==null?"":r.optString("name","").trim();int level=r==null?0:r.optInt("level",0);
            if(name.isEmpty()||level<1){u++;invalid++;continue;}
            String k=key(name,level);Energy e=conflicted.contains(k)?null:indexed.get(k);
            if(e==null)u++;else if("generator".equals(e.role))g+=e.power;else d+=e.power;
            RoomGroup old=byGroup.get(k);
            String type=r.optString("type","").trim();
            if(old!=null&&!old.type.equals(type))type="";
            byGroup.put(k,new RoomGroup(old==null?name:old.name,type,level,old==null?1:old.instances+1,e));
            String instance=r.optString("instance_id","");
            if(RoomIdentity.valid(layout)&&RoomIdentity.valid(instance)&&counts.getOrDefault(instance,0)==1)
                individual.add(new RoomGroup(name,r.optString("type",""),level,1,e,layout,instance,r.optInt("x",-1),r.optInt("y",-1)));
        }
        return new Context(new ArrayList<>(byGroup.values()),individual,g,d,u,invalid);
    }
    private static final String[][] POWER_CONDITIONS={
        {"C001","None"},{"C326","Your Ship has no Active Shields"},{"C327","Your Ship has Active Shields"},
        {"C601","Enemy Ship no Active Shields"},{"C602","Enemy Ship has Shields"}};
    private static final String[][] SHIELD_CONDITIONS={
        {"C001","None"},{"C326","Your Ship has no Active Shields"},{"C327","Your Ship has Active Shields"}};
    private static final String[][] TARGET_CONDITIONS={
        {"C001","None"},{"C104","Target Room Destroyed"},{"C105","Target Room HP > 0%"},
        {"C108","Target Room HP <= 50%"},{"C109","Target Room HP > 50%"},
        {"C601","Enemy Ship no Active Shields"},{"C602","Enemy Ship has Shields"}};
    private static final String[][] SPECIAL_CONDITIONS={
        {"C001","None"},{"C065","Special Power Not Available"},{"C066","Special Power Available"}};
    /** Proposed commands are only catalogue candidates for explicit what-if evaluation. */
    public static JSONArray propose(RoomGroup room,Purpose purpose, Map<String,JSONObject> conditions,
                                     Map<String,JSONObject> actions,Set<String> researched)throws JSONException{
        if(room==null||purpose==null)throw new IllegalArgumentException("Room and purpose required");
        String[][] conditionSet=purpose==Purpose.TARGET?TARGET_CONDITIONS:purpose==Purpose.SPECIAL?SPECIAL_CONDITIONS:purpose==Purpose.SHIELDS?SHIELD_CONDITIONS:POWER_CONDITIONS;
        List<String[]> actionSet=new ArrayList<>();
        switch(purpose){
            case POWER:case SHIELDS:
                // A generator or known zero-demand room doesn't receive fictional power levels.
                if("generator".equals(room.energyRole)||(room.maxPower!=null&&room.maxPower==0))return new JSONArray();
                actionSet.add(new String[]{"A004","Keep Current Power"});
                actionSet.add(new String[]{"A035","Set Maximum Power"});
                actionSet.add(new String[]{"A036","Set Zero Power"});
                if(room.maxPower!=null&&"consumer".equals(room.energyRole))
                    for(int p=1;p<=Math.min(6,room.maxPower);p++)actionSet.add(new String[]{String.format(Locale.ROOT,"A%03d",36+p),"Set Power To "+p});
                break;
            case TARGET:
                for(String[] a:new String[][]{{"A001","Set No Target"},{"A002","Continue Current Job"},{"A008","Target Condition Room"},
                        {"A093","Target Enemy Shield Room"}})actionSet.add(a);
                break;
            case SPECIAL:
                actionSet.add(new String[]{"A005","Use Special Power"});actionSet.add(new String[]{"A006","Do Not Use Special Power"});break;
        }
        JSONArray raw=new JSONArray();
        combinations:for(String[] c:conditionSet)for(String[] a:actionSet){
            JSONObject row=new JSONObject().put("condition_code",c[0]).put("condition_name",c[1])
                .put("action_code",a[0]).put("action_name",a[1]).put("room_name",room.name).put("room_level",room.level);
            if(!room.instanceId.isEmpty())row.put("room_layout_id",room.layoutId).put("room_instance_id",room.instanceId);
            raw.put(row);
            if(raw.length()>=AiScenarioTools.MAX_IMPORT_ROWS)break combinations;
        }
        // Current lists are <50, but enforce limit even if future role tables expand.
        if(raw.length()>AiScenarioTools.MAX_IMPORT_ROWS)throw new IllegalStateException("Candidate table too large");
        AiScenarioTools.OptimizerPool checked=AiScenarioTools.buildOptimizerPool(raw,conditions,actions,researched,false);
        JSONArray result=new JSONArray();for(JSONObject row:checked.rows)result.put(row);
        return result;
    }
    private ShipAiPlanner(){}
}
