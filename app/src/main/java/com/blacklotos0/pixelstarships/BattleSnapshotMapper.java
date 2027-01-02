package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.data.ai.RoomIdentity;

import android.content.Context;
import com.blacklotos0.pixelstarships.core.BattleShipModel;
import com.blacklotos0.pixelstarships.core.EnergyManager;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converts the exact ship layout and evidence catalogs into a typed battle input. */
final class BattleSnapshotMapper {
    static final class Result {
        final BattleShipModel ship; final List<String> limitations;
        Result(BattleShipModel ship,List<String> limitations) { this.ship=ship; this.limitations=limitations; }
    }
    private static final Pattern NUMBER=Pattern.compile("([0-9]+(?:[.,][0-9]+)?)\\s*с");
    private final Map<String,Energy> energy=new HashMap<>();
    private final Map<String,Timer> timers=new HashMap<>();

    BattleSnapshotMapper(Context context) {
        loadEnergy(context); loadTimers(context);
    }
    Result map(JSONObject snapshot,String shipId) { return map(snapshot,shipId,null); }
    Result map(JSONObject snapshot,String shipId,JSONArray aiScript) { return map(snapshot,shipId,aiScript,BattleShipModel.BattleFlags.unknown()); }
    Result map(JSONObject snapshot,String shipId,JSONArray aiScript,BattleShipModel.BattleFlags flags) { return map(snapshot,shipId,aiScript,flags,null); }
    Result map(JSONObject snapshot,String shipId,JSONArray aiScript,BattleShipModel.BattleFlags flags,Double hullHp) {
        return map(snapshot,shipId,aiScript,flags,hullHp,null);
    }
    Result map(JSONObject snapshot,String shipId,JSONArray aiScript,BattleShipModel.BattleFlags flags,Double hullHp,
                BattleShipModel.ShieldState shield) {return map(snapshot,shipId,aiScript,flags,hullHp,shield,null);}
    Result map(JSONObject snapshot,String shipId,JSONArray aiScript,BattleShipModel.BattleFlags flags,Double hullHp,
                BattleShipModel.ShieldState shield,BattleShipModel.EvasionState evasion) {
        List<BattleShipModel.Room> rooms=new ArrayList<>(); List<String> limitations=new ArrayList<>();
        if (snapshot==null) return new Result(null,java.util.Collections.singletonList("Ship snapshot отсутствует."));
        JSONArray placements=snapshot.optJSONArray("rooms");
        if (placements==null) placements=new JSONArray();
        String layoutId=snapshot.optString("layout_id","");
        Map<String,Integer> instanceCounts=RoomIdentity.counts(placements);
        Map<String,Integer> crewCounts=CrewRoomPlacement.counts(placements);
        boolean[] boundAi=new boolean[aiScript==null?0:aiScript.length()];
        for (int i=0;i<placements.length();i++) {
            JSONObject item=placements.optJSONObject(i); if (item==null) continue;
            String name=item.optString("name","").trim(); int level=item.optInt("level",0);
            if (name.isEmpty()) { limitations.add("Room row "+i+": пустое имя."); continue; }
            int x=item.optInt("x",0),y=item.optInt("y",0);
            String id=item.optString("id",name)+"@"+x+","+y;
            boolean armorPlacement=isArmorPlacement(name+" "+item.optString("type",""));
            boolean passiveShield=EnergyManager.shieldFacility(name)&&item.has("shield_capacity_contribution")&&
                item.optDouble("shield_capacity_contribution",-1)==1&&item.optDouble("shield_restore_per_cycle",-1)==0&&
                item.has("shield_capacity_needs_power")&&!item.optBoolean("shield_capacity_needs_power",true);
            Energy known=energy.get(key(name,level));
            RoomEnergyEvidence measured=null; boolean invalidOverride=false;
            if(!armorPlacement&&!passiveShield){
                try{measured=RoomEnergyEvidence.read(item,known==null?null:known.role);}
                catch(IllegalArgumentException bad){invalidOverride=true;limitations.add(name+" Lv"+level+": "+bad.getMessage());}
            }
            String role=measured!=null?measured.role:known!=null&&!invalidOverride?known.role:"";
            Integer nominal=measured!=null?Integer.valueOf(measured.power):known!=null&&!invalidOverride?Integer.valueOf(known.power):null;
            Integer generator="generator".equalsIgnoreCase(role)?nominal:null;
            int maxPower=(armorPlacement||passiveShield)?0:("consumer".equalsIgnoreCase(role)&&nominal!=null?nominal:-1);
            int requested=(armorPlacement||passiveShield)?0:(item.has("power")?item.optInt("power",-1):-1);
            int priority=(armorPlacement||passiveShield)?50:(item.has("priority")?item.optInt("priority",0):0);
            Integer hp=item.has("hp") && item.optInt("hp",-1)>=0?item.optInt("hp"):null;
            Integer maxHp=item.has("max_hp") && item.optInt("max_hp",0)>0?item.optInt("max_hp"):null;
            if(hp!=null && maxHp==null)limitations.add(name+": max HP not supplied; room HP percentage Conditions are unknown.");
            if(measured!=null)limitations.add(name+" Lv"+level+": мощность задана вручную для этого экземпляра (не проверена игрой автоматически).");
            else if (known==null && !armorPlacement&&!passiveShield) limitations.add(name+" Lv"+level+": exact energy record отсутствует.");
            else if (known!=null && !invalidOverride && known.source!=null && !known.source.toLowerCase(Locale.ROOT).contains("user"))
                limitations.add(name+" Lv"+level+": energy record source="+known.source+" (third-party catalogue, verify in-game).");
            if (!armorPlacement&&!passiveShield && generator==null && (requested<0 || priority<1 || priority>50)) limitations.add(name+" Lv"+level+": фактические Power/Priority не заданы (Power="+requested+", Priority="+priority+").");
            Timer timer=timers.get(name.toLowerCase(Locale.ROOT));
            Double damage=item.has("weapon_damage")?item.optDouble("weapon_damage",-1): -1;
            Double hullDamage=item.has("hull_damage")?item.optDouble("hull_damage",-1): -1;
            Double shieldDamage=item.has("shield_damage")?item.optDouble("shield_damage",-1): -1;
            Double apDamage=item.has("ap_damage")?item.optDouble("ap_damage",-1): -1;
            boolean bypassShield=item.optBoolean("bypass_shield",false);
            BattleShipModel.Weapon weapon=null;BattleShipModel.AndroidConfig android=null;BattleShipModel.RepairConfig repair=null;BattleShipModel.ShieldConfig shieldRecovery=null;BattleShipModel.EngineConfig engineRecovery=null;
            int reloadTicks=item.has("reload_ticks")?item.optInt("reload_ticks",-1):(timer==null?-1:timer.reloadTicks);
            int cooldownTicks=item.has("cooldown_ticks")?item.optInt("cooldown_ticks",-1):(timer==null?0:timer.cooldownTicks);
            Integer initialReload=item.has("initial_reload_ticks")?item.optInt("initial_reload_ticks",-1):null;
            if(initialReload!=null && initialReload<0)initialReload=null;
            if(EnergyManager.androidFacility(name)){
                if(item.has("android_occupied")&&item.has("reload_ticks")&&initialReload!=null){
                    try{
                        int occupied=item.optInt("android_occupied",-1),capacity=CrewRoomPlacement.capacity(item);
                        CrewRoomPlacement.validateCapacity(item,occupied,0);
                        JSONArray initialCrew=item.optJSONArray(CrewRoomPlacement.KEY);
                        if(initialCrew!=null&&initialCrew.length()>occupied)throw new IllegalArgumentException("Occupancy excludes assigned crew.");
                        android=new BattleShipModel.AndroidConfig(capacity,occupied,reloadTicks,initialReload,androidRole(item.optString("android_role","")));
                    }catch(IllegalArgumentException bad){limitations.add(name+": Android deployment parameters invalid — "+bad.getMessage());}
                }else limitations.add(name+": Android capacity / occupancy / exact reload state unknown; spawn not simulated.");
            }else if(EnergyManager.shieldFacility(name)){
                Double restored=item.has("shield_restore_per_cycle")?item.optDouble("shield_restore_per_cycle",Double.NaN):null;
                Double contribution=item.has("shield_capacity_contribution")?item.optDouble("shield_capacity_contribution",Double.NaN):null;
                Boolean needsPower=item.has("shield_capacity_needs_power")?item.optBoolean("shield_capacity_needs_power"):null;
                if(name.equalsIgnoreCase("Shield Capacitor")&&contribution==null)contribution=0.0;
                if(needsPower==null&&(name.equalsIgnoreCase("Shield Generator")||name.equalsIgnoreCase("Main Shield")||name.equalsIgnoreCase("Large Shield")))needsPower=true;
                if(restored!=null||contribution!=null){
                    try{
                        int ticks=restored!=null&&restored>0?reloadTicks:0,initial=restored!=null&&restored>0&&initialReload!=null?initialReload:0;
                        if(restored!=null&&restored>0&&(!item.has("reload_ticks")||initialReload==null)){
                            limitations.add(name+": exact shield reload not supplied.");restored=null;ticks=0;initial=0;
                        }
                        shieldRecovery=new BattleShipModel.ShieldConfig(restored,ticks,initial,contribution,needsPower,item.optDouble("shield_activation_threshold",100.0));
                    }catch(IllegalArgumentException bad){limitations.add(name+": invalid shield parameters.");}
                }else limitations.add(name+": exact shield capacity / generation / recharge not supplied.");
            }else if(EnergyManager.engineFacility(name)){
                Double contribution=item.has("engine_evasion_pct")?item.optDouble("engine_evasion_pct",Double.NaN)/100:null;
                Double restored=item.has("engine_recovery_pct")?item.optDouble("engine_recovery_pct",Double.NaN)/100:null;
                if(contribution!=null||restored!=null){
                    try{
                        int ticks=restored!=null&&restored>0?reloadTicks:0,initial=restored!=null&&restored>0&&initialReload!=null?initialReload:0;
                        if(restored!=null&&restored>0&&(!item.has("reload_ticks")||initialReload==null)){
                            limitations.add(name+": exact engine reload not supplied.");restored=null;ticks=0;initial=0;
                        }
                        engineRecovery=new BattleShipModel.EngineConfig(contribution,restored,ticks,initial);
                    }catch(IllegalArgumentException bad){limitations.add(name+": invalid evasion parameters.");}
                }else limitations.add(name+": exact engine evasion contribution/recovery unknown.");
            }else if(EnergyManager.antiTeleportFacility(name)){
                limitations.add(name+": anti-teleport recharge depends on power, exact effect timing not modeled.");
            }else if(reloadTicks>0 && cooldownTicks>=0) {
                if(!item.has("reload_ticks") && timer!=null)
                    limitations.add(name+": reload timer is catalogued without a room-level scope; per-level applicability is unverified.");
                Integer travel=item.has("projectile_travel_ticks")?item.optInt("projectile_travel_ticks",-1):null;
                Double hitChance=item.has("hit_chance")?item.optDouble("hit_chance",-1):null;
                if(travel!=null && travel<0)travel=null; if(hitChance!=null && (hitChance<0 || hitChance>1))hitChance=null;
                weapon=new BattleShipModel.Weapon(reloadTicks,cooldownTicks,damage>=0?damage:null,travel,hitChance,
                        item.optString("damage_type",""),initialReload,hullDamage>=0?hullDamage:null,
                        shieldDamage>=0?shieldDamage:null,bypassShield,apDamage>=0?apDamage:null);
            } else if (isWeaponName(name)) limitations.add(name+": exact reload timer отсутствует; оружейный цикл пропущен.");
            if (weapon!=null && damage<0 && hullDamage<0 && shieldDamage<0 && apDamage<0)
                limitations.add(name+": damage profile is empty.");
            if (weapon!=null && (weapon.travelTicks==null || weapon.hitChance==null)) limitations.add(name+": projectile travel ticks / hit chance не заданы; попадание не рассчитывается.");
            if (weapon!=null && weapon.initialReloadTicks==null) limitations.add(name+": initial reload state не задан; первое firing event заблокировано.");
            if (hp==null) limitations.add(name+": HP не задано; уничтожение этого отсека не рассчитывается.");
            ArmorData armorData=adjacentArmor(item,placements);
            if(armorData.blocks>0 && armorData.protectionPerBlock==null)
                limitations.add(name+": adjacent Armor blocks found, but per-block protection is unknown (only Lv16=22 is user-confirmed).");
            List<BattleShipModel.AiRow> roomAi=new ArrayList<>();
            boolean exactBinding=false;
            if(aiScript!=null)for(int ai=0;ai<aiScript.length();ai++){
                JSONObject row=aiScript.optJSONObject(ai);
                if(RoomIdentity.hasBinding(row)&&RoomIdentity.matches(row,item,layoutId,instanceCounts)
                        &&!row.optString("condition_code").trim().isEmpty()&&!row.optString("action_code").trim().isEmpty())exactBinding=true;
            }
            if (aiScript!=null) for (int ai=0;ai<aiScript.length();ai++) {
                JSONObject row=aiScript.optJSONObject(ai); if(row==null)continue;
                int aiLevel=row.optInt("room_level",0);
                if(!RoomIdentity.matches(row,item,layoutId,instanceCounts))continue;
                if(exactBinding&&!RoomIdentity.hasBinding(row)){boundAi[ai]=true;continue;}
                try { roomAi.add(new BattleShipModel.AiRow(ai,aiLevel,row.optString("condition_code",""),row.optString("action_code","")));boundAi[ai]=true; }
                catch(IllegalArgumentException invalid) { limitations.add(name+": некорректная AI row #"+(ai+1)); }
            }
            JSONArray repairStats=item.optJSONArray("repair_stats");
            if(item.has(CrewRoomPlacement.KEY)||repairStats!=null){
                try{
                    double[] stats=CrewRoomPlacement.stats(item,crewCounts);
                    if(stats==null){CrewRoomPlacement.validateCapacity(item,repairStats.length(),0);stats=new double[repairStats.length()];for(int rs=0;rs<stats.length;rs++)stats[rs]=repairStats.optDouble(rs,Double.NaN);}
                    Double coef=item.has("repair_hp_per_tick_per_stat")?item.optDouble("repair_hp_per_tick_per_stat",Double.NaN):null;
                    repair=new BattleShipModel.RepairConfig(stats,coef);
                }catch(IllegalArgumentException bad){limitations.add(name+": repair not modeled — "+bad.getMessage());}
            }
            Double reloadBonus=null;
            if(item.has("crew_reload_stat_sum")){
                try{
                    Object raw=item.opt("crew_reload_stat_sum");
                    if(!(raw instanceof Number))throw new IllegalArgumentException("Invalid sum");
                    reloadBonus=((Number)raw).doubleValue();
                    EnergyManager.crewReloadMultiplier(reloadBonus);
                    JSONArray assigned=CrewRoomPlacement.validateAssignment(item,crewCounts);
                    if(assigned!=null){if(assigned.length()==0&&reloadBonus>0)throw new IllegalArgumentException("No stationary crew.");}
                }catch(IllegalArgumentException bad){reloadBonus=null;limitations.add(name+": crew reload stat sum invalid; no bonus applied.");}
            }
            try {
                rooms.add(new BattleShipModel.Room(id,name,item.optString("type",""),level,x,y,
                        item.optInt("width",0),item.optInt("height",0),requested,priority,generator,hp,maxHp,maxPower,
                        armorData.blocks,armorData.protectionPerBlock,item.optString("target_room_id",""),weapon,roomAi,android,repair,shieldRecovery,engineRecovery,reloadBonus));
            } catch (IllegalArgumentException error) { limitations.add(name+": "+error.getMessage()); }
        }
        for(int i=0;i<boundAi.length;i++)if(!boundAi[i])limitations.add("AI row #"+(i+1)+": нет точного совпадения установленного отсека и уровня/экземпляра.");
        if (rooms.isEmpty()) limitations.add("В макете нет пригодных для симуляции отсеков.");
        return new Result(new BattleShipModel(shipId,snapshot.optString("name","Ship"),rooms,flags,hullHp,shield,evasion),limitations);
    }
    private static EnergyManager.AndroidRole androidRole(String raw){
        try{return EnergyManager.AndroidRole.valueOf(raw);}catch(IllegalArgumentException invalid){return EnergyManager.AndroidRole.UNKNOWN;}
    }
    private static boolean isArmorPlacement(String name) {
        String n=name.toLowerCase(Locale.ROOT);
        return n.contains("armor") || n.contains("armour") || n.contains("брон");
    }

    private static ArmorData adjacentArmor(JSONObject target,JSONArray placements) {
        int x=target.optInt("x",0),y=target.optInt("y",0),w=target.optInt("width",0),h=target.optInt("height",0);
        if(w<=0 || h<=0)return new ArmorData(null,null);
        int blocks=0; boolean allLevel16=true, invalidArmorGeometry=false;
        for(int i=0;i<placements.length();i++) {
            JSONObject armor=placements.optJSONObject(i); if(armor==null)continue;
            String name=armor.optString("name","")+" "+armor.optString("type","");
            if(!isArmorPlacement(name))continue;
            int ax=armor.optInt("x",0),ay=armor.optInt("y",0),aw=armor.optInt("width",0),ah=armor.optInt("height",0);
            if(aw<=0 || ah<=0) { invalidArmorGeometry=true; continue; }
            int overlap=0;
            if(ax+aw==x || x+w==ax) overlap=Math.max(0,Math.min(y+h,ay+ah)-Math.max(y,ay));
            else if(ay+ah==y || y+h==ay) overlap=Math.max(0,Math.min(x+w,ax+aw)-Math.max(x,ax));
            if(overlap>0) { blocks+=overlap; if(armor.optInt("level",0)!=16)allLevel16=false; }
        }
        if(invalidArmorGeometry)return new ArmorData(null,null);
        if(blocks==0)return new ArmorData(0,0.0);
        return new ArmorData(blocks,allLevel16?22.0:null);
    }
    private static final class ArmorData {
        final Integer blocks; final Double protectionPerBlock;
        ArmorData(Integer blocks,Double protectionPerBlock){this.blocks=blocks;this.protectionPerBlock=protectionPerBlock;}
    }

    private void loadEnergy(Context context) {
        try {
            JSONObject root=new JSONObject(readAsset(context,"room-energy-snapshot.json")); JSONArray rows=root.optJSONArray("records");
            if (rows==null) return;
            for (int i=0;i<rows.length();i++) { JSONObject row=rows.optJSONObject(i); if(row==null)continue;
                JSONArray levels=row.optJSONArray("levels"); if(levels==null)continue;
                for(int j=0;j<levels.length();j++) energy.put(key(row.optString("name"),levels.optInt(j)),
                        new Energy(row.optInt("power"),row.optString("role"),row.optString("source")));
            }
        } catch(Exception ignored) { }
    }
    private void loadTimers(Context context) {
        try {
            JSONObject root=new JSONObject(readAsset(context,"room-catalog-snapshot.json")); JSONArray rows=root.optJSONArray("records");
            if(rows==null)return;
            for(int i=0;i<rows.length();i++) { JSONObject row=rows.optJSONObject(i); if(row==null)continue;
                String section=row.optString("section",""); String values=row.optString("values","");
                if(!section.equals("Оружие и атакующие системы"))continue;
                Double reload=parseSeconds(values,"Reload Time="); Double cooldown=parseSeconds(values,"Room Cooldown=");
                if(reload!=null && reload>0) timers.put(row.optString("room","").toLowerCase(Locale.ROOT),
                        new Timer((int)Math.round(reload*ShipBattleEngineTicks.VALUE),cooldown==null?0:(int)Math.round(cooldown*ShipBattleEngineTicks.VALUE)));
            }
        } catch(Exception ignored) { }
    }
    private static Double parseSeconds(String text,String key) {
        int start=text.indexOf(key); if(start<0)return null; int end=text.indexOf(';',start); if(end<0)end=text.length();
        Matcher matcher=NUMBER.matcher(text.substring(start+key.length(),end)); if(!matcher.find())return null;
        try{return Double.parseDouble(matcher.group(1).replace(',','.'));}catch(NumberFormatException error){return null;}
    }
    private static boolean isWeaponName(String name) {
        String n=name.toLowerCase(Locale.ROOT);
        return n.contains("cannon")||n.contains("laser")||n.contains("bolter")||n.contains("railgun")||n.contains("coilgun")
                ||n.contains("phaser")||n.contains("disruptor")||n.contains("irradiator")||n.contains("launcher")||n.contains("blaster");
    }
    private static String key(String name,int level){return name.trim().toLowerCase(Locale.ROOT)+"#"+level;}
    private static String readAsset(Context context,String name)throws Exception {
        try(InputStream in=context.getAssets().open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192];int count;while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
    private static final class Energy { final int power; final String role,source; Energy(int p,String r,String s){power=p;role=r;source=s;} }
    private static final class Timer { final int reloadTicks,cooldownTicks; Timer(int r,int c){reloadTicks=r;cooldownTicks=c;} }
    private static final class ShipBattleEngineTicks { static final int VALUE=40; }
}
