package com.blacklotos0.pixelstarships;

import org.json.JSONObject;
import org.json.JSONException;

/** Snapshot-local, user-entered energy parameters; never modifies catalogue evidence. */
public final class RoomEnergyEvidence {
    static final String KEY="energy_override";
    static final int MAX_INPUT=50;
    public final String role;
    public final int power;
    private RoomEnergyEvidence(String role,int power){
        this.role=role;this.power=power;
    }
    public static RoomEnergyEvidence read(JSONObject room,String catalogueRole){
        if(!room.has(KEY))return null;
        JSONObject value=room.optJSONObject(KEY);
        if(value==null)throw new IllegalArgumentException("Некорректная запись мощности.");
        Object n=value.opt("power"), level=value.opt("level");
        if(!(n instanceof Number)||!(level instanceof Number))throw new IllegalArgumentException("Мощность и уровень должны быть целыми числами.");
        double v=((Number)n).doubleValue(),lv=((Number)level).doubleValue();
        String name=room.optString("name","").trim();
        if(!name.equals(value.optString("room",""))||lv!=room.optInt("level",0)||lv<=0)
            throw new IllegalArgumentException("Мощность относится к другому отсеку или уровню.");
        String role=value.optString("role","");
        if(!"consumer".equals(role)&&!"generator".equals(role))throw new IllegalArgumentException("Неизвестная роль питания.");
        if(catalogueRole!=null&&!catalogueRole.isEmpty()&&!role.equalsIgnoreCase(catalogueRole))
            throw new IllegalArgumentException("Роль питания противоречит каталогу.");
        if(!Double.isFinite(v)||v!=Math.rint(v)||v<0||v>MAX_INPUT)
            throw new IllegalArgumentException("Мощность должна быть целой от 0 до 50.");
        return new RoomEnergyEvidence(role,(int)v);
    }
    static JSONObject create(JSONObject room,String role,String input) throws JSONException {
        if(input.isEmpty()){
            if(!role.isEmpty())throw new IllegalArgumentException("Задайте измеренную мощность или выберите каталог.");
            return null;
        }
        if(role.isEmpty())throw new IllegalArgumentException("Выберите: потребление или генерация.");
        JSONObject entry=new JSONObject().put("room",room.optString("name","").trim())
            .put("level",room.optInt("level",0)).put("role",role).put("power",Integer.parseInt(input));
        JSONObject check=new JSONObject(room.toString()).put(KEY,entry);
        read(check,null);
        return entry;
    }
}
