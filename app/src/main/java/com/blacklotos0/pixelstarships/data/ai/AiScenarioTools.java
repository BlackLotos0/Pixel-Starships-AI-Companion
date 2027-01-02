package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Read-only ordered comparison and explicitly reviewed import; input never overwrites a saved scenario. */
public final class AiScenarioTools {
    public static final int MAX_IMPORT_ROWS=50;
    public static final int MAX_COMPARE_ROWS=200;
    private static String norm(String text){return text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");}
    public static JSONArray prepareImport(String raw, Map<String,JSONObject> conditions,Map<String,JSONObject> actions,
                                          Set<String> researched) throws JSONException {
        if(raw==null||raw.length()>256*1024)throw new IllegalArgumentException("JSON слишком большой (макс. 256 КиБ текста)");
        JSONTokener parser=new JSONTokener(raw);
        Object value=parser.nextValue();
        if(parser.nextClean()!=0)throw new IllegalArgumentException("Лишний текст после JSON");
        JSONArray rows=value instanceof JSONArray?(JSONArray)value:
                value instanceof JSONObject?((JSONObject)value).optJSONArray("ai_commands"):null;
        if(rows==null||rows.length()<1||rows.length()>MAX_IMPORT_ROWS)throw new IllegalArgumentException("Нужно 1–50 строк ai_commands");
        ImportSession session=new ImportSession(conditions,actions,researched);
        JSONArray prepared=new JSONArray();
        for(int i=0;i<rows.length();i++)prepared.put(session.prepareRow(rows.optJSONObject(i),i+1));
        return prepared;
    }

    /** A per-operation index: duplicate codes are still rejected, never resolved arbitrarily. */
    private static final class CommandIndex {
        final Map<String,JSONObject> entries, codes=new HashMap<>();
        final Set<String> ambiguous=new HashSet<>();
        CommandIndex(Map<String,JSONObject> entries){
            this.entries=entries;
            if(entries!=null)for(JSONObject entry:entries.values()){
                String code=entry.optString("id","").trim().toUpperCase(Locale.ROOT);
                if(!code.isEmpty()&&codes.putIfAbsent(code,entry)!=null)ambiguous.add(code);
            }
        }
        JSONObject resolve(String code,String name){
            if(code.isEmpty())return AiCatalogRepository.findUniqueByName(entries,name);
            String key=code.toUpperCase(Locale.ROOT);
            return ambiguous.contains(key)?null:codes.get(key);
        }
    }
    private static final class ImportSession {
        final CommandIndex conditions,actions;
        final Set<String> researched;
        ImportSession(Map<String,JSONObject> conditions,Map<String,JSONObject> actions,Set<String> researched){
            this.conditions=new CommandIndex(conditions);this.actions=new CommandIndex(actions);this.researched=researched;
        }
        JSONObject prepareRow(JSONObject row,int number)throws JSONException{
            if(row==null)throw new IllegalArgumentException("Повреждённая строка "+number);
            JSONObject normalized=new JSONObject();
            for(String kind:new String[]{"condition","action"}){
                CommandIndex catalog="condition".equals(kind)?conditions:actions;
                String code=row.optString(kind+"_code","").trim(),name=row.optString(kind+"_name","").trim();
                if(name.isEmpty())name=row.optString(kind+"_name_ru","").trim();
                JSONObject entry=catalog.resolve(code,name);
                if(entry==null)throw new IllegalArgumentException("Строка "+number+": команда отсутствует или неоднозначна");
                if(!name.isEmpty()&&!norm(name).equals(norm(entry.optString("name_en")))&&
                        !norm(name).equals(norm(entry.optString("name_ru"))))
                    throw new IllegalArgumentException("Строка "+number+": название и выбранная команда не совпадают");
                String research=entry.optString("required_research_ru","").trim();
                if(researched!=null&&!research.isEmpty()&&!"-".equals(research)&&!researched.contains(research))
                    throw new IllegalArgumentException("Строка "+number+": исследование не отмечено в текущем профиле");
                normalized.put(kind+"_code",entry.optString("id"));
                normalized.put(kind+"_name",entry.optString("name_en"));
                normalized.put(kind+"_name_ru",entry.optString("name_ru"));
                normalized.put(kind+"_research",research);
                normalized.put(kind+"_semantics_verified",entry.optBoolean("semantics_verified",false));
            }
            normalized.put("room_name","");
            return normalized;
        }
    }

    public static final class OptimizerPool {
        public final List<JSONObject> rows;
        public final int skipped;
        public final boolean clipped,mixedContext;
        private OptimizerPool(List<JSONObject> rows,int skipped,boolean clipped,boolean mixedContext){
            this.rows=Collections.unmodifiableList(rows);this.skipped=skipped;this.clipped=clipped;this.mixedContext=mixedContext;
        }
    }
    private static boolean sameRoom(JSONObject a,JSONObject b){
        return a.optString("room_name","").equals(b.optString("room_name",""))&&a.optInt("room_level",0)==b.optInt("room_level",0)&&RoomIdentity.bindingKey(a).equals(RoomIdentity.bindingKey(b));
    }
    private static void setupRoom(JSONObject row,JSONObject context)throws JSONException{
        row.put("room_name",context.optString("room_name",""));
        if(context.optInt("room_level",0)>0)row.put("room_level",context.optInt("room_level"));
        if(RoomIdentity.hasBinding(context)){
            if(!RoomIdentity.validBinding(context))throw new IllegalArgumentException("Invalid room instance binding");
            row.put("room_layout_id",context.optString("room_layout_id")).put("room_instance_id",context.optString("room_instance_id"));
        }
    }
    private static String candidateKey(JSONObject c,JSONObject a){
        return c.optString("condition_code")+"|"+a.optString("action_code")+"|"+c.optString("room_name","")+"|"+c.optInt("room_level",0)+"|"+RoomIdentity.bindingKey(c);
    }
    private static void copyPairPart(JSONObject destination,JSONObject verified,String kind)throws JSONException{
        for(String field:new String[]{"_code","_name","_name_ru","_research","_semantics_verified"}){
            String key=kind+field;destination.put(key,verified.get(key));
        }
    }
    /** One indexed validation per original, then combine only already-authoritative fields. */
    public static OptimizerPool buildOptimizerPool(JSONArray source,Map<String,JSONObject> conditions,Map<String,JSONObject> actions,
                                                    Set<String> researched,boolean recombine)throws JSONException{
        if(source==null||source.length()>MAX_IMPORT_ROWS)throw new IllegalArgumentException("Invalid optimizer input size");
        ImportSession session=new ImportSession(conditions,actions,researched);
        Map<String,JSONObject> distinct=new LinkedHashMap<>();
        int skipped=0;boolean clipped=false,mixed=false;
        for(int i=0;i<source.length();i++){
            JSONObject original=source.optJSONObject(i);
            try{
                JSONObject row=session.prepareRow(original,i+1);setupRoom(row,original);
                distinct.putIfAbsent(candidateKey(row,row),row);
            }catch(IllegalArgumentException|JSONException unsupported){skipped++;}
        }
        List<JSONObject> originals=new ArrayList<>(distinct.values());
        for(JSONObject row:originals)if(!sameRoom(originals.get(0),row)){mixed=true;break;}
        if(recombine&&!mixed){
            combine:for(JSONObject c:originals)for(JSONObject a:originals){
                String key=candidateKey(c,a);
                if(distinct.containsKey(key))continue;
                if(distinct.size()>=MAX_IMPORT_ROWS){clipped=true;break combine;}
                JSONObject row=new JSONObject();copyPairPart(row,c,"condition");copyPairPart(row,a,"action");setupRoom(row,c);
                distinct.put(key,row);
            }
        }
        return new OptimizerPool(new ArrayList<>(distinct.values()),skipped,clipped,mixed);
    }

    public enum Kind { MATCH, REMOVED, ADDED }
    public static final class Change {
        public final Kind kind;
        public final int before,after;
        public final String label;
        private Change(Kind kind,int before,int after,String label){this.kind=kind;this.before=before;this.after=after;this.label=label;}
    }
    private static String key(JSONObject row){
        if(row==null)return null;
        String c=row.optString("condition_code","").trim(),a=row.optString("action_code","").trim();
        if(c.isEmpty()||a.isEmpty())return null;
        return c.toUpperCase(Locale.ROOT)+"|"+a.toUpperCase(Locale.ROOT)+"|"+
                row.optString("room_name","")+"|"+row.optInt("room_level",0)+"|"+RoomIdentity.bindingKey(row);
    }
    public static String label(JSONObject row){
        if(row==null)return "[повреждённая строка]";
        return row.optString("condition_name_ru",row.optString("condition_name","Условие неизвестно"))
                +" → "+row.optString("action_name_ru",row.optString("action_name","Действие неизвестно"))
                +(row.optString("room_name","").isEmpty()?"":" ["+row.optString("room_name")+" Lv"+row.optInt("room_level",0)+(RoomIdentity.validBinding(row)?" • отдельный отсек":"")+"]");
    }
    private static boolean equal(String left,String right){return left!=null&&left.equals(right);}
    /** LCS keeps rows in original order; moved/ambiguous repeats appear as removal+addition, not a fake semantic match. */
    public static List<Change> compare(JSONArray before,JSONArray after){
        if(before==null||after==null||before.length()>MAX_COMPARE_ROWS||after.length()>MAX_COMPARE_ROWS)
            throw new IllegalArgumentException("Сравнение ограничено 200 строками на сценарий");
        int n=before.length(),m=after.length();
        String[] left=new String[n],right=new String[m];
        for(int i=0;i<n;i++)left[i]=key(before.optJSONObject(i));
        for(int j=0;j<m;j++)right[j]=key(after.optJSONObject(j));
        int[][] lcs=new int[n+1][m+1];
        for(int i=n-1;i>=0;i--)for(int j=m-1;j>=0;j--)
            lcs[i][j]=equal(left[i],right[j])?1+lcs[i+1][j+1]:Math.max(lcs[i+1][j],lcs[i][j+1]);
        List<Change> result=new ArrayList<>();int i=0,j=0;
        while(i<n||j<m){
            if(i<n&&j<m&&equal(left[i],right[j])){
                result.add(new Change(Kind.MATCH,i+1,j+1,label(after.optJSONObject(j))));i++;j++;
            }else if(i<n&&(j==m||lcs[i+1][j]>=lcs[i][j+1])){
                result.add(new Change(Kind.REMOVED,i+1,0,label(before.optJSONObject(i++))));
            }else{
                result.add(new Change(Kind.ADDED,0,j+1,label(after.optJSONObject(j++))));
            }
        }
        return Collections.unmodifiableList(result);
    }
    private AiScenarioTools(){}
}
