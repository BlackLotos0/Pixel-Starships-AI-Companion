package com.blacklotos0.pixelstarships.data.ai;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import java.util.Map;
import java.util.Set;

/** Owner-confirmed boarding response candidates, exact code/name and research validation. */
public final class BoardingAiRules {
    public enum Role { ANDROID_SUPPORT, WATCH_TELEPORT, ANTI_BOARDER_CREW }
    public static JSONObject candidate(Role role,Map<String,JSONObject> conditions,Map<String,JSONObject> actions,Set<String> researched)throws JSONException{
        if(role==null)throw new IllegalArgumentException("Choose boarding role");
        String cc="C264",cn="Your Ship Has Enemy Crew",ac,an;
        switch(role){
            case ANDROID_SUPPORT:ac="A035";an="Set Maximum Power";break;
            case WATCH_TELEPORT:ac="A095";an="Target Enemy Teleport Room";break;
            case ANTI_BOARDER_CREW:cc="C373";cn="Friendly Room Has Enemy Crew";ac="A008";an="Target Condition Room";break;
            default:throw new IllegalArgumentException("Unknown boarding role");
        }
        JSONObject raw=new JSONObject().put("condition_code",cc).put("condition_name",cn)
            .put("action_code",ac).put("action_name",an);
        return AiScenarioTools.prepareImport(new JSONArray().put(raw).toString(),conditions,actions,researched).getJSONObject(0);
    }
    private BoardingAiRules(){}
}
