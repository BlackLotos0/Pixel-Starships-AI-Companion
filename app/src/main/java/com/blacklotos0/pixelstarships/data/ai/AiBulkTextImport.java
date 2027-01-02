package com.blacklotos0.pixelstarships.data.ai;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Exact, order-preserving parser for pasted game AI, including the app's own copy format. */
public final class AiBulkTextImport {
    private AiBulkTextImport(){}
    public static final int MAX_CHARS=256*1024;
    public static final class Result {
        public final JSONArray rows;
        public final List<String> errors;
        Result(JSONArray rows,List<String> errors){this.rows=rows;this.errors=Collections.unmodifiableList(errors);}
        public boolean complete(){return errors.isEmpty()&&rows.length()>0;}
    }
    private static String norm(String s){return s.trim().toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("\\s+"," ");}
    private static final Pattern NUMBERED=Pattern.compile("^\\s*(?:\\d+\\s*[.)]\\s*|[-*•]\\s+)");
    private static final Pattern CODE_PAIR=Pattern.compile("(?i)^(C\\d{3})\\s+(A\\d{3})$");
    private static final Pattern CODE_NAME=Pattern.compile("(?i)^([CA]\\d{3})(?:\\s*[:—-]\\s*|\\s+)(.+)$");
    private static final Pattern SPLIT=Pattern.compile("\\s*(?:->|=>|→|\\t|;|\\s+then\\s+|\\s+то\\s+)\\s*",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final class Index {
        final Map<String,JSONObject> keys=new HashMap<>();
        final Set<String> ambiguous=new HashSet<>();
        Index(Map<String,JSONObject> entries){
            if(entries==null)return;
            for(JSONObject e:entries.values()){
                if(e==null)continue;
                for(String value:new String[]{e.optString("id"),e.optString("name_en"),e.optString("name_ru")}){
                    String k=norm(value);if(k.isEmpty())continue;
                    JSONObject prev=keys.putIfAbsent(k,e);if(prev!=null&&prev!=e&&!prev.optString("id").equalsIgnoreCase(e.optString("id")))ambiguous.add(k);
                }
            }
        }
        JSONObject resolve(String input){
            String text=strip(input);
            Matcher labelled=CODE_NAME.matcher(text);
            if(labelled.matches()){
                String code=norm(labelled.group(1));JSONObject e=keys.get(code);
                if(e==null||ambiguous.contains(code)||(!norm(labelled.group(2)).equals(norm(e.optString("name_en")))&&!norm(labelled.group(2)).equals(norm(e.optString("name_ru")))))
                    throw new IllegalArgumentException("код и название команды не совпадают");
                return e;
            }
            String key=norm(text);
            if(ambiguous.contains(key))throw new IllegalArgumentException("неоднозначная команда «"+text+"»; укажите точный код");
            JSONObject result=keys.get(key);
            if(result==null)throw new IllegalArgumentException("неизвестная команда «"+text+"»");
            return result;
        }
        boolean recognizes(String s){try{resolve(s);return true;}catch(IllegalArgumentException e){return false;}}
    }
    private static String strip(String s){
        String v=s.trim();
        if(v.startsWith("**")&&v.endsWith("**")&&v.length()>4)v=v.substring(2,v.length()-2).trim();
        if(v.startsWith("`")&&v.endsWith("`")&&v.length()>2)v=v.substring(1,v.length()-1).trim();
        v=v.replaceFirst("(?iu)^(?:condition|action|условие|действие|if|если)(?:\\s*[:：]\\s*|\\s+)","");
        return v.trim();
    }
    private static JSONObject make(Index c,Index a,String condition,String action,Set<String> researched)throws JSONException{
        JSONObject ce=c.resolve(condition),ae=a.resolve(action);
        for(JSONObject e:new JSONObject[]{ce,ae}){
            String research=e.optString("required_research_ru","").trim();
            if(researched!=null&&!research.isEmpty()&&!"-".equals(research)&&!researched.contains(research))
                throw new IllegalArgumentException("не отмечено исследование: "+research);
        }
        return new JSONObject().put("condition_code",ce.optString("id")).put("action_code",ae.optString("id"));
    }
    private static boolean header(String a,String b){
        return (norm(a).equals("condition")||norm(a).equals("условие"))&&(norm(b).equals("action")||norm(b).equals("действие"));
    }
    public static Result parse(String input,Map<String,JSONObject> conditions,Map<String,JSONObject> actions,Set<String> researched){
        List<String> errors=new ArrayList<>();JSONArray raw=new JSONArray();
        if(input==null||input.trim().isEmpty()){errors.add("Вставьте текст ИИ.");return new Result(raw,errors);}
        if(input.length()>MAX_CHARS){errors.add("Текст слишком большой: максимум 256 КиБ.");return new Result(raw,errors);}
        String source=input.replace("\r\n","\n").replace('\r','\n').trim();
        if(source.startsWith("```")&&source.endsWith("```")){
            int newline=source.indexOf('\n');if(newline>=0&&source.length()>newline+3)source=source.substring(newline+1,source.length()-3).trim();
        }
        if(source.startsWith("{")||source.matches("(?s)^\\[\\s*(?:\\{|\\]).*")){
            try{return new Result(AiScenarioTools.prepareImport(source,conditions,actions,researched),errors);}
            catch(Exception e){errors.add(e.getMessage()==null?"Некорректный JSON":e.getMessage());return new Result(raw,errors);}
        }
        Index c=new Index(conditions),a=new Index(actions);
        String pending=null;int pendingLine=0;
        String[] lines=source.split("\n",-1);
        if(lines.length>2000){errors.add("Пакет содержит слишком много физических строк (максимум 2000).");return new Result(raw,errors);}
        for(int i=0;i<lines.length;i++){
            String line=lines[i].trim();int number=i+1;
            if(line.isEmpty()||line.matches("^```(?:[A-Za-z0-9_+-]+)?$")||line.matches("^[|:\\s-]+$"))continue;
            line=NUMBERED.matcher(line).replaceFirst("");
            String[] pair=null;
            if(line.contains("|")){
                String x=line;if(x.startsWith("|"))x=x.substring(1);if(x.endsWith("|"))x=x.substring(0,x.length()-1);
                pair=x.split("\\|",-1);
                if(pair.length==3&&pair[0].trim().matches("(?:\\d+|№|#)"))pair=new String[]{pair[1],pair[2]};
            }else{
                Matcher m=CODE_PAIR.matcher(line);
                if(m.matches())pair=new String[]{m.group(1),m.group(2)};
                else{String[] candidates=SPLIT.split(line,-1);if(candidates.length>1)pair=candidates;}
            }
            if(pair!=null){
                if(pending!=null){errors.add("Строка "+pendingLine+": отсутствует действие после условия");pending=null;}
                if(pair.length==2&&header(pair[0],pair[1]))continue;
                if(pair.length!=2){errors.add("Строка "+number+": нужно одно условие и одно действие");continue;}
                try{raw.put(make(c,a,pair[0],pair[1],researched));}
                catch(Exception e){errors.add("Строка "+number+": "+e.getMessage());}
            }else if(pending!=null){
                try{raw.put(make(c,a,pending,line,researched));}
                catch(Exception e){errors.add("Строки "+pendingLine+"–"+number+": "+e.getMessage());}
                pending=null;
            }else if(c.recognizes(line)){
                pending=line;pendingLine=number;
            }else{
                errors.add("Строка "+number+": не удалось распознать пару Condition → Action");
            }
            if(errors.size()>=20){errors.add("Показаны первые ошибки; исправьте их и проверьте пакет снова.");break;}
            if(raw.length()>AiScenarioTools.MAX_IMPORT_ROWS){errors.add("В одном сценарии максимум 50 строк. Разделите пакет на сценарии.");break;}
        }
        if(pending!=null)errors.add("Строка "+pendingLine+": отсутствует действие после условия");
        if(raw.length()==0&&errors.isEmpty())errors.add("Нет команд для импорта.");
        if(!errors.isEmpty())return new Result(raw,errors);
        try{return new Result(AiScenarioTools.prepareImport(raw.toString(),conditions,actions,researched),errors);}
        catch(Exception e){errors.add(e.getMessage());return new Result(raw,errors);}
    }
}
