package com.blacklotos0.pixelstarships;
import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import com.blacklotos0.pixelstarships.core.ResearchLab;
import com.blacklotos0.pixelstarships.data.ai.BattleEvidenceStore;
import com.blacklotos0.pixelstarships.data.ai.ResearchLabStore;
import com.blacklotos0.pixelstarships.data.ai.AiScenarioTools;
import org.json.*;
import java.util.*;
import java.util.function.Supplier;
import java.util.function.Consumer;

/** Local journal with user-entered hypotheses and observations, never mutates catalogue semantics. */
final class AiResearchController {
    private final Activity activity;private final AppPreferencesStore prefs;private final Supplier<String> profile;
    private final Supplier<JSONArray> script;private final Consumer<String> status;
    AiResearchController(Activity activity,AppPreferencesStore prefs,Supplier<String> profile,Supplier<JSONArray> script,Consumer<String> status){
        this.activity=activity;this.prefs=prefs;this.profile=profile;this.script=script;this.status=status;
    }
    private String key(String p){return prefs.profileKey(p,"research_lab_v1");}
    private ResearchLab.Journal load(String p)throws JSONException{return ResearchLabStore.decode(prefs.getString("user_ship_profiles",key(p),""));}
    private void save(String p,ResearchLab.Journal j)throws JSONException{
        if(!p.equals(profile.get()))throw new IllegalArgumentException("Профиль изменился.");
        prefs.putString("user_ship_profiles",key(p),ResearchLabStore.encode(j));
    }
    void show(){
        String p=profile.get();
        try{
            ResearchLab.Journal j=load(p);List<ResearchLab.Experiment> list=new ArrayList<>(j.experiments);Collections.reverse(list);
            String[] labels=new String[list.size()];for(int i=0;i<labels.length;i++){ResearchLab.Experiment e=list.get(i);ResearchLab.Summary s=j.summarize(e.id,e.revision);
                labels[i]="v"+e.revision+" • "+e.hypothesis+" • наблюдений "+s.evidenceCount+(s.conflictingDirectObservations?" ⚠ противоречие":"");}
            AlertDialog.Builder dialog=new AlertDialog.Builder(activity).setTitle("Локальная лаборатория ИИ")
                    .setNegativeButton("Закрыть",null).setPositiveButton("Новый эксперимент",(d,w)->newExperiment(p,null));
            if(list.isEmpty())dialog.setMessage("Журнал пуст. Создайте проверку для строки текущего сценария. Наблюдения не изменяют каталог автоматически.");
            else dialog.setItems(labels,(d,index)->details(p,list.get(index)));
            dialog.show();
        }catch(Exception error){status.accept("Журнал не прочитан, данные не перезаписаны: "+error.getMessage());}
    }
    private LinearLayout page(ScrollView scroll){
        LinearLayout page=new LinearLayout(activity);page.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(12*activity.getResources().getDisplayMetrics().density);page.setPadding(pad,0,pad,pad);scroll.addView(page);return page;
    }
    private EditText text(LinearLayout page,String hint,String value){
        TextView label=new TextView(activity);label.setText(hint);page.addView(label);
        EditText field=new EditText(activity);field.setHint(hint);field.setText(value);page.addView(field);return field;
    }
    private Spinner spinner(LinearLayout page,String label,String[] values){
        TextView t=new TextView(activity);t.setText(label);page.addView(t);
        Spinner s=new Spinner(activity);s.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,values));page.addView(s);return s;
    }
    private void newExperiment(String p,ResearchLab.Experiment previous){
        JSONArray rows=script.get();String version;
        try{version=BattleEvidenceStore.scriptVersion(rows);}
        catch(Exception missing){status.accept("Сначала подготовьте сценарий с распознанными командами.");return;}
        if(previous!=null&&!version.equals(previous.scriptVersion)){status.accept("Версия сценария изменилась: создайте отдельный эксперимент.");return;}
        List<JSONObject> pool=new ArrayList<>();for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null)pool.add(r);}
        String[] labels=new String[pool.size()];for(int i=0;i<labels.length;i++)labels[i]=AiScenarioTools.label(pool.get(i));
        ScrollView scroll=new ScrollView(activity);LinearLayout page=page(scroll);
        Spinner row=spinner(page,"Команда для проверки",labels);
        EditText hypothesis=text(page,"Гипотеза",previous==null?"Проверить, срабатывает ли выбранная пара при заданном состоянии.":previous.hypothesis);
        EditText context=text(page,"Контекст: отсек, уровень, корабль, условия",previous==null?"":previous.context);
        EditText state=text(page,"Точное состояние перед проверкой",previous==null?"":previous.plan.get(0).testState);
        EditText expected=text(page,"Какое наблюдение подтвердит или опровергнет гипотезу?",previous==null?"":previous.plan.get(0).expectedObservation);
        if(previous!=null)for(int i=0;i<pool.size();i++)if(pool.get(i).optString("condition_code").equals(previous.plan.get(0).condition.split(" ")[0])&&
                pool.get(i).optString("action_code").equals(previous.plan.get(0).action.split(" ")[0]))row.setSelection(i);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(previous==null?"План эксперимента":"Новая версия плана").setView(scroll)
            .setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                if(!p.equals(profile.get())||!version.equals(BattleEvidenceStore.scriptVersion(script.get())))throw new IllegalArgumentException("Сценарий изменился.");
                JSONObject selected=pool.get(row.getSelectedItemPosition());
                ResearchLab.Step step=new ResearchLab.Step(selected.optString("condition_code")+" "+selected.optString("condition_name"),
                    selected.optString("action_code")+" "+selected.optString("action_name"),state.getText().toString(),expected.getText().toString());
                ResearchLab.Experiment e=new ResearchLab.Experiment(previous==null?ResearchLab.newId():previous.id,previous==null?1:previous.revision+1,
                    System.currentTimeMillis(),p,version,hypothesis.getText().toString(),context.getText().toString(),Collections.singletonList(step));
                save(p,load(p).appendExperiment(e));dialog.dismiss();details(p,e);
            }catch(Exception error){expected.setError(error.getMessage());}
        }));dialog.show();
    }
    private void details(String p,ResearchLab.Experiment e){
        try{
            ResearchLab.Journal j=load(p);ResearchLab.Summary s=j.summarize(e.id,e.revision);
            StringBuilder report=new StringBuilder("Гипотеза: "+e.hypothesis+"\nКонтекст: "+e.context+"\nВерсия плана: "+e.revision+
                "\nНаблюдения: "+s.evidenceCount+"; прямых: "+s.directCount+"; симуляций: "+s.simulationCount+"; внешних сообщений: "+s.externalCount+
                "\nПоддерживают "+s.directSupports+", противоречат "+s.directContradicts+", неопределённые "+s.directInconclusive+
                (s.conflictingDirectObservations?"\n⚠ Прямые наблюдения противоречат друг другу. Нужен дополнительный опыт.":"")+
                "\nСтатус источников указан пользователем, не является автоматическим доказательством.\n\n");
            for(ResearchLab.Step step:e.plan)report.append(step.condition).append(" → ").append(step.action).append("\nСостояние: ").append(step.testState).append("\nОжидаемое: ").append(step.expectedObservation).append("\n\n");
            int shown=0;for(ResearchLab.Observation o:j.observations)if(o.experimentId.equals(e.id)&&o.experimentRevision==e.revision&&j.latestObservation(o.id)==o){
                if(shown++>=30)continue;report.append(o.source).append(" • ").append(o.confidence).append(" • ").append(o.result).append("\n").append(o.observedResult).append("\nИсточник: ").append(o.sourceReference).append("\n\n");}
            if(shown>30)report.append("Ещё наблюдений: ").append(shown-30);
            AlertDialog.Builder dialog=new AlertDialog.Builder(activity).setTitle("Эксперимент").setMessage(report.toString())
                .setNegativeButton("Назад",(d,w)->show()).setPositiveButton("Записать наблюдение",(d,w)->observation(p,e));
            if(j.latestExperiment(e.id)==e||j.latestExperiment(e.id).revision==e.revision)
                dialog.setNeutralButton("Версия плана",(d,w)->newExperiment(p,e));
            dialog.show();
        }catch(Exception error){status.accept("Не удалось прочитать эксперимент.");}
    }
    private void observation(String p,ResearchLab.Experiment e){
        ScrollView scroll=new ScrollView(activity);LinearLayout page=page(scroll);
        EditText observed=text(page,"Что реально наблюдали?","");
        Spinner source=spinner(page,"Источник",new String[]{"Личное наблюдение","Скриншот","Повтор","Внешнее сообщение","Симуляция","Другое"});
        EditText reference=text(page,"Ссылка, время или описание доказательства","");
        Spinner confidence=spinner(page,"Уверенность",new String[]{"Низкая","Средняя","Высокая","Неизвестна"});confidence.setSelection(3);
        Spinner result=spinner(page,"Интерпретация",new String[]{"Поддерживает","Противоречит","Неопределённо"});result.setSelection(2);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Наблюдение").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                ResearchLab.Observation o=new ResearchLab.Observation(ResearchLab.newId(),1,System.currentTimeMillis(),e.id,e.revision,
                    observed.getText().toString(),ResearchLab.SourceKind.values()[source.getSelectedItemPosition()],reference.getText().toString(),
                    ResearchLab.Confidence.values()[confidence.getSelectedItemPosition()],ResearchLab.Result.values()[result.getSelectedItemPosition()]);
                save(p,load(p).appendObservation(o));dialog.dismiss();details(p,e);
            }catch(Exception error){reference.setError(error.getMessage());}
        }));dialog.show();
    }
}
