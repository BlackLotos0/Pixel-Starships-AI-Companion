package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import com.blacklotos0.pixelstarships.core.CrewDesign;
import com.blacklotos0.pixelstarships.data.ai.AiScenarioTools;
import com.blacklotos0.pixelstarships.data.ai.CrewAiStore;
import com.blacklotos0.pixelstarships.data.ai.BoardingAiRules;
import java.util.*;
import java.util.function.Supplier;
import org.json.*;

/** Profile-scoped individual crew AI editor. It validates catalogue strings, not game execution semantics. */
final class CrewAiWorkbench {
    private final Activity activity;
    private final Supplier<String> profile;
    private final Supplier<Map<String,JSONObject>> conditions,actions;
    private final Supplier<Set<String>> research;
    private final CrewAiStore store;
    CrewAiWorkbench(Activity activity,AppPreferencesStore prefs,Supplier<String> profile,
                    Supplier<Map<String,JSONObject>> conditions,Supplier<Map<String,JSONObject>> actions,
                    Supplier<Set<String>> research) {
        this.activity=activity;this.profile=profile;this.conditions=conditions;this.actions=actions;this.research=research;
        store=new CrewAiStore(new CrewAiStore.Backend(){
            public String read(String p){return prefs.getString("user_ship_profiles",prefs.profileKey(p,"individual_crew_ai"),"");}
            public void write(String p,String value){prefs.putString("user_ship_profiles",prefs.profileKey(p,"individual_crew_ai"),value);}
        });
    }
    void show(){show(null);}
    void show(CrewDesign selected){
        String p=profile.get();
        try{
            List<CrewAiStore.Member> members=store.list(p);LinearLayout root=column();
            text(root,"Профиль: "+p+"\nЛокальные экземпляры. Одинаковые персонажи могут иметь разные имена и отдельные строки ИИ.");
            if(selected!=null)button(root,"Добавить "+selected.getDisplayName(),()->name("Имя нового экземпляра",selected.getDisplayName(),alias->{requireProfile(p);store.create(p,selected.getId(),selected.getDisplayName(),alias);refreshRoster(p,selected);}));
            else text(root,"Добавляйте экземпляры из карточки персонажа в официальном каталоге.");
            if(members.isEmpty())text(root,"Пока нет экземпляров экипажа.");
            AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Индивидуальный ИИ экипажа").setView(scroll(root)).setNegativeButton("Закрыть",null).create();
            for(CrewAiStore.Member m:members)button(root,m.alias+" — "+m.characterName+" · "+m.rows().length()+" строк",()->{dialog.dismiss();edit(p,m,selected);});
            // Retain a handle so adding another instance can refresh the list without stacking windows.
            rosterDialog=dialog;dialog.show();
        }catch(Exception e){error(e);}
    }
    private AlertDialog rosterDialog;
    private void refreshRoster(String p,CrewDesign selected)throws JSONException{requireProfile(p);if(rosterDialog!=null)rosterDialog.dismiss();show(selected);}
    private void edit(String p,CrewAiStore.Member member,CrewDesign selected)throws JSONException{
        requireProfile(p);JSONArray initial=member.rows();List<JSONObject> draft=new ArrayList<>();
        for(int i=0;i<initial.length();i++)draft.add(initial.getJSONObject(i));
        LinearLayout root=column(),rows=column();
        text(root,member.characterName+" · "+member.alias+"\nПорядок строк сохраняется. Совместимость команд именно с экипажем, истинность условий и поведение игровых тиков не подтверждены.");
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("ИИ: "+member.alias).setView(scroll(root)).setNegativeButton("Закрыть без сохранения",null).create();
        final Runnable[] rerender={null};
        Runnable render=()->{
            rows.removeAllViews();
            for(int i=0;i<draft.size();i++){final int j=i; JSONObject row=draft.get(i);
                text(rows,(j+1)+". "+AiScenarioTools.label(row));
                LinearLayout controls=new LinearLayout(activity);controls.setOrientation(LinearLayout.HORIZONTAL);rows.addView(controls);
                button(controls,"↑",()->{if(j>0){Collections.swap(draft,j,j-1);rerender[0].run();}});
                button(controls,"↓",()->{if(j+1<draft.size()){Collections.swap(draft,j,j+1);rerender[0].run();}});
                button(controls,"Изменить",()->pair(p,next->{draft.set(j,next);rerender[0].run();}));
                button(controls,"−",()->{draft.remove(j);rerender[0].run();});
            }
        };
        rerender[0]=render;
        root.addView(rows);
        button(root,"Добавить строку",()->{if(draft.size()>=AiScenarioTools.MAX_IMPORT_ROWS)throw new IllegalArgumentException("Лимит редактора 50 строк");pair(p,next->{draft.add(next);render.run();});});
        button(root,"Добавить правило антиабордажника",()->{
            requireProfile(p);
            if(draft.size()>=AiScenarioTools.MAX_IMPORT_ROWS)throw new IllegalArgumentException("Лимит редактора 50 строк");
            JSONObject row=BoardingAiRules.candidate(BoardingAiRules.Role.ANTI_BOARDER_CREW,conditions.get(),actions.get(),research.get());
            for(JSONObject item:draft)if(row.optString("condition_code").equals(item.optString("condition_code"))&&
                row.optString("action_code").equals(item.optString("action_code")))return;
            draft.add(row);render.run();
        });
        button(root,"Сохранить порядок",()->{requireProfile(p);JSONArray output=new JSONArray();for(JSONObject row:draft)output.put(row);store.replaceRows(p,member.instanceId,output,conditions.get(),actions.get(),research.get());dialog.dismiss();show(selected);});
        button(root,"Repair: "+(member.repairStat==null?"не задан":member.repairStat)+" — изменить",()->name("Фактический Repair (пусто = неизвестно)",member.repairStat==null?"":String.valueOf(member.repairStat),value->{
            requireProfile(p);String raw=value.trim().replace(',','.');store.setRepairStat(p,member.instanceId,raw.isEmpty()?null:Double.parseDouble(raw));dialog.dismiss();show(selected);
        }));
        button(root,"Переименовать экземпляр",()->name("Имя экземпляра",member.alias,alias->{requireProfile(p);store.rename(p,member.instanceId,alias);dialog.dismiss();show(selected);}));
        button(root,"Удалить экземпляр",()->new AlertDialog.Builder(activity).setTitle("Удалить "+member.alias+"?").setMessage("Будут удалены локальные строки ИИ этого экземпляра.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->run(()->{requireProfile(p);store.remove(p,member.instanceId);dialog.dismiss();show(selected);})).show());
        render.run();dialog.show();
    }
    private void pair(String p,RowChoice done){
        requireProfile(p);Map<String,JSONObject> c=conditions.get(),a=actions.get();
        if(c==null||c.isEmpty()||a==null||a.isEmpty())throw new IllegalArgumentException("Каталог ИИ ещё не загружен");
        choose("Условие — точная строка каталога",c,condition->choose("Действие — точная строка каталога",a,action->{
            requireProfile(p);JSONArray raw=new JSONArray().put(new JSONObject().put("condition_code",condition.getString("id")).put("action_code",action.getString("id")));
            JSONArray normalized=AiScenarioTools.prepareImport(raw.toString(),c,a,research.get());done.accept(normalized.getJSONObject(0));
        }));
    }
    private void choose(String title,Map<String,JSONObject> entries,RowChoice chosen){
        LinearLayout root=column();EditText search=new EditText(activity);search.setSingleLine(true);search.setHint("Поиск по названию");root.addView(search);
        ListView list=new ListView(activity);root.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
        List<JSONObject> visible=new ArrayList<>();List<String> labels=new ArrayList<>();
        ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_list_item_1,labels);list.setAdapter(adapter);
        Runnable refresh=()->{String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);visible.clear();labels.clear();
            for(Map.Entry<String,JSONObject> item:entries.entrySet()){
                JSONObject entry=item.getValue();String label=item.getKey();
                if(label.toLowerCase(Locale.ROOT).contains(q)||entry.optString("name_en").toLowerCase(Locale.ROOT).contains(q)||
                        entry.optString("name_ru").toLowerCase(Locale.ROOT).contains(q)){visible.add(entry);labels.add(label);}
            }adapter.notifyDataSetChanged();};
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){} public void onTextChanged(CharSequence s,int a,int b,int c){refresh.run();}public void afterTextChanged(Editable e){}});
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(title).setView(root).setNegativeButton("Отмена",null).create();
        list.setOnItemClickListener((parent,view,pos,id)->run(()->{JSONObject item=visible.get(pos);dialog.dismiss();chosen.accept(item);}));
        refresh.run();dialog.show();
    }
    private void requireProfile(String p){if(!Objects.equals(p,profile.get()))throw new IllegalStateException("Профиль изменился; откройте редактор заново");}
    private interface Checked{void run()throws Exception;}
    private interface RowChoice{void accept(JSONObject row)throws Exception;}
    private interface NameChoice{void accept(String name)throws Exception;}
    private void name(String title,String initial,NameChoice done){EditText field=new EditText(activity);field.setSingleLine(true);field.setText(initial);new AlertDialog.Builder(activity).setTitle(title).setView(field).setNegativeButton("Отмена",null).setPositiveButton("OK",(d,w)->run(()->done.accept(field.getText().toString()))).show();}
    private void run(Checked c){try{c.run();}catch(Exception e){error(e);}}
    private void error(Exception e){new AlertDialog.Builder(activity).setTitle("Не удалось выполнить действие").setMessage(e.getMessage()==null?"Неизвестная ошибка":e.getMessage()).setPositiveButton("OK",null).show();}
    private LinearLayout column(){LinearLayout root=new LinearLayout(activity);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(8),dp(12),dp(8));return root;}
    private ScrollView scroll(LinearLayout root){ScrollView view=new ScrollView(activity);view.addView(root);return view;}
    private void text(LinearLayout root,String value){TextView t=new TextView(activity);t.setText(value);t.setPadding(0,dp(5),0,dp(5));root.addView(t);}
    private void button(LinearLayout root,String label,Checked click){Button b=new Button(activity);b.setText(label);b.setOnClickListener(v->run(click));root.addView(b);}
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
}
