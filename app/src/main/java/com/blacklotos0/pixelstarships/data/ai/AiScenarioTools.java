package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
        JSONArray prepared=new JSONArray();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)throw new IllegalArgumentException("Повреждённая строка "+(i+1));
            JSONObject normalized=new JSONObject();
            for(String kind:new String[]{"condition","action"}){
                Map<String,JSONObject> catalog="condition".equals(kind)?conditions:actions;
                String code=row.optString(kind+"_code","").trim(),name=row.optString(kind+"_name","").trim();
                if(name.isEmpty())name=row.optString(kind+"_name_ru","").trim();
                JSONObject entry=AiCatalogRepository.resolveEntry(catalog,code,name);
                if(entry==null)throw new IllegalArgumentException("Строка "+(i+1)+": команда отсутствует или неоднозначна");
                if(!name.isEmpty()&&!norm(name).equals(norm(entry.optString("name_en")))&&
                        !norm(name).equals(norm(entry.optString("name_ru"))))
                    throw new IllegalArgumentException("Строка "+(i+1)+": название и выбранная команда не совпадают");
                String research=entry.optString("required_research_ru","").trim();
                if(researched!=null&&!research.isEmpty()&&!"-".equals(research)&&!researched.contains(research))
                    throw new IllegalArgumentException("Строка "+(i+1)+": исследование не отмечено в текущем профиле");
                normalized.put(kind+"_code",entry.optString("id"));
                normalized.put(kind+"_name",entry.optString("name_en"));
                normalized.put(kind+"_name_ru",entry.optString("name_ru"));
                normalized.put(kind+"_research",research);
                // Never import trust, source verification flags or scope from OCR JSON.
                normalized.put(kind+"_semantics_verified",entry.optBoolean("semantics_verified",false));
            }
            normalized.put("room_name","");
            prepared.put(normalized);
        }
        return prepared;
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
                row.optString("room_name","")+"|"+row.optInt("room_level",0);
    }
    public static String label(JSONObject row){
        if(row==null)return "[повреждённая строка]";
        return row.optString("condition_name_ru",row.optString("condition_name","Условие неизвестно"))
                +" → "+row.optString("action_name_ru",row.optString("action_name","Действие неизвестно"))
                +(row.optString("room_name","").isEmpty()?"":" ["+row.optString("room_name")+" Lv"+row.optInt("room_level",0)+"]");
    }
    private static boolean equal(JSONObject a,JSONObject b){
        String left=key(a),right=key(b);return left!=null&&left.equals(right);
    }
    /** LCS keeps rows in original order; moved/ambiguous repeats appear as removal+addition, not a fake semantic match. */
    public static List<Change> compare(JSONArray before,JSONArray after){
        if(before==null||after==null||before.length()>MAX_COMPARE_ROWS||after.length()>MAX_COMPARE_ROWS)
            throw new IllegalArgumentException("Сравнение ограничено 200 строками на сценарий");
        int n=before.length(),m=after.length();
        int[][] lcs=new int[n+1][m+1];
        for(int i=n-1;i>=0;i--)for(int j=m-1;j>=0;j--)
            lcs[i][j]=equal(before.optJSONObject(i),after.optJSONObject(j))?1+lcs[i+1][j+1]:Math.max(lcs[i+1][j],lcs[i][j+1]);
        List<Change> result=new ArrayList<>();int i=0,j=0;
        while(i<n||j<m){
            if(i<n&&j<m&&equal(before.optJSONObject(i),after.optJSONObject(j))){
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
