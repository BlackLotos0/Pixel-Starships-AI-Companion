package com.blacklotos0.pixelstarships.data.ai;

import org.json.*;
import java.util.*;

/** Bounded, deterministic candidate generation; no repeated simulation is counted as a new variant. */
public final class RoomAiSimulationSearch {
    public static final int BUDGET=100, SHORTLIST=10;
    public static final class Scope {
        public final JSONObject row;
        public final String label;
        private Scope(JSONObject row){this.row=row;label=row.optString("room_name")+" Lv"+row.optInt("room_level")+
            (RoomIdentity.validBinding(row)?" • отдельный отсек":" • группа");}
    }
    public static final class Prepared {
        public final Map<String,JSONArray> variants;
        public final int poolSize,skipped;
        public final boolean clipped;
        private Prepared(Map<String,JSONArray> variants,int poolSize,int skipped,boolean clipped){
            this.variants=Collections.unmodifiableMap(variants);this.poolSize=poolSize;this.skipped=skipped;this.clipped=clipped;
        }
    }
    static String scope(JSONObject r){
        return r.optString("room_name").trim().toLowerCase(Locale.ROOT)+"|"+r.optInt("room_level")+"|"+RoomIdentity.bindingKey(r);
    }
    static String pair(JSONObject r){return r.optString("condition_code").trim().toUpperCase(Locale.ROOT)+"|"+r.optString("action_code").trim().toUpperCase(Locale.ROOT);}
    public static List<Scope> scopes(JSONObject ship,JSONArray script){
        List<Scope> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        JSONArray rooms=ship==null?null:ship.optJSONArray("rooms");if(rooms==null||script==null)return result;
        String id=ship.optString("layout_id","");Map<String,Integer> counts=RoomIdentity.counts(rooms);
        for(int i=0;i<script.length();i++){
            JSONObject row=script.optJSONObject(i);if(row==null||seen.contains(scope(row)))continue;
            for(int j=0;j<rooms.length();j++)if(RoomIdentity.matches(row,rooms.optJSONObject(j),id,counts)){
                if(!RoomIdentity.hasBinding(row)&&overridden(script,rooms.optJSONObject(j),id,counts))continue;
                seen.add(scope(row));result.add(new Scope(row));break;
            }
        }
        return result;
    }
    private static boolean overridden(JSONArray script,JSONObject room,String id,Map<String,Integer> counts){
        for(int i=0;i<script.length();i++){
            JSONObject row=script.optJSONObject(i);
            if(RoomIdentity.hasBinding(row)&&RoomIdentity.matches(row,room,id,counts)&&
               !row.optString("condition_code").trim().isEmpty()&&!row.optString("action_code").trim().isEmpty())return true;
        }
        return false;
    }
    public static Prepared prepare(JSONArray base,Scope selection,Map<String,JSONArray> saved,
            Map<String,JSONObject> conditions,Map<String,JSONObject> actions,Set<String> research)throws JSONException{
        if(base==null||base.length()>50||selection==null)throw new IllegalArgumentException("Нужен сценарий до 50 строк.");
        String selected=scope(selection.row);JSONArray offered=new JSONArray();Set<String> seenPairs=new HashSet<>();
        List<JSONObject> fixed=new ArrayList<>();List<String> originalPairs=new ArrayList<>();int insertion=-1;boolean clipped=false;
        for(int i=0;i<base.length();i++){
            JSONObject row=base.optJSONObject(i);if(row==null)throw new IllegalArgumentException("Повреждённая строка исходного сценария.");
            if(selected.equals(scope(row))){
                if(insertion<0)insertion=fixed.size();
                originalPairs.add(pair(row));
                if(seenPairs.add(pair(row)))offered.put(row);
            }else fixed.add(row);
        }
        if(insertion<0)throw new IllegalArgumentException("Не найден выбранный контекст.");
        int maximum=50-fixed.size();
        if(saved!=null)for(JSONArray a:saved.values())if(a!=null)for(int i=0;i<a.length();i++){
            JSONObject r=a.optJSONObject(i);if(r==null||!selected.equals(scope(r))||!seenPairs.add(pair(r)))continue;
            if(offered.length()>=50){clipped=true;continue;}
            offered.put(r);
        }
        // Exact already-offered pairs, plus existing catalogue-validated recombination.
        AiScenarioTools.OptimizerPool pool=AiScenarioTools.buildOptimizerPool(offered,conditions,actions,research,true);
        if(pool.mixedContext)throw new IllegalArgumentException("Смешаны разные контексты отсека.");
        if(pool.rows.isEmpty())throw new IllegalArgumentException("Нет допустимых пар для выбранного отсека.");
        List<Integer> baseline=new ArrayList<>();
        Map<String,Integer> index=new HashMap<>();for(int i=0;i<pool.rows.size();i++)index.put(pair(pool.rows.get(i)),i);
        for(String key:originalPairs){Integer n=index.get(key);if(n==null){baseline.clear();break;}baseline.add(n);}
        List<List<Integer>> sequences=generate(pool.rows.size(),maximum,baseline);
        Map<String,JSONArray> out=new LinkedHashMap<>();
        for(List<Integer> sequence:sequences){
            JSONArray script=new JSONArray();
            for(int i=0;i<=fixed.size();i++){
                if(i==insertion)for(int n:sequence)script.put(new JSONObject(pool.rows.get(n).toString()));
                if(i<fixed.size())script.put(new JSONObject(fixed.get(i).toString()));
            }
            out.put("Вариант "+(out.size()+1),script);
        }
        return new Prepared(out,pool.rows.size(),pool.skipped,clipped||pool.clipped);
    }
    /** Explore long and short sequences, then mutations. Exact distinct row index order is the key. */
    static List<List<Integer>> generate(int count,int maxRows){
        return generate(count,maxRows,Collections.emptyList());
    }
    private static List<List<Integer>> generate(int count,int maxRows,List<Integer> baseline){
        if(count<1||count>50||maxRows<1||maxRows>50)throw new IllegalArgumentException("Invalid candidate bounds");
        int max=Math.min(count,maxRows);
        LinkedHashSet<List<Integer>> found=new LinkedHashSet<>();
        ArrayDeque<List<Integer>> queue=new ArrayDeque<>();
        if(!baseline.isEmpty())add(found,queue,baseline);
        List<Integer> prefix=new ArrayList<>();for(int i=0;i<max;i++)prefix.add(i);
        add(found,queue,prefix);
        List<Integer> reverse=new ArrayList<>(prefix);Collections.reverse(reverse);add(found,queue,reverse);
        // Allocate the initial exploration across lengths and positions, reserving capacity for mutations.
        Set<Integer> lengths=new LinkedHashSet<>(Arrays.asList(1,Math.max(1,max/4),Math.max(1,max/2),Math.max(1,3*max/4),max));
        for(int offset=0;offset<count&&found.size()<65;offset++)
            for(int length:lengths){
                if(found.size()>=65)break;
                List<Integer> rotation=new ArrayList<>();for(int j=0;j<length;j++)rotation.add((offset+j)%count);
                add(found,queue,rotation);
            }
        for(int i=0;i<count&&found.size()<75;i++)add(found,queue,Collections.singletonList(i));
        while(!queue.isEmpty()&&found.size()<BUDGET){
            List<Integer> current=queue.removeFirst();
            for(int i=0;i<current.size()-1&&found.size()<BUDGET;i++){
                List<Integer> next=new ArrayList<>(current);Collections.swap(next,i,i+1);add(found,queue,next);
            }
            for(int i=0;i<current.size()&&current.size()>1&&found.size()<BUDGET;i++){
                List<Integer> next=new ArrayList<>(current);next.remove(i);add(found,queue,next);
            }
            if(current.size()<max)for(int n=0;n<count&&found.size()<BUDGET;n++)if(!current.contains(n)){
                for(int i=0;i<=current.size()&&found.size()<BUDGET;i++){
                    List<Integer> next=new ArrayList<>(current);next.add(i,n);add(found,queue,next);
                }
            }
        }
        return new ArrayList<>(found);
    }
    private static void add(Set<List<Integer>> found,Deque<List<Integer>> queue,List<Integer> row){
        if(found.size()>=BUDGET)return;
        List<Integer> copy=Collections.unmodifiableList(new ArrayList<>(row));if(found.add(copy))queue.addLast(copy);
    }
    private RoomAiSimulationSearch(){}
}
