package com.blacklotos0.pixelstarships.data.ai;
import com.blacklotos0.pixelstarships.core.CrossRoomAiAudit;
import com.blacklotos0.pixelstarships.core.AiSchedulePreview;
import org.json.*;
import java.util.*;

/** Compare combinations of already offered scripts by explicit shared energy hypothesis. */
public final class ShipAiCoordination {
    public static final int MAX_VARIANTS=100, MAX_SOURCES=12, MAX_TICKS=100, MAX_ROOM_GROUPS=64;
    private static final class Alternative {
        final String label;final List<CrossRoomAiAudit.Row> rows;
        Alternative(String label,List<CrossRoomAiAudit.Row> rows){this.label=label;this.rows=rows;}
    }
    public static final class Variant {
        public final List<String> assignments;
        public final long peak,capacity;
        public final int over,partial,unknown,unresolved,special,focus;
        Variant(List<String> assignments,CrossRoomAiAudit.Result audit){
            this.assignments=Collections.unmodifiableList(assignments);peak=audit.maxKnownRequest;capacity=audit.knownGeneration;
            over=audit.overCapacityTicks;partial=audit.partialPressureTicks;unknown=audit.unknownTicks;unresolved=audit.unresolvedRequestTicks;
            special=audit.simultaneousSpecialTicks;focus=audit.targetFocusTicks;
        }
    }
    public static final class Report {
        public final List<Variant> top;public final List<String> warnings;public final int evaluated;public final boolean truncated;
        Report(List<Variant> top,List<String> warnings,int evaluated,boolean truncated){
            this.top=Collections.unmodifiableList(top);this.warnings=Collections.unmodifiableList(warnings);this.evaluated=evaluated;this.truncated=truncated;
        }
    }
    private static final Comparator<Variant> ORDER=Comparator
        .comparingInt((Variant v)->v.over+v.partial+v.unknown).thenComparingInt(v->v.over)
        .thenComparingInt(v->v.partial).thenComparingInt(v->v.unresolved).thenComparingLong(v->v.peak);
    public static Report compare(JSONObject ship,JSONObject energy,Map<String,JSONArray> sources,Map<String,JSONObject> conditions,
                                 Map<String,JSONObject> actions,Set<String> researched,CrossRoomAiAudit.Phase phase,boolean assumeValidity)throws JSONException{
        if(sources==null||sources.isEmpty()||sources.size()>MAX_SOURCES||phase.ticks>MAX_TICKS)throw new IllegalArgumentException("1–12 сценариев, 1–100 тиков");
        ShipAiPlanner.Context context=ShipAiPlanner.inspect(ship,energy);
        if(context.rooms.isEmpty()||context.rooms.size()>MAX_ROOM_GROUPS)throw new IllegalArgumentException("1–64 известных групп отсеков");
        Map<String,List<Alternative>> choices=new LinkedHashMap<>();List<String> warnings=new ArrayList<>();
        for(ShipAiPlanner.RoomGroup group:context.rooms)choices.put(CrossRoomAiAudit.key(group.name,group.level),new ArrayList<>());
        for(Map.Entry<String,JSONArray> source:sources.entrySet()){
            JSONArray raw=source.getValue();if(raw==null||raw.length()==0)continue;
            JSONArray verified;
            try{verified=AiScenarioTools.prepareImport(raw.toString(),conditions,actions,researched);}
            catch(Exception invalid){warnings.add(source.getKey()+": сценарий не прошёл проверку каталога/исследований.");continue;}
            Map<String,List<CrossRoomAiAudit.Row>> grouped=new LinkedHashMap<>();boolean unbound=false;
            for(int i=0;i<raw.length();i++){
                JSONObject original=raw.getJSONObject(i),row=verified.getJSONObject(i);
                String name=original.optString("room_name","");int level=original.optInt("room_level",0);
                String key;
                try{key=CrossRoomAiAudit.key(name,level);}catch(IllegalArgumentException missing){unbound=true;continue;}
                if(!choices.containsKey(key)){unbound=true;continue;}
                grouped.computeIfAbsent(key,k->new ArrayList<>()).add(new CrossRoomAiAudit.Row(
                    row.getString("condition_code"),row.getString("condition_name"),row.getString("action_code"),row.getString("action_name"),
                    assumeValidity?AiSchedulePreview.Validity.VALID:AiSchedulePreview.Validity.UNKNOWN));
            }
            if(unbound){warnings.add(source.getKey()+": есть строки без точной привязки к установленному отсеку.");continue;}
            for(Map.Entry<String,List<CrossRoomAiAudit.Row>> binding:grouped.entrySet()){
                Set<String> unique=new HashSet<>();int power=0;
                for(CrossRoomAiAudit.Row row:binding.getValue()){
                    if(!unique.add(row.conditionCode+"|"+row.actionCode))warnings.add(source.getKey()+": повтор пары в "+binding.getKey());
                    if(row.actionCode.matches("A03[3-9]|A04[0-2]"))power++;
                }
                if(power>1)warnings.add(source.getKey()+": несколько команд изменения мощности в "+binding.getKey()+"; проверьте циклы и сбросы.");
                choices.get(binding.getKey()).add(new Alternative(source.getKey(),binding.getValue()));
            }
        }
        boolean any=false;
        for(List<Alternative> group:choices.values())if(!group.isEmpty())any=true;
        if(!any)throw new IllegalArgumentException("Ни один сценарий не привязан к отсеку текущего корабля");
        for(List<Alternative> group:choices.values())if(group.isEmpty())group.add(new Alternative("нет настроенного ИИ",Collections.emptyList()));
        List<List<Alternative>> lists=new ArrayList<>(choices.values());int[] indexes=new int[lists.size()];
        List<Variant> top=new ArrayList<>();int count=0;boolean more=true;
        while(more&&count<MAX_VARIANTS){
            if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
            List<CrossRoomAiAudit.RoomGroup> rooms=new ArrayList<>();List<String> labels=new ArrayList<>();
            for(int i=0;i<context.rooms.size();i++){
                ShipAiPlanner.RoomGroup g=context.rooms.get(i);Alternative alt=lists.get(i).get(indexes[i]);
                CrossRoomAiAudit.Role role="generator".equals(g.energyRole)?CrossRoomAiAudit.Role.GENERATOR:
                    "consumer".equals(g.energyRole)?CrossRoomAiAudit.Role.CONSUMER:CrossRoomAiAudit.Role.UNKNOWN;
                Integer initial=role==CrossRoomAiAudit.Role.CONSUMER?initialPower(ship,g):null;
                rooms.add(new CrossRoomAiAudit.RoomGroup(g.name,g.level,g.instances,role,g.maxPower,initial,alt.rows));
                if(!alt.rows.isEmpty())labels.add(g.label()+" ← "+alt.label);
            }
            if(context.unknownContext>0)rooms.add(new CrossRoomAiAudit.RoomGroup("Неидентифицированные размещения [UNKNOWN]",1,
                    context.unknownContext,CrossRoomAiAudit.Role.UNKNOWN,null,null,Collections.emptyList()));
            CrossRoomAiAudit.Result audit=CrossRoomAiAudit.audit(rooms,Collections.singletonList(phase));
            if(count==0)warnings.addAll(audit.warnings);
            top.add(new Variant(labels,audit));top.sort(ORDER);if(top.size()>5)top.remove(top.size()-1);count++;
            int p=indexes.length-1;for(;p>=0;p--){indexes[p]++;if(indexes[p]<lists.get(p).size())break;indexes[p]=0;}
            more=p>=0;
        }
        if(warnings.size()>80){
            int omitted=warnings.size()-80;warnings=new ArrayList<>(warnings.subList(0,80));warnings.add("Дополнительных замечаний: "+omitted);
        }
        return new Report(top,warnings,count,more);
    }
    private static Integer initialPower(JSONObject ship,ShipAiPlanner.RoomGroup group){
        JSONArray placements=ship.optJSONArray("rooms");Integer value=null;int matched=0;
        if(placements==null)return null;
        for(int i=0;i<placements.length();i++){
            JSONObject r=placements.optJSONObject(i);
            if(r==null||!group.name.equalsIgnoreCase(r.optString("name","").trim())||group.level!=r.optInt("level",0))continue;
            Object raw=r.opt("power");
            if(!(raw instanceof Number))return null;
            int power=((Number)raw).intValue();if(((Number)raw).doubleValue()!=power||power<0||(group.maxPower!=null&&power>group.maxPower))return null;
            if(value!=null&&value!=power)return null;value=power;matched++;
        }
        return matched==group.instances?value:null;
    }
    private ShipAiCoordination(){}
}
