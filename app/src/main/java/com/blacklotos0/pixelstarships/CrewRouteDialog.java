package com.blacklotos0.pixelstarships;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.*;
import com.blacklotos0.pixelstarships.core.CrewRoutePlanner;
import com.blacklotos0.pixelstarships.core.CrewTransferPlan;
import org.json.*;
import java.util.*;

/** Interactive route and conditional repair arrival report for the active layout. */
final class CrewRouteDialog {
    private CrewRouteDialog(){}
    static void show(MainActivity host,JSONObject ship,java.util.function.Consumer<CrewTransferPlan> onPlan){
        try{
            if(ship==null)throw new IllegalArgumentException("Сначала создайте или загрузите макет корабля.");
            JSONArray raw=ship.optJSONArray("rooms");
            if(raw==null||raw.length()<1)throw new IllegalArgumentException("Нет установленных отсеков.");
            int cols=ship.optInt("columns",0),rows=ship.optInt("rows",0);
            String mask=ship.optString("mask","");
            List<CrewRoutePlanner.Room> rooms=new ArrayList<>();List<String> labels=new ArrayList<>();
            int skipped=0;
            for(int i=0;i<raw.length();i++){
                JSONObject r=raw.optJSONObject(i);if(r==null){skipped++;continue;}
                String n=r.optString("name",""),type=r.optString("type","");
                String tag=(n+" "+type).toLowerCase(Locale.ROOT);
                if(tag.contains("armor")||tag.contains("armour")||tag.contains("брон")||tag.contains("service vent")||tag.contains("вентиляц"))continue;
                boolean lift=tag.contains("lift")||tag.contains("elevator")||tag.contains("лифт");
                int x=r.optInt("x",-1),y=r.optInt("y",-1),w=r.optInt("width",0),h=r.optInt("height",0);
                if(n.isEmpty()||x<0||y<0||w<1||h<1){skipped++;continue;}
                JSONArray members=r.optJSONArray(CrewRoomPlacement.KEY);
                Integer occupied=members==null?null:members.length();
                if(r.has("android_occupied"))occupied=r.optInt("android_occupied",-1);
                if(occupied!=null&&(occupied<0||occupied>w))occupied=null;
                Double hp=r.has("hp")?r.optDouble("hp",Double.NaN):null,maxHp=r.has("max_hp")?r.optDouble("max_hp",Double.NaN):null;
                if(hp!=null&&(!Double.isFinite(hp)||hp<0))hp=null;
                if(maxHp!=null&&(!Double.isFinite(maxHp)||maxHp<=0))maxHp=null;
                rooms.add(new CrewRoutePlanner.Room("room"+i,n,x,y,w,h,Math.max(0,r.optInt("level",0)),lift,occupied,hp,maxHp));
                labels.add(n+" ("+x+","+y+")"+(occupied==null?" • места ?":" • "+occupied+"/"+w));
            }
            if(rooms.isEmpty())throw new IllegalArgumentException("Нет отсеков с точной геометрией.");
            CrewRoutePlanner planner=new CrewRoutePlanner(cols,rows,mask,rooms);
            LinearLayout root=new LinearLayout(host);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(host.dp(14),host.dp(6),host.dp(14),host.dp(8));
            TextView note=new TextView(host);note.setText("Модель маршрута: нижний ряд отсека — пол; вертикальный переход только через лифт. Начало/конец — средняя клетка комнаты. "+(mask.isEmpty()?"Форма корпуса неизвестна. ":"")+
                (skipped>0?"Отсеков без геометрии: "+skipped+". ":"")+"Укажите измеренные скорости для времени; без них будут только клетки. Точный игровой навигатор и движение в бою не моделируются.");root.addView(note);
            host.addHeading(root,"Начальный отсек");
            Spinner start=new Spinner(host);start.setContentDescription("Начальный отсек маршрута");start.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,labels));root.addView(start);
            host.addHeading(root,"Цель");
            List<String> targets=new ArrayList<>();targets.add("Сравнить все отсеки");targets.addAll(labels);
            Spinner target=new Spinner(host);target.setContentDescription("Целевой отсек маршрута");target.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,targets));root.addView(target);
            EditText walk=field(host,root,"Walking Speed (клеток/с)"),run=field(host,root,"Running Speed (клеток/с)"),
                stamina=field(host,root,"Текущая выносливость"),drain=field(host,root,"Расход выносливости/с бега"),
                repair=field(host,root,"Ремонт HP/с без боя (если измерено)");
            EditText lifts=new EditText(host);lifts.setSingleLine(true);lifts.setHint("Скорость лифтов по уровню: 1=0.8; 2=1.1");root.addView(lifts);
            TextView report=new TextView(host);report.setTextIsSelectable(true);report.setPadding(0,host.dp(8),0,host.dp(8));
            Button calc=host.addButton(root,"Рассчитать маршруты и время");
            final java.util.concurrent.atomic.AtomicReference<List<CrewRoutePlanner.Route>> last=new java.util.concurrent.atomic.AtomicReference<>();
            calc.setOnClickListener(v->{
                last.set(null);
                try{
                    Map<Integer,Double> liftSpeeds=new HashMap<>();
                    String input=lifts.getText().toString().trim();
                    if(!input.isEmpty())for(String item:input.split(";")){
                        String[] pair=item.trim().split("=",2);
                        if(pair.length!=2||liftSpeeds.put(Integer.parseInt(pair[0].trim()),Double.parseDouble(pair[1].trim().replace(',','.')))!=null)
                            throw new IllegalArgumentException("Введите скорости лифтов в формате уровень=скорость.");
                    }
                    CrewRoutePlanner.Inputs inputs=new CrewRoutePlanner.Inputs(number(walk),number(run),number(stamina),number(drain),liftSpeeds,number(repair));
                    String source=rooms.get(start.getSelectedItemPosition()).id;
                    List<CrewRoutePlanner.Route> results=planner.routes(source,inputs);last.set(results);
                    String chosen=target.getSelectedItemPosition()>0?rooms.get(target.getSelectedItemPosition()-1).id:null;
                    List<CrewRoutePlanner.Route> ordered=new ArrayList<>(results);
                    ordered.sort(Comparator.comparingInt((CrewRoutePlanner.Route r)->!r.reachable?3:r.full()?2:r.arrivalSeconds==null?1:0)
                        .thenComparingDouble(r->r.arrivalSeconds==null?Double.POSITIVE_INFINITY:r.arrivalSeconds)
                        .thenComparingInt(r->r.walkCells+r.liftCells).thenComparing(r->r.destination.name));
                    StringBuilder out=new StringBuilder("Доступно по геометрии: ").append(results.stream().filter(r->r.reachable).count()).append('/').append(results.size()).append("\n");
                    int shown=0;for(CrewRoutePlanner.Route r:ordered){
                        if(chosen!=null&&!chosen.equals(r.destination.id)||chosen==null&&r.destination.id.equals(source))continue;
                        if(shown++>=60){out.append("… ещё маршруты. Выберите конкретную цель.");break;}
                        out.append("\n").append(r.destination.name).append(" (").append(r.destination.x).append(',').append(r.destination.y).append(")");
                        if(!r.reachable){out.append(" — нет маршрута\n");continue;}
                        out.append(" — горизонталь ").append(r.walkCells).append(", лифт ").append(r.liftCells).append(" клеток\n");
                        out.append("Путь: ").append(fmt(r.travelSeconds)).append(" с; запас выносливости: ").append(fmt(r.remainingStamina)).append("\n");
                        out.append("Места: ").append(r.freeSlots()==null?"неизвестно":r.freeSlots()).append('/').append(r.destination.width);
                        out.append(r.full()&&!r.destination.id.equals(source)?" • ждёт свободное место":" • прибытие: "+fmt(r.arrivalSeconds)+" с");
                        if(r.repairCompleteSeconds!=null)out.append("; ремонт до полного HP: ").append(fmt(r.repairCompleteSeconds)).append(" с (без боя)");
                        out.append('\n');
                        if(chosen!=null){
                            out.append("Путь по клеткам: ");int count=0;for(Integer p:r.path){if(count++>=100){out.append("…");break;}out.append('(').append(p%cols).append(',').append(p/cols).append(") ");}
                            out.append('\n');
                        }
                    }
                    report.setText(out.toString());
                }catch(Exception invalid){report.setText("Не удалось рассчитать: "+invalid.getMessage());}
            });
            if(onPlan!=null)host.addButton(root,"Запланировать переход в бою").setOnClickListener(v->{
                calc.performClick();
                try{
                    if(last.get()==null||target.getSelectedItemPosition()<1)throw new IllegalArgumentException("Выберите конкретную цель и задайте измеренные скорости по пути.");
                    CrewRoutePlanner.Room from=rooms.get(start.getSelectedItemPosition()),to=rooms.get(target.getSelectedItemPosition()-1);
                    if(from.id.equals(to.id))throw new IllegalArgumentException("Начальный и целевой отсеки совпадают.");
                    CrewRoutePlanner.Route route=null;
                    for(CrewRoutePlanner.Route r:last.get())if(r.destination.id.equals(to.id))route=r;
                    if(route==null||route.travelSeconds==null||!route.reachable)throw new IllegalArgumentException("Время пути не известно; заполните скорости и выносливость.");
                    final double travel=route.travelSeconds;
                    JSONObject sourceRoom=raw.getJSONObject(Integer.parseInt(from.id.substring(4))),targetRoom=raw.getJSONObject(Integer.parseInt(to.id.substring(4)));
                    JSONArray crew=sourceRoom.optJSONArray(CrewRoomPlacement.KEY),targetCrew=targetRoom.optJSONArray(CrewRoomPlacement.KEY);
                    if(crew==null||crew.length()==0||targetCrew==null)throw new IllegalArgumentException("В конструкторе укажите экипаж обоих отсеков (для пустого выберите 0 членов).");
                    List<JSONObject> members=new ArrayList<>();List<String> memberLabels=new ArrayList<>();
                    for(int j=0;j<crew.length();j++){JSONObject m=crew.optJSONObject(j);if(m!=null&&m.opt("repair_stat") instanceof Number){members.add(m);memberLabels.add(m.optString("alias")+" • Repair "+m.optDouble("repair_stat"));}}
                    if(members.isEmpty())throw new IllegalArgumentException("Укажите измеренный Repair члена экипажа.");
                    LinearLayout details=new LinearLayout(host);details.setOrientation(LinearLayout.VERTICAL);details.setPadding(host.dp(14),host.dp(6),host.dp(14),host.dp(8));
                    TextView info=new TextView(host);info.setText(from.name+" → "+to.name+" • путь "+fmt(travel)+" с. При заполнении цель ждёт освобождения места. Переход будет применён только к текущему макету.");details.addView(info);
                    Spinner member=new Spinner(host);member.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,memberLabels));details.addView(member);
                    EditText depart=field(host,details,"Отправление, секунда боя (пусто = 0)");
                    EditText sourceStat=field(host,details,"Его подходящий параметр ускорения в исходном отсеке");
                    EditText targetStat=field(host,details,"Его подходящий параметр ускорения в целевом отсеке");
                    new AlertDialog.Builder(host).setTitle("Переход одного члена экипажа").setView(details).setNegativeButton("Отмена",null)
                        .setPositiveButton("Добавить переход",(d,w)->{
                            try{
                                JSONObject m=members.get(member.getSelectedItemPosition());Double when=number(depart);
                                double seconds=when==null?0:when;if(seconds<0||seconds>1800||travel>1800)throw new IllegalArgumentException("Переход выходит за пределы модели 30 минут.");
                                CrewTransferPlan plan=new CrewTransferPlan(m.getString("instance_id"),battleId(sourceRoom),battleId(targetRoom),
                                    (int)Math.ceil(seconds*40),Math.max(1,(int)Math.ceil(travel*40)),m.getDouble("repair_stat"),number(sourceStat),number(targetStat));
                                onPlan.accept(plan);report.append("\nПереход добавлен к симуляции боя: "+m.optString("alias")+" → "+to.name+".\n");
                            }catch(Exception invalid){report.append("\nНе удалось добавить: "+invalid.getMessage());}
                        }).show();
                }catch(Exception invalid){report.setText("Переход не добавлен: "+invalid.getMessage());}
            });
            root.addView(report);ScrollView scroll=new ScrollView(host);scroll.addView(root);
            new AlertDialog.Builder(host).setTitle("Маршруты экипажа и время реакции").setView(scroll).setNegativeButton("Закрыть",null).show();
        }catch(Exception invalid){new AlertDialog.Builder(host).setTitle("Маршруты экипажа").setMessage(invalid.getMessage()).setPositiveButton("OK",null).show();}
    }
    private static String battleId(JSONObject room){return room.optString("id",room.optString("name").trim())+"@"+room.optInt("x")+","+room.optInt("y");}
    private static EditText field(Context context,LinearLayout root,String label){
        EditText input=new EditText(context);input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint(label);input.setContentDescription(label);root.addView(input);return input;
    }
    private static Double number(EditText input){String v=input.getText().toString().trim();return v.isEmpty()?null:Double.parseDouble(v.replace(',','.'));}
    private static String fmt(Double value){return value==null?"?":String.format(Locale.ROOT,"%.2f",value);}
}
