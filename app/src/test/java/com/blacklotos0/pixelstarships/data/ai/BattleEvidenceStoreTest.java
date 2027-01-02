package com.blacklotos0.pixelstarships.data.ai;
import com.blacklotos0.pixelstarships.core.ConfirmedBattleEvidence;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class BattleEvidenceStoreTest {
    private static JSONArray script(String room,int level)throws JSONException{
        return new JSONArray().put(new JSONObject().put("condition_code","C001").put("action_code","A035").put("room_name",room).put("room_level",level));
    }
    @Test public void versionTracksRoomAndLevel()throws Exception{
        assertNotEquals(BattleEvidenceStore.scriptVersion(script("A",1)),BattleEvidenceStore.scriptVersion(script("B",1)));
        assertNotEquals(BattleEvidenceStore.scriptVersion(script("A",1)),BattleEvidenceStore.scriptVersion(script("A",2)));
    }
    @Test public void confirmedRecordRoundTripAndForgeryRejection()throws Exception{
        Map<String,Integer> ratings=new HashMap<>();ratings.put("A",70);ratings.put("B",80);
        ConfirmedBattleEvidence.Context c=BattleEvidenceStore.context("P",script("Room",1),ratings,1,2,3,4);
        ConfirmedBattleEvidence.Prediction p=ConfirmedBattleEvidence.capture(c,0.75,100);
        JSONObject ctx=new JSONObject().put("attack",1).put("defense",2).put("enemy_attack",3).put("enemy_defense",4)
                .put("ratings",new JSONObject().put("A",70).put("B",80));
        JSONObject pending=BattleEvidenceStore.capture(p,ctx);
        JSONObject record=new JSONObject().put("profile","P").put("won",true).put("timestamp",200).put("predicted",0.75)
                .put("ctx",ctx).put("evidence",BattleEvidenceStore.attach(pending,c,true,200));
        assertNotNull(BattleEvidenceStore.readEvidence(new JSONObject(record.toString())));
        record.put("won","true");assertNull(BattleEvidenceStore.readEvidence(record));record.put("won",true);
        record.put("predicted",0.8);assertNull(BattleEvidenceStore.readEvidence(record));record.put("predicted",0.75);
        record.put("profile","Q");assertNull(BattleEvidenceStore.readEvidence(record));record.put("profile","P");
        ctx.put("attack",5);assertNull(BattleEvidenceStore.readEvidence(record));
        assertNull(BattleEvidenceStore.readEvidence(new JSONObject().put("predicted",0.9).put("won",true)));
    }
}
