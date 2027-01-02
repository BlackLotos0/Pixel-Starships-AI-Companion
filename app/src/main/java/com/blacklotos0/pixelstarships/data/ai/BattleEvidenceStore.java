package com.blacklotos0.pixelstarships.data.ai;
import com.blacklotos0.pixelstarships.core.ConfirmedBattleEvidence;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Local JSON adapter. No upload, no invented provenance, no retroactive probability. */
public final class BattleEvidenceStore {
    public static final String MODEL="crew-model-v1";
    public static String scriptVersion(JSONArray rows)throws JSONException{
        if(rows==null||rows.length()==0||rows.length()>200)throw new IllegalArgumentException("No exact script");
        JSONArray exact=new JSONArray();boolean bound=false;
        for(int i=0;i<rows.length();i++)if(RoomIdentity.hasBinding(rows.optJSONObject(i)))bound=true;
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);
            if(r==null)throw new IllegalArgumentException("Invalid script row");
            String c=r.optString("condition_code","").trim(),a=r.optString("action_code","").trim();
            if(c.isEmpty()||a.isEmpty())throw new IllegalArgumentException("Unidentified row");
            JSONArray row=new JSONArray().put(c).put(a).put(r.optString("room_name","")).put(r.optInt("room_level",0));
            if(bound){
                if(RoomIdentity.hasBinding(r)&&!RoomIdentity.validBinding(r))throw new IllegalArgumentException("Invalid room binding");
                row.put(r.optString("room_layout_id","")).put(r.optString("room_instance_id",""));
            }
            exact.put(row);
        }
        return (bound?"script-v2:":"script-v1:")+hash(exact.toString());
    }
    public static ConfirmedBattleEvidence.Context context(String profile,JSONArray rows,Map<String,Integer> ratings,
                                                         int a,int d,int ea,int ed)throws JSONException{
        if(ratings==null||ratings.size()!=2)throw new IllegalArgumentException("Two distinct crew members required");
        return new ConfirmedBattleEvidence.Context(profile,scriptVersion(rows),crewKey(ratings),battleKey(a,d,ea,ed),MODEL);
    }
    private static String crewKey(Map<String,Integer> ratings)throws JSONException{
        JSONArray pair=new JSONArray();
        for(Map.Entry<String,Integer> r:new TreeMap<>(ratings).entrySet())pair.put(new JSONArray().put(r.getKey()).put(r.getValue()));
        return "crew-v1:"+hash(pair.toString());
    }
    private static String battleKey(int a,int d,int ea,int ed)throws JSONException{
        return "battle-v1:"+hash(new JSONArray().put(a).put(d).put(ea).put(ed).toString());
    }
    private static String hash(String s){
        try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));StringBuilder hex=new StringBuilder();
            for(byte v:bytes)hex.append(String.format(Locale.ROOT,"%02x",v&255));return hex.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static JSONObject encodeContext(ConfirmedBattleEvidence.Context c)throws JSONException{
        return new JSONObject().put("profile",c.profile).put("script",c.scriptVersion).put("crew",c.crewPairKey)
            .put("battle",c.battleContextKey).put("model",c.modelVersion);
    }
    private static ConfirmedBattleEvidence.Context decodeContext(JSONObject c)throws JSONException{
        return new ConfirmedBattleEvidence.Context(c.getString("profile"),c.getString("script"),c.getString("crew"),c.getString("battle"),c.getString("model"));
    }
    public static JSONObject capture(ConfirmedBattleEvidence.Prediction p,JSONObject modelContext)throws JSONException{
        return new JSONObject().put("id",p.id).put("origin",p.origin).put("context",encodeContext(p.context))
            .put("probability",p.probability).put("timestamp",p.timestampMillis).put("ctx",new JSONObject(modelContext.toString()));
    }
    public static ConfirmedBattleEvidence.Prediction readPrediction(JSONObject p)throws JSONException{
        Object probability=p.opt("probability"),timestamp=p.opt("timestamp");
        if(!(probability instanceof Number)||!(timestamp instanceof Number)||((Number)timestamp).doubleValue()!=((Number)timestamp).longValue())throw new IllegalArgumentException("Malformed prediction");
        return ConfirmedBattleEvidence.restorePrediction(p.getString("id"),decodeContext(p.getJSONObject("context")),
            ((Number)probability).doubleValue(),((Number)timestamp).longValue(),p.getString("origin"));
    }
    public static JSONObject attach(JSONObject pending,ConfirmedBattleEvidence.Context actual,boolean won,long timestamp)throws JSONException{
        ConfirmedBattleEvidence.confirm(readPrediction(pending),actual,won,timestamp);
        return new JSONObject().put("prediction",new JSONObject(pending.toString())).put("actual_context",encodeContext(actual));
    }
    public static ConfirmedBattleEvidence.Evidence readEvidence(JSONObject entry){
        try{
            JSONObject e=entry.getJSONObject("evidence");
            Object timestamp=entry.opt("timestamp");
            if(!(timestamp instanceof Number)||((Number)timestamp).doubleValue()!=((Number)timestamp).longValue())return null;
            ConfirmedBattleEvidence.Prediction prediction=readPrediction(e.getJSONObject("prediction"));
            ConfirmedBattleEvidence.Context actual=decodeContext(e.getJSONObject("actual_context"));
            if(!actual.profile.equals(entry.optString("profile",""))||!MODEL.equals(actual.modelVersion))return null;
            Object p=entry.opt("predicted");if(!(p instanceof Number)||Double.compare(((Number)p).doubleValue(),prediction.probability)!=0)return null;
            JSONObject ctx=entry.getJSONObject("ctx"),ratings=ctx.getJSONObject("ratings");
            Map<String,Integer> pair=new TreeMap<>();
            Iterator<String> names=ratings.keys();while(names.hasNext()){String name=names.next();Object rating=ratings.get(name);
                if(!(rating instanceof Number)||((Number)rating).doubleValue()!=((Number)rating).intValue())return null;
                int value=((Number)rating).intValue();if(value<0||value>100)return null;pair.put(name,value);}
            if(pair.size()!=2||!actual.crewPairKey.equals(crewKey(pair)))return null;
            if(!actual.battleContextKey.equals(battleKey(ctx.getInt("attack"),ctx.getInt("defense"),ctx.getInt("enemy_attack"),ctx.getInt("enemy_defense"))))return null;
            return ConfirmedBattleEvidence.confirm(prediction,actual,entry.opt("won"),((Number)timestamp).longValue());
        }catch(Exception invalid){return null;}
    }
    private BattleEvidenceStore(){}
}
