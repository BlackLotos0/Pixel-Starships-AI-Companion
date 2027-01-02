package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.data.ai.RoomIdentity;
import com.blacklotos0.pixelstarships.data.ai.BattleAiAssignments;
import com.blacklotos0.pixelstarships.data.ai.RoomAiSimulationSearch;

import android.widget.EditText;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.text.InputType;

import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.BattleContext;
import com.blacklotos0.pixelstarships.core.AiScriptAudit;
import com.blacklotos0.pixelstarships.core.EnergyBalanceCalculator;
import com.blacklotos0.pixelstarships.core.EnergyManager;
import com.blacklotos0.pixelstarships.core.ShipBattleEngine;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.SimulationResult;
import com.blacklotos0.pixelstarships.core.BattleSimulator.CrewPair;
import org.json.JSONArray;
import org.json.JSONObject;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns the crew comparison form and simulation invocation. */
final class SimulatorController {
    private final MainActivity host;
    private final Consumer<String> resultSink;
    private final BattleHistoryController historyController;
    private final AppPreferencesStore preferences;
    private final Supplier<String> rulesKeySupplier;
    private final Supplier<JSONObject> shipSnapshotSupplier;
    private final Supplier<JSONArray> aiScriptSupplier;
    private final Supplier<Set<String>> availableResearchSupplier;
    private final Supplier<com.blacklotos0.pixelstarships.core.CrewLearningModel> learningModelSupplier;
    private final Supplier<List<JSONObject>> shipSnapshotsSupplier;
    private final List<com.blacklotos0.pixelstarships.core.CrewTransferPlan> crewTransfers=new ArrayList<>();
    private String crewTransferSnapshot="",crewTransferProfile="";
    private Button clearCrewTransfers;
    private List<com.blacklotos0.pixelstarships.core.CrewTransferPlan> currentTransfers(JSONObject snapshot){
        if(snapshot==null||!CrewTransferSnapshot.signature(snapshot).equals(crewTransferSnapshot)||!activeProfile().equals(crewTransferProfile))return Collections.emptyList();
        return new ArrayList<>(crewTransfers);
    }
    private Spinner opponentShipSpinner;
    private EditText battleDurationInput;
    private Spinner specialPowerStateInput, ownShieldStateInput, ownCloakStateInput, enemyShieldStateInput, enemyCloakStateInput, armorFormulaInput;
    private Spinner ownHasCloakInput, enemyHasCloakInput, energyModelInput, energyPlannerInput, ownStrategyInput, enemyStrategyInput, missileEvasionInput, ownBoardingInput, enemyBoardingInput;
    private EditText ownBoardingRoomInput, enemyBoardingRoomInput;
    private EditText ownShieldPercentInput, enemyShieldPercentInput, ownHullHpInput, enemyHullHpInput, ownShieldHpInput, enemyShieldHpInput, ownShieldMaxInput, enemyShieldMaxInput, ownEvasionInput, enemyEvasionInput, ownEvasionMaxInput, enemyEvasionMaxInput;
    private final List<JSONObject> opponentShips = new ArrayList<>();
    private final java.util.concurrent.ExecutorService shipBattleExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private java.util.concurrent.Future<?> shipBattleTask;
    private long shipBattleGeneration;
    private Button shipBattleButton,modelComparisonButton,roomSearchButton;
    private AiEditorController roomSearchEditor;
    void setRoomSearchEditor(AiEditorController editor){roomSearchEditor=editor;}
    private android.app.AlertDialog roomSearchProgress;
    private Supplier<java.util.Map<String,JSONArray>> scenarioSnapshotsSupplier;
    void setScenarioSnapshotsSupplier(Supplier<java.util.Map<String,JSONArray>> supplier){scenarioSnapshotsSupplier=supplier;}
    private boolean closed;
    private java.util.concurrent.Future<?> crewBattleTask;
    private long crewGeneration;
    private Button crewCompareButton;
    private EditText crewInput;
    private EditText newCrewMemberInput;
    private LinearLayout rosterContainer;
    private final List<CrewCandidate> savedRoster = new ArrayList<>();
    private final Set<String> selectedRosterNames = new HashSet<>();
    private EditText attackInput;
    private EditText defenseInput;
    private EditText enemyAttackInput;
    private EditText enemyDefenseInput;

    SimulatorController(MainActivity host, AppPreferencesStore preferences,
                        BattleHistoryController historyController, Consumer<String> resultSink,
                        Supplier<String> rulesKeySupplier, Supplier<JSONObject> shipSnapshotSupplier,
                        Supplier<JSONArray> aiScriptSupplier, Supplier<Set<String>> availableResearchSupplier,
                        Supplier<com.blacklotos0.pixelstarships.core.CrewLearningModel> learningModelSupplier,
                        Supplier<List<JSONObject>> shipSnapshotsSupplier) {
        this.host = host; this.preferences = preferences;
        this.historyController = historyController; this.resultSink = resultSink;
        this.rulesKeySupplier = rulesKeySupplier;
        this.shipSnapshotSupplier = shipSnapshotSupplier;
        this.aiScriptSupplier = aiScriptSupplier;
        this.availableResearchSupplier = availableResearchSupplier;
        this.learningModelSupplier = learningModelSupplier;
        this.shipSnapshotsSupplier = shipSnapshotsSupplier;
    }

    void addBattleControls(LinearLayout page) {
        host.addHeading(page, "Боевая симуляция двух макетов");
        host.addButton(page,"Маршруты экипажа и время реакции").setOnClickListener(view->{
            JSONObject snapshot=shipSnapshotSupplier==null?null:shipSnapshotSupplier.get();
            CrewRouteDialog.show(host,snapshot,plan->{
                String fingerprint=CrewTransferSnapshot.signature(snapshot);
                if(!fingerprint.equals(crewTransferSnapshot)||!activeProfile().equals(crewTransferProfile)){crewTransfers.clear();crewTransferSnapshot=fingerprint;crewTransferProfile=activeProfile();}
                crewTransfers.removeIf(existing->existing.memberId.equals(plan.memberId));
                if(crewTransfers.size()>=100)throw new IllegalArgumentException("Слишком много переходов.");
                crewTransfers.add(plan);clearCrewTransfers.setText("Очистить переходы экипажа в бою ("+crewTransfers.size()+")");
                resultSink.accept("Переход экипажа учтён в следующей симуляции текущего макета.");
            });
        });
        clearCrewTransfers=host.addButton(page,"Очистить переходы экипажа в бою (0)");
        clearCrewTransfers.setOnClickListener(v->{crewTransfers.clear();crewTransferSnapshot="";crewTransferProfile="";clearCrewTransfers.setText("Очистить переходы экипажа в бою (0)");});
        TextView description = new TextView(host);
        description.setText("Первый корабль — текущий активный макет. Второй — отдельный сохранённый макет этого профиля.");
        page.addView(description);
        opponentShipSpinner = new Spinner(host);
        page.addView(opponentShipSpinner);
        battleDurationInput = host.addField(page, "Длительность боя (секунд)", "180", true);
        host.addHeading(page, "Состояние боя для условий AI (пустое/неизвестное не угадывается)");
        specialPowerStateInput = addBattleStateSpinner(page, "Special Power", new String[]{"Неизвестно", "Доступна", "Недоступна"});
        ownShieldStateInput = addBattleStateSpinner(page, "Ваш корабль: активный щит", new String[]{"Неизвестно", "Активен", "Не активен"});
        ownCloakStateInput = addBattleStateSpinner(page, "Ваш корабль: cloak активен сейчас", new String[]{"Неизвестно", "Активен", "Не активен"});
        ownHasCloakInput = addBattleStateSpinner(page, "На вашем корабле установлен Cloak room", new String[]{"Неизвестно", "Есть", "Нет"});
        enemyShieldStateInput = addBattleStateSpinner(page, "Противник: активный щит", new String[]{"Неизвестно", "Активен", "Не активен"});
        enemyCloakStateInput = addBattleStateSpinner(page, "У противника cloak активен сейчас", new String[]{"Неизвестно", "Активен", "Не активен"});
        enemyHasCloakInput = addBattleStateSpinner(page, "У противника установлен Cloak room", new String[]{"Неизвестно", "Есть", "Нет"});
        ownShieldPercentInput = host.addField(page, "Ваш щит: процент 0–100 (если известен)", "", true);
        enemyShieldPercentInput = host.addField(page, "Щит противника: процент 0–100 (если известен)", "", true);
        ownShieldHpInput = host.addField(page, "Ваш текущий Shield HP (если известен)", "", true);
        enemyShieldHpInput = host.addField(page, "Текущий Shield HP противника (если известен)", "", true);
        ownShieldMaxInput=host.addField(page,"Максимум щита A при всех включённых модулях (если известен)","",true);
        enemyShieldMaxInput=host.addField(page,"Максимум щита B при всех включённых модулях (если известен)","",true);
        ownEvasionInput=host.addField(page,"Текущее уклонение A, % (если известно)","",true);
        enemyEvasionInput=host.addField(page,"Текущее уклонение B, % (если известно)","",true);
        ownEvasionMaxInput=host.addField(page,"Максимум уклонения A, % (все двигатели включены)","",true);
        enemyEvasionMaxInput=host.addField(page,"Максимум уклонения B, % (все двигатели включены)","",true);
        ownHullHpInput = host.addField(page, "Ваш Hull HP (если известен)", "", true);
        enemyHullHpInput = host.addField(page, "Hull HP противника (если известен)", "", true);
        armorFormulaInput = addBattleStateSpinner(page, "Броня: применять формулу сообщества?", new String[]{"Нет — не рассчитывать System Damage по броне", "Да — применять приближение сообщества"});
        energyModelInput=addBattleStateSpinner(page,"Модель энергоменеджмента",new String[]{
            "Строгая: лимит игры 50, неизвестные формулы не угадывать",
            "Гипотеза: линейная генерация и зарядка, лимит 50",
            "Песочница: линейная гипотеза без лимита 50"});
        energyPlannerInput=addBattleStateSpinner(page,"AI-координатор энергобюджета",new String[]{
            "Автоматически подгонять запросы к доступной энергии",
            "Отключить для сравнения исходных AI"});
        String[] strategies={"По настроенным Priority","Ракетный билд","Дроновый билд","Прямой огонь","Пробой щита / ЭМИ + гамма"};
        ownStrategyInput=addBattleStateSpinner(page,"Стратегия вашего корабля",strategies);
        enemyStrategyInput=addBattleStateSpinner(page,"Стратегия противника",strategies);
        missileEvasionInput=addBattleStateSpinner(page,"Потеря уклонения после попадания ракеты",new String[]{
            "Неизвестно (точная механика не установлена)","Гипотеза: −5 процентных пунктов",
            "Гипотеза: −6 процентных пунктов","Гипотеза: −5% от оставшегося уклонения","Гипотеза: −6% от оставшегося уклонения"});
        String[] boarders={"Неизвестно","Нет вражеского экипажа","Только назначена цель, высадка не подтверждена",
            "Вражеский телепорт занят, на борту врагов нет","Враг уже на борту"};
        ownBoardingInput=addBattleStateSpinner(page,"Угроза абордажа вашего корабля",boarders);
        ownBoardingRoomInput=host.addField(page,"Отсек высадки на вашем корабле (x,y, если известен)","",false);
        enemyBoardingInput=addBattleStateSpinner(page,"Угроза абордажа корабля противника",boarders);
        enemyBoardingRoomInput=host.addField(page,"Отсек высадки у противника (x,y, если известен)","",false);
        shipBattleButton = host.addButton(page, "Запустить симуляцию двух кораблей");
        refreshOpponentShips();
        shipBattleButton.setOnClickListener(view -> runShipBattle());
        Button multiRoom=host.addButton(page,"Назначить AI каждому отсеку и запустить");
        multiRoom.setOnClickListener(view->chooseBattleAssignments());
        modelComparisonButton=host.addButton(page,"Сравнить сценарии по модели боя");
        modelComparisonButton.setOnClickListener(view->selectModelVariants());
        roomSearchButton=host.addButton(page,"100 симуляций ИИ отсека");
        roomSearchButton.setOnClickListener(view->selectRoomSearch());
    }

    private Spinner addBattleStateSpinner(LinearLayout page,String label,String[] options) {
        TextView caption=new TextView(host); caption.setText(label); page.addView(caption);
        Spinner spinner=new Spinner(host);
        spinner.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,options));
        page.addView(spinner); return spinner;
    }
    private static com.blacklotos0.pixelstarships.core.BattleShipModel.EvasionState evasionState(EditText current,EditText max){
        Double c=battlePercent(current),m=battlePercent(max);
        return new com.blacklotos0.pixelstarships.core.BattleShipModel.EvasionState(c==null?null:c/100,m==null?null:m/100);
    }
    private static Boolean battleTriState(Spinner spinner) {
        if(spinner==null || spinner.getSelectedItemPosition()==0)return null;
        return spinner.getSelectedItemPosition()==1;
    }
    private static Double optionalNonNegativeNumber(EditText input) {
        if(input==null || input.getText().toString().trim().isEmpty())return null;
        double value=Double.parseDouble(input.getText().toString().trim().replace(',', '.'));
        if(!Double.isFinite(value) || value<0)throw new IllegalArgumentException("Value cannot be negative");
        return value;
    }
    private static Double optionalPositiveNumber(EditText input) {
        if(input==null || input.getText().toString().trim().isEmpty())return null;
        double value=Double.parseDouble(input.getText().toString().trim().replace(',', '.'));
        if(!Double.isFinite(value) || value<=0)throw new IllegalArgumentException("HP must be positive");
        return value;
    }
    private static Double battlePercent(EditText input) {
        if(input==null || input.getText().toString().trim().isEmpty())return null;
        double value=Double.parseDouble(input.getText().toString().trim().replace(',', '.'));
        if(!Double.isFinite(value) || value<0 || value>100)throw new IllegalArgumentException("Shield percent must be 0..100");
        return value;
    }

    private String selectedOpponentName() {
        int index = opponentShipSpinner == null ? -1 : opponentShipSpinner.getSelectedItemPosition();
        return index >= 0 && index < opponentShips.size() ? opponentShips.get(index).optString("name") : null;
    }
    private int opponentIndex(String name) {
        if (name == null) return -1;
        for (int i=0;i<opponentShips.size();i++) if (name.equals(opponentShips.get(i).optString("name"))) return i;
        return -1;
    }
    private void cancelShipBattle() {
        shipBattleGeneration++;
        if (shipBattleTask != null) shipBattleTask.cancel(true);
        shipBattleTask = null;
        if (shipBattleButton != null) shipBattleButton.setEnabled(!closed);
        if(modelComparisonButton!=null)modelComparisonButton.setEnabled(!closed);
        if(roomSearchButton!=null)roomSearchButton.setEnabled(!closed);
        if(roomSearchProgress!=null){roomSearchProgress.dismiss();roomSearchProgress=null;}
        crewGeneration++;
        if(crewBattleTask!=null)crewBattleTask.cancel(true);
        crewBattleTask=null;
        if(crewCompareButton!=null)crewCompareButton.setEnabled(!closed);
    }
    void close() {
        closed = true;
        cancelShipBattle();
        shipBattleExecutor.shutdownNow();
    }
    private void refreshOpponentShips() {
        if (opponentShipSpinner == null) return;
        String selectedName = selectedOpponentName();
        opponentShips.clear();
        JSONObject own = shipSnapshotSupplier == null ? null : shipSnapshotSupplier.get();
        List<JSONObject> available = shipSnapshotsSupplier == null ? Collections.<JSONObject>emptyList() : shipSnapshotsSupplier.get();
        List<String> labels = new ArrayList<>();
        if (available != null) for (JSONObject ship : available) {
            if (ship == null) continue;
            if (own != null && own.optString("name").equals(ship.optString("name"))) continue;
            opponentShips.add(ship);
            labels.add(ship.optString("name", "Корабль") + " • " + (ship.optJSONArray("rooms") == null ? 0 : ship.optJSONArray("rooms").length()) + " отсеков");
        }
        if (labels.isEmpty()) labels.add("Нет второго сохранённого корабля");
        opponentShipSpinner.setAdapter(new ArrayAdapter<>(host, android.R.layout.simple_spinner_dropdown_item, labels));
        int selected = opponentIndex(selectedName);
        if (selected >= 0) opponentShipSpinner.setSelection(selected);
    }

    void selectRoomSearch(){
        if(closed||shipBattleTask!=null||roomSearchEditor==null)return;
        JSONObject ship=shipSnapshotSupplier==null?null:shipSnapshotSupplier.get();
        JSONArray base=roomSearchEditor.currentScriptSnapshot();
        List<RoomAiSimulationSearch.Scope> scopes=RoomAiSimulationSearch.scopes(ship,base);
        if(scopes.isEmpty()){new android.app.AlertDialog.Builder(host).setTitle("Нет подходящих отсеков").setMessage("Откройте сценарий с ИИ установленного отсека и сохраните макет корабля.").setPositiveButton("Закрыть",null).show();return;}
        String profile=activeProfile();
        String key=CrewTransferSnapshot.signature(ship);
        String[] labels=new String[scopes.size()];for(int i=0;i<labels.length;i++)labels[i]=scopes.get(i).label;
        new android.app.AlertDialog.Builder(host).setTitle("100 симуляций: выберите отсек").setItems(labels,(d,index)->{
            try{
                if(!profile.equals(activeProfile())||!key.equals(CrewTransferSnapshot.signature(shipSnapshotSupplier.get()))){
                    resultSink.accept("Макет или профиль изменился.");return;
                }
                RoomAiSimulationSearch.Prepared prepared=RoomAiSimulationSearch.prepare(base,scopes.get(index),
                    roomSearchEditor.scenarioSnapshots(),roomSearchEditor.conditionEntriesSnapshot(),
                    roomSearchEditor.actionEntriesSnapshot(),roomSearchEditor.selectedResearchFilter());
                EditText duration=new EditText(host);duration.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                duration.setText("200");
                android.app.AlertDialog confirm=new android.app.AlertDialog.Builder(host).setTitle("Поиск ИИ: "+prepared.variants.size()+" из 100 вариантов")
                    .setMessage("Пул: "+prepared.poolSize+" пар; отклонено "+prepared.skipped+(prepared.clipped?" (пул ограничен)":"")+
                        ". Другие отсеки неизменны. Разные сценарии, общий соперник и условия. Длительность 1–500 тиков. При малом пуле повторные одинаковые прогоны не считаются новыми.")
                    .setView(duration).setNegativeButton("Отмена",null).setPositiveButton("Запустить поиск",null).create();
                confirm.setOnShowListener(ignored->confirm.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                    int ticks;try{ticks=Integer.parseInt(duration.getText().toString());if(ticks<1||ticks>500)throw new NumberFormatException();}
                    catch(NumberFormatException error){duration.setError("1–500");return;}
                    if(!profile.equals(activeProfile())||!key.equals(CrewTransferSnapshot.signature(shipSnapshotSupplier.get()))){confirm.dismiss();resultSink.accept("Макет или профиль изменился.");return;}
                    confirm.dismiss();compareModelVariants(prepared.variants,ticks,scopes.get(index).label);
                }));confirm.show();
            }catch(Exception failure){resultSink.accept("Ошибка подготовки поиска: "+failure.getMessage());}
        }).setNegativeButton("Отмена",null).show();
    }
    private void selectModelVariants(){
        if(closed||shipBattleTask!=null)return;
        java.util.Map<String,JSONArray> source=scenarioSnapshotsSupplier==null?Collections.emptyMap():scenarioSnapshotsSupplier.get();
        if(source.size()<2){resultSink.accept("Создайте минимум два сохранённых варианта ИИ для сравнения.");return;}
        String[] names=source.keySet().toArray(new String[0]);boolean[] selected=new boolean[names.length];
        new android.app.AlertDialog.Builder(host).setTitle("Выберите 2–8 сценариев")
            .setMultiChoiceItems(names,selected,(d,n,checked)->selected[n]=checked).setNegativeButton("Отмена",null)
            .setPositiveButton("Продолжить",(d,w)->{
                java.util.Map<String,JSONArray> variants=new java.util.LinkedHashMap<>();
                for(int i=0;i<names.length;i++)if(selected[i])variants.put(names[i],source.get(names[i]));
                if(variants.size()<2||variants.size()>8){resultSink.accept("Нужно 2–8 вариантов.");return;}
                EditText duration=new EditText(host);duration.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);duration.setText("200");
                android.app.AlertDialog confirm=new android.app.AlertDialog.Builder(host).setTitle("Длительность проверки (1–500 тиков)")
                    .setMessage("Оба макета и введённые боевые параметры одинаковы для всех сценариев. Неизвестные данные не заменяются оценкой. Результаты относятся только к модели.").setView(duration)
                    .setNegativeButton("Отмена",null).setPositiveButton("Сравнить",null).create();
                confirm.setOnShowListener(ignored->confirm.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                    int ticks;try{ticks=Integer.parseInt(duration.getText().toString());if(ticks<1||ticks>500)throw new NumberFormatException();}
                    catch(NumberFormatException error){duration.setError("1–500");return;}
                    confirm.dismiss();compareModelVariants(variants,ticks);
                }));confirm.show();
            }).show();
    }
    private static final class ModeledOption{
        final String name;final com.blacklotos0.pixelstarships.core.ShipBattleEngine.Result run;final int mappingWarnings;
        ModeledOption(String name,com.blacklotos0.pixelstarships.core.ShipBattleEngine.Result run,int warnings){this.name=name;this.run=run;this.mappingWarnings=warnings;}
        double[] knownObjectives(){
            com.blacklotos0.pixelstarships.core.ShipBattleEngine.ShipMetrics own=run.attackerMetrics,enemy=run.defenderMetrics;
            if(run.partial||mappingWarnings>0||own.remainingHullHp==null||enemy.remainingHullHp==null||
                own.remainingRoomHp==null||enemy.remainingRoomHp==null||own.remainingShieldHp==null||enemy.remainingShieldHp==null||own.allocatedPowerTicks==null)return null;
            double ticks=Math.max(1,run.ticksRun);
            return new double[]{own.remainingHullHp,-enemy.remainingHullHp,own.remainingShieldHp,-enemy.remainingShieldHp,
                own.remainingRoomHp,-enemy.remainingRoomHp,-(own.allocatedPowerTicks/ticks),-(own.powerStarvedCount/ticks),own.firedCount/ticks};
        }
    }
    private static boolean dominated(ModeledOption option,List<ModeledOption> all){
        double[] x=option.knownObjectives();if(x==null)return false;
        for(ModeledOption other:all){if(other==option)continue;double[] y=other.knownObjectives();if(y==null)continue;
            boolean noWorse=true,strict=false;for(int i=0;i<x.length;i++){if(y[i]<x[i])noWorse=false;if(y[i]>x[i])strict=true;}
            if(noWorse&&strict)return true;
        }
        return false;
    }
    private EnergyManager.Mode energyMode(){
        return energyModelInput!=null&&energyModelInput.getSelectedItemPosition()>0?
            EnergyManager.Mode.LINEAR_HYPOTHESIS:EnergyManager.Mode.STRICT;
    }
    private static EnergyManager.BoardingObservation boardingObservation(Spinner spinner,EditText roomField,JSONObject snapshot){
        int index=spinner==null?0:spinner.getSelectedItemPosition();
        EnergyManager.BoardingThreat[] values=EnergyManager.BoardingThreat.values();
        EnergyManager.BoardingThreat threat=index>=0&&index<values.length?values[index]:EnergyManager.BoardingThreat.UNKNOWN;
        String raw=roomField==null?"":roomField.getText().toString().trim();
        if(raw.isEmpty()||threat!=EnergyManager.BoardingThreat.ABOARD)return new EnergyManager.BoardingObservation(threat,"");
        String[] xy=raw.split(",",-1);if(xy.length!=2)throw new IllegalArgumentException("Введите координаты отсека высадки x,y");
        int x=Integer.parseInt(xy[0].trim()),y=Integer.parseInt(xy[1].trim());
        JSONArray rooms=snapshot.optJSONArray("rooms");String found=null;
        if(rooms!=null)for(int i=0;i<rooms.length();i++){
            JSONObject item=rooms.optJSONObject(i);if(item==null||item.optInt("x",-1)!=x||item.optInt("y",-1)!=y)continue;
            if(found!=null)throw new IllegalArgumentException("Координаты отсека высадки неоднозначны");
            String name=item.optString("name","").trim();found=item.optString("id",name)+"@"+x+","+y;
        }
        if(found==null)throw new IllegalArgumentException("Отсек высадки не найден в макете");
        return new EnergyManager.BoardingObservation(threat,found);
    }
    private ShipBattleEngine.MissileEvasion missileEvasion(){
        int index=missileEvasionInput==null?0:missileEvasionInput.getSelectedItemPosition();
        return index>=0&&index<ShipBattleEngine.MissileEvasion.values().length?ShipBattleEngine.MissileEvasion.values()[index]:ShipBattleEngine.MissileEvasion.UNKNOWN;
    }
    private static EnergyManager.Strategy energyStrategy(Spinner input){
        int index=input==null?0:input.getSelectedItemPosition();
        return index>=0&&index<EnergyManager.Strategy.values().length?EnergyManager.Strategy.values()[index]:EnergyManager.Strategy.PRIORITY;
    }
    private static String strategyLabel(EnergyManager.Strategy strategy){
        switch(strategy){case MISSILES:return "ракетный билд";case DRONES:return "дроновый билд";case DIRECT:return "прямой огонь";case SHIELD_BREAK:return "пробой щита / ЭМИ + гамма";default:return "заданные Priority";}
    }
    private boolean energyPlanner(){return energyPlannerInput==null||energyPlannerInput.getSelectedItemPosition()==0;}
    private boolean uncappedEnergyHypothesis(){return energyModelInput!=null&&energyModelInput.getSelectedItemPosition()==2;}
    private static String energyModeLabel(EnergyManager.Mode mode,boolean uncapped){
        String label=mode==EnergyManager.Mode.STRICT?"Строгая: по правилу игрока номинал × HP/maxHP, округление к ближайшему; ровно 0,5 и скорость частичной зарядки неизвестны.":
            "Гипотеза: ровно 0,5 округляется вверх; скорость зарядки ∝ выделенная / максимальная мощность. Не подтверждено игрой.";
        return label+(uncapped?" Песочница: без актуального игрового лимита 50 Power.":" Лимит игры: 50 Power.");
    }
    private static String metric(Number v){return v==null?"UNKNOWN":String.format(java.util.Locale.ROOT,"%.2f",v.doubleValue());}
    private void compareModelVariants(java.util.Map<String,JSONArray> variants,int ticks){compareModelVariants(variants,ticks,null);}
    private void compareModelVariants(java.util.Map<String,JSONArray> variants,int ticks,String searchScope){
        if(closed||shipBattleTask!=null)return;
        try{
            String requested=selectedOpponentName();JSONObject own=shipSnapshotSupplier==null?null:shipSnapshotSupplier.get();
            if(own==null)throw new IllegalArgumentException("Нет первого макета.");
            refreshOpponentShips();int selected=requested==null?opponentShipSpinner.getSelectedItemPosition():opponentIndex(requested);
            if(selected<0||selected>=opponentShips.size())throw new IllegalArgumentException("Выберите второй сохранённый макет.");
            JSONObject ownSnapshot=new JSONObject(own.toString()),enemySnapshot=new JSONObject(opponentShips.get(selected).toString());
            List<com.blacklotos0.pixelstarships.core.CrewTransferPlan> transfers=currentTransfers(ownSnapshot);
            boolean armor=armorFormulaInput!=null&&armorFormulaInput.getSelectedItemPosition()==1;
            Double os=battlePercent(ownShieldPercentInput),es=battlePercent(enemyShieldPercentInput);
            Double osh=optionalNonNegativeNumber(ownShieldHpInput),esh=optionalNonNegativeNumber(enemyShieldHpInput);
            Double osm=optionalPositiveNumber(ownShieldMaxInput),esm=optionalPositiveNumber(enemyShieldMaxInput);
            com.blacklotos0.pixelstarships.core.BattleShipModel.EvasionState ownDodge=evasionState(ownEvasionInput,ownEvasionMaxInput),enemyDodge=evasionState(enemyEvasionInput,enemyEvasionMaxInput);
            Boolean osa=BattleAiAssignments.shieldState(osh,os,battleTriState(ownShieldStateInput));
            Boolean esa=BattleAiAssignments.shieldState(esh,es,battleTriState(enemyShieldStateInput));
            Boolean oc=battleTriState(ownCloakStateInput),ec=battleTriState(enemyCloakStateInput);
            com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags of=new com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags(
                battleTriState(specialPowerStateInput),osa,oc,esa,ec,os,es,armor,battleTriState(ownHasCloakInput),battleTriState(enemyHasCloakInput));
            com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags ef=new com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags(
                null,esa,ec,osa,oc,es,os,armor,battleTriState(enemyHasCloakInput),battleTriState(ownHasCloakInput));
            Double oh=optionalPositiveNumber(ownHullHpInput),eh=optionalPositiveNumber(enemyHullHpInput);
            EnergyManager.Mode mode=energyMode();boolean uncapped=uncappedEnergyHypothesis(),planner=energyPlanner();
            EnergyManager.Strategy ownStrategy=energyStrategy(ownStrategyInput),enemyStrategy=energyStrategy(enemyStrategyInput);
            ShipBattleEngine.MissileEvasion evasion=missileEvasion();
            EnergyManager.BoardingObservation ownBoarding=boardingObservation(ownBoardingInput,ownBoardingRoomInput,ownSnapshot),enemyBoarding=boardingObservation(enemyBoardingInput,enemyBoardingRoomInput,enemySnapshot);
            String profile=activeProfile();long generation=++shipBattleGeneration;
            shipBattleButton.setEnabled(false);modelComparisonButton.setEnabled(false);
            if(roomSearchButton!=null)roomSearchButton.setEnabled(false);
            resultSink.accept("Сравниваю сценарии в одинаковой модели боя…");
            if(searchScope!=null){
                roomSearchProgress=new android.app.AlertDialog.Builder(host).setTitle("Симуляции ИИ отсека")
                    .setMessage("0 / "+variants.size()).setNegativeButton("Отмена",(d,w)->cancelShipBattle()).create();
                roomSearchProgress.setOnCancelListener(d->cancelShipBattle());roomSearchProgress.show();
            }
            shipBattleTask=shipBattleExecutor.submit(()->{
                String text;
                List<ModeledOption> results=new ArrayList<>();
                try{
                    BattleSnapshotMapper mapper=new BattleSnapshotMapper(host.getApplicationContext());
                    BattleSnapshotMapper.Result enemy=mapper.map(enemySnapshot,"ship-B",null,ef,eh,new com.blacklotos0.pixelstarships.core.BattleShipModel.ShieldState(esh,esm),enemyDodge);
                    for(java.util.Map.Entry<String,JSONArray> e:variants.entrySet()){
                        if(Thread.currentThread().isInterrupted())return;
                        BattleSnapshotMapper.Result first=mapper.map(ownSnapshot,"ship-A",e.getValue(),of,oh,new com.blacklotos0.pixelstarships.core.BattleShipModel.ShieldState(osh,osm),ownDodge);
                        com.blacklotos0.pixelstarships.core.ShipBattleEngine.Result run=new com.blacklotos0.pixelstarships.core.ShipBattleEngine().simulateWithCrewTransfers(first.ship,enemy.ship,ticks,0,mode,uncapped,planner,ownStrategy,enemyStrategy,evasion,ownBoarding,enemyBoarding,transfers,Collections.emptyList());
                        results.add(new ModeledOption(e.getKey(),run,first.limitations.size()+enemy.limitations.size()));
                        int done=results.size();
                        if(searchScope!=null&&(done%5==0||done==variants.size()))host.runOnUiThread(()->{
                            if(generation==shipBattleGeneration&&roomSearchProgress!=null)roomSearchProgress.setMessage(done+" / "+variants.size());
                        });
                    }
                    StringBuilder report=new StringBuilder("Одинаковые исходные макеты и модельные условия, до "+ticks+" тиков на сценарий.\n"
                        +"Неизвестные/неполные данные не участвуют в Парето-рейтинге. Работа экипажа, реальная перезарядка и физика боя не доказаны.\n").append(energyModeLabel(mode,uncapped)).append(planner?"\nAI-координатор: включён (модель стратегии).\n":"\nAI-координатор: выключен.\n");
                    for(ModeledOption option:results){
                        com.blacklotos0.pixelstarships.core.ShipBattleEngine.ShipMetrics a=option.run.attackerMetrics,b=option.run.defenderMetrics;
                        report.append("\n").append(option.name).append(option.knownObjectives()==null?" [неполный контекст]":dominated(option,results)?" [есть не хуже по всем и лучше по части метрик]":" [Парето среди полных]").append("\n")
                            .append("Тиков ").append(option.run.ticksRun).append("; свой/чужой Hull HP ").append(metric(a.remainingHullHp)).append(" / ").append(metric(b.remainingHullHp))
                            .append("; Shield HP ").append(metric(a.remainingShieldHp)).append(" / ").append(metric(b.remainingShieldHp))
                            .append("; модельное снижение Hull HP противника ").append(metric(eh==null||b.remainingHullHp==null?null:eh-b.remainingHullHp))
                            .append("\nHP отсеков ").append(metric(a.remainingRoomHp)).append(" / ").append(metric(b.remainingRoomHp))
                            .append("; выстрелов ").append(a.firedCount).append("; попаданий ").append(a.hitCount)
                            .append("\nРаспределённая мощность × тики ").append(metric(a.allocatedPowerTicks)).append("; дефицит событий ").append(a.powerStarvedCount)
                            .append("; тики дефицита ").append(a.deficitTicks).append("; неизвестный бюджет ").append(a.unknownBudgetTicks)
                            .append("; неизвестных событий ").append(a.unknownEventCount+b.unknownEventCount).append("; замечаний к макету ").append(option.mappingWarnings).append("\n");
                    }
                    text=report.toString();
                }catch(java.util.concurrent.CancellationException stopped){return;}
                catch(Exception failure){text="Ошибка сравнения: "+failure.getMessage();}
                final String output=text;host.runOnUiThread(()->{
                    if(closed||generation!=shipBattleGeneration||host.isFinishing()||host.isDestroyed())return;
                    shipBattleTask=null;shipBattleButton.setEnabled(true);modelComparisonButton.setEnabled(true);
                    if(roomSearchButton!=null)roomSearchButton.setEnabled(true);
                    if(roomSearchProgress!=null){roomSearchProgress.dismiss();roomSearchProgress=null;}
                    if(profile.equals(activeProfile())){
                        if(searchScope!=null&&results.size()==variants.size())
                            showRoomSearchResults(searchScope,profile,results,variants,null);
                        else new android.app.AlertDialog.Builder(host).setTitle("Модельные метрики сценариев").setMessage(output).setPositiveButton("Закрыть",null).show();
                    }
                });
            });
        }catch(Exception failure){shipBattleTask=null;shipBattleButton.setEnabled(true);modelComparisonButton.setEnabled(true);
            if(roomSearchButton!=null)roomSearchButton.setEnabled(true);
            if(roomSearchProgress!=null){roomSearchProgress.dismiss();roomSearchProgress=null;}
            resultSink.accept(failure.getMessage());
            if(searchScope!=null)new android.app.AlertDialog.Builder(host).setTitle("Не удалось начать симуляции").setMessage(failure.getMessage()).setPositiveButton("Закрыть",null).show();}
    }
    private static int compareMetric(Double a,Double b,boolean larger){
        if(a==null)return b==null?0:1;if(b==null)return -1;
        return larger?Double.compare(b,a):Double.compare(a,b);
    }
    private static int compareRoomOptions(ModeledOption a,ModeledOption b,Set<ModeledOption> pareto){
        boolean completeA=a.knownObjectives()!=null,completeB=b.knownObjectives()!=null;
        int c=Boolean.compare(completeB,completeA);if(c!=0)return c;
        if(completeA){c=Boolean.compare(pareto.contains(b),pareto.contains(a));if(c!=0)return c;}
        else{
            c=Integer.compare(a.mappingWarnings,b.mappingWarnings);if(c!=0)return c;
            c=Long.compare(a.run.attackerMetrics.unknownEventCount+a.run.defenderMetrics.unknownEventCount,
                b.run.attackerMetrics.unknownEventCount+b.run.defenderMetrics.unknownEventCount);if(c!=0)return c;
        }
        ShipBattleEngine.ShipMetrics x=a.run.attackerMetrics,y=b.run.attackerMetrics,u=a.run.defenderMetrics,v=b.run.defenderMetrics;
        c=compareMetric(x.remainingHullHp,y.remainingHullHp,true);if(c!=0)return c;
        c=compareMetric(u.remainingHullHp,v.remainingHullHp,false);if(c!=0)return c;
        c=compareMetric(x.remainingRoomHp,y.remainingRoomHp,true);if(c!=0)return c;
        c=compareMetric(u.remainingRoomHp,v.remainingRoomHp,false);if(c!=0)return c;
        c=compareMetric(x.remainingShieldHp,y.remainingShieldHp,true);if(c!=0)return c;
        c=Long.compare(x.deficitTicks,y.deficitTicks);if(c!=0)return c;
        return Long.compare(x.powerStarvedCount,y.powerStarvedCount);
    }
    private void showRoomSearchResults(String scope,String profile,List<ModeledOption> results,java.util.Map<String,JSONArray> variants,boolean[] previous){
        Set<ModeledOption> pareto=new HashSet<>();for(ModeledOption o:results)if(o.knownObjectives()!=null&&!dominated(o,results))pareto.add(o);
        List<ModeledOption> ranked=new ArrayList<>(results);ranked.sort((a,b)->compareRoomOptions(a,b,pareto));
        int n=Math.min(RoomAiSimulationSearch.SHORTLIST,ranked.size());
        String[] labels=new String[n];boolean[] marked=previous==null?new boolean[n]:previous.clone();
        for(int i=0;i<n;i++){
            ModeledOption o=ranked.get(i);
            ShipBattleEngine.ShipMetrics a=o.run.attackerMetrics,b=o.run.defenderMetrics;
            labels[i]=(i+1)+". "+o.name+" • "+(o.knownObjectives()==null?"неполный контекст":pareto.contains(o)?"Парето":"полный контекст")+
                "\nHull "+metric(a.remainingHullHp)+" / "+metric(b.remainingHullHp)+" • дефицит "+a.deficitTicks+" • строк "+variants.get(o.name).length()+" • неизвестно "+(a.unknownEventCount+b.unknownEventCount);
        }
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(host).setTitle("Готово: "+results.size()+" / 100 симуляций")
            .setMultiChoiceItems(labels,marked,(d,i,checked)->marked[i]=checked)
            .setNeutralButton("Подробнее",(d,w)->{
                StringBuilder details=new StringBuilder("Отсек: "+scope+"\nПолные варианты: "+results.stream().filter(o->o.knownObjectives()!=null).count()+
                    ". Неполные — предварительные, не доказательство победы. Рейтинг: полнота, Парето, свой Hull, чужой Hull, HP отсеков, щит и дефицит.\n");
                for(int i=0;i<n;i++){
                    ModeledOption o=ranked.get(i);details.append("\n").append(labels[i]).append("\n");
                    JSONArray script=variants.get(o.name);for(int j=0;j<script.length();j++)details.append(j+1).append(". ").append(com.blacklotos0.pixelstarships.data.ai.AiScenarioTools.label(script.optJSONObject(j))).append("\n");
                }
                new android.app.AlertDialog.Builder(host).setTitle("Лучшие модельные варианты").setMessage(details.toString())
                    .setPositiveButton("Назад",(back,k)->showRoomSearchResults(scope,profile,results,variants,marked)).show();
            }).setNegativeButton("Закрыть",null).setPositiveButton("Сохранить выбранные",null)
            .create();
        dialog.setOnShowListener(ignored->dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!profile.equals(activeProfile())){dialog.dismiss();resultSink.accept("Профиль изменился.");return;}
            java.util.Map<String,JSONArray> choices=new java.util.LinkedHashMap<>();
            for(int i=0;i<n;i++)if(marked[i])choices.put(scope+" — "+ranked.get(i).name,variants.get(ranked.get(i).name));
            if(choices.isEmpty()){android.widget.Toast.makeText(host,"Выберите хотя бы один вариант",android.widget.Toast.LENGTH_SHORT).show();return;}
            try{roomSearchEditor.saveSearchSelections(choices);dialog.dismiss();android.widget.Toast.makeText(host,"Сохранено: "+choices.size(),android.widget.Toast.LENGTH_LONG).show();}
            catch(Exception error){resultSink.accept("Не удалось сохранить варианты: "+error.getMessage());}
        }));dialog.show();
    }

    private void runShipBattle() { openBattle(false); }
    private void chooseBattleAssignments() { openBattle(true); }
    private void openBattle(boolean individual) {
        if (closed || shipBattleTask != null) return;
        String requestedOpponent = selectedOpponentName();
        JSONObject own = shipSnapshotSupplier == null ? null : shipSnapshotSupplier.get();
        if (own == null) { resultSink.accept("Не найден текущий макет первого корабля."); return; }
        refreshOpponentShips();
        int selected = requestedOpponent == null ? (opponentShipSpinner == null ? -1 : opponentShipSpinner.getSelectedItemPosition()) : opponentIndex(requestedOpponent);
        if (selected < 0 || selected >= opponentShips.size()) { resultSink.accept(requestedOpponent == null ? "Сначала сохрани второй корабль в текущем профиле." : "Выбранный корабль больше недоступен. Выбери соперника заново."); return; }
        int seconds;
        try { seconds = Integer.parseInt(battleDurationInput.getText().toString().trim()); }
        catch (NumberFormatException error) { resultSink.accept("Длительность боя должна быть целым числом секунд."); return; }
        if (seconds < 1 || seconds > 1800) { resultSink.accept("Длительность боя: от 1 до 1800 секунд."); return; }
        try {
            JSONArray rawAi = aiScriptSupplier == null ? null : aiScriptSupplier.get();
            final JSONArray activeAi = rawAi == null ? null : new JSONArray(rawAi.toString());
            final JSONObject ownSnapshot = new JSONObject(own.toString());
            final JSONObject opponentSnapshot = new JSONObject(opponentShips.get(selected).toString());
            if(individual){
                showBattleAssignments(ownSnapshot,opponentSnapshot,activeAi,seconds);
            }else launchShipBattle(ownSnapshot,ownSnapshot,opponentSnapshot,activeAi,null,seconds,"");
        } catch(Exception error){resultSink.accept("Ошибка подготовки боя: "+error.getMessage());}
    }

    private void showBattleAssignments(JSONObject own,JSONObject enemy,JSONArray active,int seconds)throws JSONException {
        java.util.Map<String,JSONArray> saved=scenarioSnapshotsSupplier==null?Collections.emptyMap():scenarioSnapshotsSupplier.get();
        BattleAiAssignments.Plan left=BattleAiAssignments.prepare(own,active,saved,true);
        BattleAiAssignments.Plan right=BattleAiAssignments.prepare(enemy,active,saved,false);
        String profile=activeProfile();
        LinearLayout body=new LinearLayout(host);body.setOrientation(LinearLayout.VERTICAL);
        int padding=(int)(16*host.getResources().getDisplayMetrics().density);body.setPadding(padding,0,padding,padding);
        TextView hint=new TextView(host);
        hint.setText("У каждого установленного отсека своя последовательность. Выберите сохранённый AI с совпадающими именем и уровнем. Индивидуальная привязка имеет приоритет над общей. Без AI — только базовая модель. Выбор действует на этот прогон.");
        body.addView(hint);
        List<Spinner> a=addAssignmentChoices(body,"Ваш корабль: "+own.optString("name"),left);
        List<Spinner> b=addAssignmentChoices(body,"Корабль противника: "+enemy.optString("name"),right);
        android.widget.ScrollView scroll=new android.widget.ScrollView(host);scroll.addView(body);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(host).setTitle("AI отдельных отсеков")
                .setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Запустить общий бой",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                if(!profile.equals(activeProfile())||closed||shipBattleTask!=null){dialog.dismiss();return;}
                int[] ai=chosen(a),bi=chosen(b);
                JSONArray ar=left.assemble(ai),br=right.assemble(bi);
                if(ar.length()+br.length()==0){hint.setText("Выберите хотя бы один AI. Если вариантов нет, сначала сохраните AI с точным именем и уровнем отсека.");return;}
                StringBuilder assignments=new StringBuilder();
                appendAssignments(assignments,"A",left,ai);appendAssignments(assignments,"B",right,bi);
                dialog.dismiss();
                launchShipBattle(own,left.snapshot,right.snapshot,ar,br,seconds,assignments.toString());
            }catch(Exception failure){hint.setText("Ошибка выбора: "+failure.getMessage());}
        }));
        dialog.show();
    }
    private List<Spinner> addAssignmentChoices(LinearLayout body,String title,BattleAiAssignments.Plan plan){
        host.addHeading(body,title);List<Spinner> picks=new ArrayList<>();
        for(BattleAiAssignments.Room room:plan.rooms){
            String[] labels=new String[room.options.size()];
            for(int i=0;i<labels.length;i++){BattleAiAssignments.Option o=room.options.get(i);labels[i]=o.label+" ("+o.size()+" строк)";}
            Spinner spinner=addBattleStateSpinner(body,room.label,labels);spinner.setContentDescription(title+": "+room.label);spinner.setSelection(room.defaultIndex);picks.add(spinner);
            if(labels.length==1)spinner.setEnabled(false);
        }
        return picks;
    }
    private static int[] chosen(List<Spinner> picks){
        int[] result=new int[picks.size()];for(int i=0;i<result.length;i++)result[i]=picks.get(i).getSelectedItemPosition();return result;
    }
    private static void appendAssignments(StringBuilder out,String side,BattleAiAssignments.Plan plan,int[] picks){
        for(int i=0;i<picks.length;i++)if(picks[i]>0){
            BattleAiAssignments.Room room=plan.rooms.get(i);BattleAiAssignments.Option option=room.options.get(picks[i]);
            out.append(side).append(" / ").append(room.label).append(" ← ").append(option.label).append(" (").append(option.size()).append(" строк)\n");
        }
    }

    private void launchShipBattle(JSONObject sourceSnapshotBeforeBinding,JSONObject ownSnapshot,JSONObject opponentSnapshot,JSONArray activeAi,JSONArray enemyAi,int seconds,String assignments){
        if(closed||shipBattleTask!=null)return;
        try {
            final List<com.blacklotos0.pixelstarships.core.CrewTransferPlan> transfers=currentTransfers(sourceSnapshotBeforeBinding);
            final boolean staleTransfers=!crewTransfers.isEmpty()&&transfers.isEmpty();
            final boolean useArmor = armorFormulaInput != null && armorFormulaInput.getSelectedItemPosition() == 1;
            Double ownShieldPercent = battlePercent(ownShieldPercentInput);
            Double enemyShieldPercent = battlePercent(enemyShieldPercentInput);
            Double ownShieldHp = optionalNonNegativeNumber(ownShieldHpInput);
            Double enemyShieldHp = optionalNonNegativeNumber(enemyShieldHpInput);
            Double ownShieldMax=optionalPositiveNumber(ownShieldMaxInput),enemyShieldMax=optionalPositiveNumber(enemyShieldMaxInput);
            com.blacklotos0.pixelstarships.core.BattleShipModel.EvasionState ownDodge=evasionState(ownEvasionInput,ownEvasionMaxInput),enemyDodge=evasionState(enemyEvasionInput,enemyEvasionMaxInput);
            Boolean ownShieldActive = BattleAiAssignments.shieldState(ownShieldHp,ownShieldPercent,battleTriState(ownShieldStateInput));
            Boolean enemyShieldActive = BattleAiAssignments.shieldState(enemyShieldHp,enemyShieldPercent,battleTriState(enemyShieldStateInput));
            Boolean ownCloakActive = battleTriState(ownCloakStateInput);
            Boolean enemyCloakActive = battleTriState(enemyCloakStateInput);
            com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags ownFlags =
                    new com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags(
                            battleTriState(specialPowerStateInput), ownShieldActive, ownCloakActive,
                            enemyShieldActive, enemyCloakActive, ownShieldPercent, enemyShieldPercent,
                            useArmor,
                            battleTriState(ownHasCloakInput), battleTriState(enemyHasCloakInput));
            Double ownHullHp = optionalPositiveNumber(ownHullHpInput);
            Double enemyHullHp = optionalPositiveNumber(enemyHullHpInput);
            com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags enemyFlags =
                    new com.blacklotos0.pixelstarships.core.BattleShipModel.BattleFlags(
                            null, enemyShieldActive, enemyCloakActive, ownShieldActive,
                            ownCloakActive, enemyShieldPercent, ownShieldPercent,
                            useArmor,
                            battleTriState(enemyHasCloakInput), battleTriState(ownHasCloakInput));
            final EnergyManager.Mode mode=energyMode();final boolean uncapped=uncappedEnergyHypothesis(),planner=energyPlanner();
            final EnergyManager.Strategy ownStrategy=energyStrategy(ownStrategyInput),enemyStrategy=energyStrategy(enemyStrategyInput);
            final ShipBattleEngine.MissileEvasion evasion=missileEvasion();
            final EnergyManager.BoardingObservation ownBoarding=boardingObservation(ownBoardingInput,ownBoardingRoomInput,ownSnapshot),enemyBoarding=boardingObservation(enemyBoardingInput,enemyBoardingRoomInput,opponentSnapshot);
            final String profile = activeProfile();
            final long generation = ++shipBattleGeneration;
            final android.content.Context context = host.getApplicationContext();
            shipBattleButton.setEnabled(false);if(modelComparisonButton!=null)modelComparisonButton.setEnabled(false);
            resultSink.accept("Выполняю симуляцию двух кораблей в фоновом потоке…");
            shipBattleTask = shipBattleExecutor.submit(() -> {
                String message;ShipBattleEngine.Result chartResult=null;
                try {
                    if (Thread.currentThread().isInterrupted()) return;
                    BattleSnapshotMapper mapper = new BattleSnapshotMapper(context);
                    BattleSnapshotMapper.Result first = mapper.map(ownSnapshot, "ship-A", activeAi, ownFlags, ownHullHp,
                            new com.blacklotos0.pixelstarships.core.BattleShipModel.ShieldState(ownShieldHp,ownShieldMax),ownDodge);
                    BattleSnapshotMapper.Result second = mapper.map(opponentSnapshot, "ship-B", enemyAi, enemyFlags, enemyHullHp,
                            new com.blacklotos0.pixelstarships.core.BattleShipModel.ShieldState(enemyShieldHp,enemyShieldMax),enemyDodge);
            com.blacklotos0.pixelstarships.core.ShipBattleEngine.Result battle =
                    new com.blacklotos0.pixelstarships.core.ShipBattleEngine().simulateWithCrewTransfers(first.ship, second.ship, seconds * 40, 80, mode,uncapped,planner,ownStrategy,enemyStrategy,evasion,ownBoarding,enemyBoarding,transfers,Collections.emptyList());
            chartResult=battle;
            StringBuilder report = new StringBuilder("БОЙ ДВУХ КОРАБЛЕЙ\n")
                    .append("AI строк A: ").append(activeAi == null ? 0 : activeAi.length()).append("; AI строк B: ").append(enemyAi==null?0:enemyAi.length()).append("\n")
                    .append(assignments)
                    .append(staleTransfers?"Макет/профиль изменился, старые переходы не применены.\n":"Запланировано переходов A: "+transfers.size()+"\n")
                    .append("Каждый отсек выполняет собственный цикл; энергия общая в пределах корабля. Это частичная модель, не игровой движок.\n")
                    .append(energyModeLabel(mode,uncapped)).append(planner?"\nAI-координатор: включён. Подгоняет запросы к известному бюджету, не изменяет сохранённые AI; результат — модель стратегии.":"\nAI-координатор: выключен.")
                    .append("\nСтратегия A: ").append(strategyLabel(ownStrategy)).append("; B: ").append(strategyLabel(enemyStrategy))
                    .append("\nНачальная выделенная мощность в модели начинается с нуля.\n")
                    .append("Armor formula: ").append(useArmor
                            ? "community approximation enabled (not official)" : "disabled; armored System Damage may remain unresolved").append("\n")
                    .append("Щиты: восстановление моделируется только при заданных HP/maxHP, генерации и таймерах отсека. Неизвестное не подменяется оценкой.\n")
                    .append(first.ship.name).append(" против ").append(second.ship.name).append("\n")
                    .append("Тиков: ").append(battle.ticksRun).append(" (40 тиков/с).\n")
                    .append("Победитель: ").append(battle.winnerShipId == null ? (battle.draw ? "ничья" : "не определён (Hull HP не задан или лимит времени)" ) : battle.winnerShipId).append("\n")
                    .append("Событий: ").append(battle.totalEvents).append("\n");
            appendRoomMetrics(report,"A",battle.attackerMetrics);
            appendRoomMetrics(report,"B",battle.defenderMetrics);
            for (String limitation : first.limitations) report.append("[Корабль A] ").append(limitation).append("\n");
            for (String limitation : second.limitations) report.append("[Корабль B] ").append(limitation).append("\n");
            for (String limitation : battle.limitations) report.append("[Бой] ").append(limitation).append("\n");
            for (com.blacklotos0.pixelstarships.core.ShipBattleEngine.Event event : battle.events) {
                report.append("t=").append(event.tick).append(" ").append(event.type).append(" ")
                        .append(event.shipId).append("/").append(event.roomId).append(" → ")
                        .append(event.targetRoomId).append(": ").append(event.message).append("\n");
            }
            if (battle.totalEvents > battle.events.size()) report.append("Остальные события скрыты в кратком отчёте.\n");
                    message = report.toString();
                } catch (java.util.concurrent.CancellationException cancelled) {
                    return;
                } catch (Exception error) {
                    message = "Ошибка симуляции двух кораблей: " + error.getMessage();
                }
                final String result = message;final ShipBattleEngine.Result charts=chartResult;
                host.runOnUiThread(() -> {
                    if (closed || generation != shipBattleGeneration || host.isFinishing() || host.isDestroyed()) return;
                    shipBattleTask = null;
                    shipBattleButton.setEnabled(true);if(modelComparisonButton!=null)modelComparisonButton.setEnabled(true);
                    if (profile.equals(activeProfile())){
                        resultSink.accept(result);
                        if(charts!=null){
                            TextView reportView=new TextView(host);reportView.setText(result);reportView.setTextIsSelectable(true);
                            int pad=(int)(16*host.getResources().getDisplayMetrics().density);reportView.setPadding(pad,pad,pad,pad);
                            android.widget.ScrollView scroll=new android.widget.ScrollView(host);scroll.addView(reportView);
                            new android.app.AlertDialog.Builder(host).setTitle("Общая симуляция отсеков").setView(scroll)
                                .setNeutralButton("График энергии",(d,w)->showEnergyCharts(charts))
                                .setPositiveButton("Закрыть",null).show();
                        }
                    }
                });
            });
        } catch (Exception error) {
            shipBattleTask = null;
            shipBattleButton.setEnabled(!closed);
            resultSink.accept("Ошибка симуляции двух кораблей: " + error.getMessage());
        }
    }

    private static void appendRoomMetrics(StringBuilder report,String side,ShipBattleEngine.ShipMetrics metrics){
        report.append("\nКорабль ").append(side).append(": энергия-тиков ").append(metric(metrics.allocatedPowerTicks))
            .append("; тики дефицита исходного AI ").append(metrics.deficitTicks)
            .append("; после координации ").append(metrics.plannedDeficitTicks).append("; аварийные сокращения (тики) ").append(metrics.emergencyTicks).append("; неизвестный бюджет ").append(metrics.unknownBudgetTicks).append("\n")
            .append("Общий щит HP/максимум: ").append(metric(metrics.remainingShieldHp)).append("/").append(metric(metrics.maxShieldHp)).append("\n")
            .append("Уклонение %/максимум: ").append(metric(metrics.currentEvasion==null?null:metrics.currentEvasion*100))
            .append("/").append(metric(metrics.maxEvasion==null?null:metrics.maxEvasion*100)).append("\n");
        if(metrics.crewDeparted>0||metrics.crewArrived>0||metrics.crewWaiting>0)
            report.append("Переходы экипажа: вышли ").append(metrics.crewDeparted).append(", прибыли ").append(metrics.crewArrived).append(", ожидали места ").append(metrics.crewWaiting).append("\n");
        if(!metrics.energyTimeline.isEmpty()){
            EnergyManager.Sample last=metrics.energyTimeline.get(metrics.energyTimeline.size()-1);
            report.append("Последний тик: доступная генерация ").append(metric(last.generation)).append(", запрос ").append(metric(last.demand))
                .append(", после AI-координатора ").append(metric(last.plannedDemand))
                .append(", выделено ").append(metric(last.allocated)).append(", свободно ").append(metric(last.free))
                .append(", дефицит исходный/после координации ").append(metric(last.deficit)).append("/").append(metric(last.plannedDeficit)).append("\n");
            if(last.generation==null&&last.generationMin!=null&&last.generationMax!=null)
                report.append("Возможная генерация: ").append(last.generationMin).append("–").append(last.generationMax).append(" Power (граница округления).\n");
        }
        for(ShipBattleEngine.RoomMetrics r:metrics.rooms){
            if(r.aiRows==0&&r.powerStarved==0&&r.requestedPower==null)continue;
            report.append(side).append(" / ").append(r.label).append(" | AI: ").append(r.aiRows).append(" строк, выполнялись ").append(r.executed)
                .append(", пропущены ").append(r.skipped).append(", неизвестные/неподдержанные ").append(r.unknown)
                .append("; Priority ").append(r.priority==null?"UNKNOWN":r.priority).append("; нехватка энергии ").append(r.powerStarved).append("; запрос/план/выделено ").append(metric(r.requestedPower))
                .append("/").append(metric(r.plannedPower)).append("/").append(metric(r.allocatedPower))
                .append(r.emergencyCut?" [АВАРИЙНО: возможна потеря готовности/эффективности]":"").append("; HP ").append(metric(r.remainingHp));
            if(r.androidOccupied!=null)report.append("; андроидов создано ").append(r.androidSpawned).append(", занято мест ").append(r.androidOccupied).append(", остаток зарядки ").append(metric(r.androidReloadRemaining))
                .append(", собственная роль ").append(r.androidIntent);
            if(r.repairStatSum!=null)report.append("; сумма Repair ").append(metric(r.repairStatSum)).append(", восстановлено HP ").append(metric(r.repairedHp))
                .append(", тики боя экипажа ").append(r.repairCombatTicks).append(", неизвестных тиков ремонта ").append(r.unknownRepairTicks);
            if(r.shieldReloadRemaining!=null||r.restoredShieldHp==null||r.restoredShieldHp>0)report.append("; восстановлено Shield HP ").append(metric(r.restoredShieldHp)).append(", остаток зарядки щита ").append(metric(r.shieldReloadRemaining));
            if(r.engineReloadRemaining!=null||r.restoredEvasion==null||r.restoredEvasion>0)report.append("; восстановлено уклонение, п.п. ").append(metric(r.restoredEvasion==null?null:100*r.restoredEvasion)).append(", остаток зарядки двигателя ").append(metric(r.engineReloadRemaining));
            report.append("\n");
        }
        if(metrics.energyAdvice!=null){
            report.append("Предложение по экономии (не применяется автоматически):\n");
            for(java.util.Map.Entry<String,Integer> r:metrics.energyAdvice.reducedRequests.entrySet())
                report.append(r.getKey()).append(" → ").append(r.getValue()).append(" Power\n");
            report.append("Не покрыт дефицит: ").append(metrics.energyAdvice.uncoveredDeficit).append(" Power. Критические и неизвестные системы не отключались.\n");
        }
    }
    private void showEnergyCharts(ShipBattleEngine.Result result){
        LinearLayout layout=new LinearLayout(host);layout.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(12*host.getResources().getDisplayMetrics().density);
        layout.setPadding(pad,pad,pad,pad);
        TextView legend=new TextView(host);legend.setText("Зелёный — доступная генерация; оранжевый — исходный запрос; фиолетовый — после AI-координатора; голубой — выделено. Пробел на линии означает неизвестные данные. Точки — ограниченная выборка тиков.");
        layout.addView(legend);
        for(ShipBattleEngine.ShipMetrics metrics:new ShipBattleEngine.ShipMetrics[]{result.attackerMetrics,result.defenderMetrics}){
            TextView title=new TextView(host);title.setText("Корабль "+(metrics==result.attackerMetrics?"A":"B"));layout.addView(title);
            layout.addView(new EnergyChart(host,metrics.energyTimeline),new LinearLayout.LayoutParams(-1,(int)(180*host.getResources().getDisplayMetrics().density)));
        }
        android.widget.ScrollView scroll=new android.widget.ScrollView(host);scroll.addView(layout);
        new android.app.AlertDialog.Builder(host).setTitle("График энергобюджета").setView(scroll).setPositiveButton("Закрыть",null).show();
    }
    private static final class EnergyChart extends android.view.View {
        private final List<EnergyManager.Sample> samples;
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        EnergyChart(android.content.Context context,List<EnergyManager.Sample> samples){
            super(context);this.samples=samples;setContentDescription("График генерации, запроса и выделенной мощности");
        }
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            float density=getResources().getDisplayMetrics().density,left=34*density,right=getWidth()-8*density,top=12*density,bottom=getHeight()-25*density;
            if(right<=left||bottom<=top)return;
            long max=1;for(EnergyManager.Sample p:samples)for(Long value:new Long[]{p.generation,p.demand,p.plannedDemand,p.allocated})if(value!=null)max=Math.max(max,value);
            int last=samples.isEmpty()?0:samples.get(samples.size()-1).tick;
            paint.setColor(0xff8d9aac);paint.setStrokeWidth(density);canvas.drawLine(left,top,left,bottom,paint);canvas.drawLine(left,bottom,right,bottom,paint);
            paint.setTextSize(10*density);canvas.drawText("0",2*density,bottom,paint);canvas.drawText(Long.toString(max),2*density,top+9*density,paint);canvas.drawText("t="+last,left,bottom+14*density,paint);
            int[] colors={0xff52c98b,0xffefad54,0xffbd89f7,0xff4dc8f0};
            for(int i=0;i<4;i++){
                paint.setColor(colors[i]);paint.setStrokeWidth(2*density);boolean prev=false;float px=0,py=0;
                for(EnergyManager.Sample p:samples){
                    Long v=i==0?p.generation:i==1?p.demand:i==2?p.plannedDemand:p.allocated;
                    if(v==null){prev=false;continue;}
                    float x=left+(right-left)*(float)p.tick/Math.max(1,last),y=bottom-(bottom-top)*(float)((double)v/max);
                    if(prev)canvas.drawLine(px,py,x,y,paint);else canvas.drawCircle(x,y,2*density,paint);
                    prev=true;px=x;py=y;
                }
            }
        }
    }

    void addCandidateField(LinearLayout page) {
        crewInput = host.addField(page, "Кандидаты экипажа (Имя=оценка 0–100)", "Medic=72\nGunner=80\nEngineer=75");
        host.addHeading(page, "Сохранённый экипаж профиля");
        newCrewMemberInput = host.addField(page, "Добавить одного члена (Имя=оценка)", "");
        host.addButton(page, "Добавить в список экипажа").setOnClickListener(view -> addCrewMember());
        rosterContainer = new LinearLayout(host);
        rosterContainer.setOrientation(LinearLayout.VERTICAL);
        page.addView(rosterContainer);
        loadRoster();
        renderRoster();
    }

    void onProfileChanged() {
        cancelShipBattle(); opponentShips.clear(); refreshOpponentShips();
        selectedRosterNames.clear();
        if (crewInput != null) crewInput.setText("");
        if (newCrewMemberInput != null) newCrewMemberInput.setText("");
        loadRoster();
        renderRoster();
        historyController.onCrewRosterChanged();
    }

    private String activeProfile() {
        return preferences.getString("user_ship_profiles", "active_profile", "Мой профиль");
    }

    private void loadRoster() {
        savedRoster.clear();
        String raw = preferences.getString("user_ship_profiles",
                preferences.profileKey(activeProfile(), "crew_roster"), "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                try { savedRoster.add(new CrewCandidate(item.optString("name"), item.optInt("rating"))); }
                catch (IllegalArgumentException ignored) { /* Skip invalid legacy row without losing other members. */ }
            }
        } catch (JSONException error) {
            resultSink.accept("Не удалось прочитать сохранённый экипаж: " + error.getMessage());
        }
    }

    private void persistRoster() {
        JSONArray array = new JSONArray();
        for (CrewCandidate candidate : savedRoster) {
            JSONObject item = new JSONObject();
            try { item.put("name", candidate.getName()); item.put("rating", candidate.getRating()); array.put(item); }
            catch (JSONException error) { resultSink.accept("Не удалось сохранить экипаж: " + error.getMessage()); return; }
        }
        preferences.putString("user_ship_profiles",
                preferences.profileKey(activeProfile(), "crew_roster"), array.toString());
    }

    void promptCatalogCrew(String name){
        if(name==null||name.trim().isEmpty())return;
        EditText rating=new EditText(host);rating.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        rating.setHint("Ваша оценка для симулятора (0–100)");
        for(CrewCandidate member:savedRoster)if(member.getName().equalsIgnoreCase(name))rating.setText(String.valueOf(member.getRating()));
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(host).setTitle("Добавить в мой экипаж: "+name)
                .setMessage("Оценку для упрощённого симулятора задаёте вы; это не рейтинг Pixel Prestige. Пока ростер объединяет одинаковые имена.")
                .setView(rating).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{int value=Integer.parseInt(rating.getText().toString());storeCrewCandidate(new CrewCandidate(name,value));dialog.dismiss();}
            catch(Exception error){rating.setError("Введите значение 0–100");}
        }));dialog.show();
    }
    private void storeCrewCandidate(CrewCandidate incoming){
        for(int i=0;i<savedRoster.size();i++){
            if(savedRoster.get(i).getName().equalsIgnoreCase(incoming.getName())){
                boolean selected=selectedRosterNames.contains(incoming.getName().toLowerCase(Locale.ROOT));
                savedRoster.set(i,incoming);persistRoster();if(selected)syncSelectedRosterInput();renderRoster();historyController.onCrewRosterChanged();
                newCrewMemberInput.setText("");resultSink.accept("Оценка члена экипажа обновлена.");return;
            }
        }
        savedRoster.add(incoming);persistRoster();renderRoster();historyController.onCrewRosterChanged();newCrewMemberInput.setText("");
        resultSink.accept("Член экипажа добавлен в профиль «"+activeProfile()+"».");
    }
    private void addCrewMember() {
        try {
            List<CrewCandidate> parsed = parseCandidates(newCrewMemberInput.getText().toString());
            if (parsed.size() != 1) { resultSink.accept("Добавляйте по одному члену экипажа за раз."); return; }
            storeCrewCandidate(parsed.get(0));
        } catch (IllegalArgumentException error) { resultSink.accept(error.getMessage()); }
    }

    private void renderRoster() {
        if (rosterContainer == null) return;
        rosterContainer.removeAllViews();
        for (CrewCandidate candidate : savedRoster) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            String key = candidate.getName().toLowerCase(Locale.ROOT);
            Button select = new Button(host);
            select.setText((selectedRosterNames.contains(key) ? "✓ " : "")
                    + candidate.getName() + " — " + candidate.getRating());
            select.setOnClickListener(view -> toggleRosterSelection(candidate));
            row.addView(select, new LinearLayout.LayoutParams(0, -2, 1f));
            Button remove = new Button(host);
            remove.setText("×");
            remove.setOnClickListener(view -> {
                savedRoster.remove(candidate);
                boolean wasSelected = selectedRosterNames.remove(key);
                persistRoster();
                if (wasSelected) syncSelectedRosterInput();
                renderRoster(); historyController.onCrewRosterChanged();
            });
            row.addView(remove, new LinearLayout.LayoutParams(host.dp(52), -2));
            rosterContainer.addView(row);
        }
        if (savedRoster.isEmpty()) {
            android.widget.TextView empty = new android.widget.TextView(host);
            empty.setText("Список пуст. Добавьте участников по одному.");
            rosterContainer.addView(empty);
        }
    }

    private void toggleRosterSelection(CrewCandidate candidate) {
        String key = candidate.getName().toLowerCase(Locale.ROOT);
        if (selectedRosterNames.contains(key)) selectedRosterNames.remove(key);
        else {
            if (selectedRosterNames.size() >= 2) selectedRosterNames.clear();
            selectedRosterNames.add(key);
        }
        syncSelectedRosterInput();
        renderRoster();
        resultSink.accept(selectedRosterNames.size() == 2
                ? "Выбрана пара экипажа для сравнения." : "Выбрано: " + selectedRosterNames.size() + " из 2.");
    }

    private void syncSelectedRosterInput() {
        if (crewInput == null) return;
        StringBuilder chosen = new StringBuilder();
        for (CrewCandidate member : savedRoster) {
            if (selectedRosterNames.contains(member.getName().toLowerCase(Locale.ROOT))) {
                if (chosen.length() > 0) chosen.append('\n');
                chosen.append(member.getName()).append('=').append(member.getRating());
            }
        }
        crewInput.setText(chosen.toString());
    }

    void restoreRosterSelectionFromInput() {
        if (crewInput == null) return;
        selectedRosterNames.clear();
        try {
            List<CrewCandidate> entered = parseCandidates(crewInput.getText().toString());
            if (!entered.isEmpty() && entered.size() <= 2) {
                Set<String> restored = new HashSet<>();
                boolean allFound = true;
                for (CrewCandidate member : entered) {
                    CrewCandidate savedMatch = null;
                    for (CrewCandidate saved : savedRoster) {
                        if (saved.getName().equalsIgnoreCase(member.getName())) {
                            savedMatch = saved;
                            break;
                        }
                    }
                    if (savedMatch == null) { allFound = false; break; }
                    restored.add(savedMatch.getName().toLowerCase(Locale.ROOT));
                }
                if (allFound) selectedRosterNames.addAll(restored);
            }
        } catch (IllegalArgumentException ignored) {
            // Keep the restored text intact; invalid input remains visible for correction.
        }
        renderRoster();
    }

    void addComparisonFields(LinearLayout page) {
        attackInput = host.addField(page, "Ваша атака (условная оценка 0–100)", "65", true);
        defenseInput = host.addField(page, "Ваша защита (условная оценка 0–100)", "60", true);
        enemyAttackInput = host.addField(page, "Атака соперника (условная оценка 0–100)", "55", true);
        enemyDefenseInput = host.addField(page, "Защита соперника (условная оценка 0–100)", "50", true);
    }

    void addCompareButton(LinearLayout page) {
        crewCompareButton=host.addButton(page, "Сравнить пары экипажа");
        crewCompareButton.setOnClickListener(view -> simulate());
    }

    List<CrewCandidate> getCandidates() { return parseCandidates(crewInput.getText().toString()); }
    List<CrewCandidate> getSavedRoster() { return new ArrayList<>(savedRoster); }

    /** Imports only values that match the simulator's explicit input schema. */
    String importScreenshotText(String rawText) {
        if (rawText == null || rawText.trim().isEmpty())
            return "Нет распознанного текста для импорта.";
        List<String> crewLines = new ArrayList<>();
        int crewCount = 0;
        Integer attack = null, defense = null, enemyAttack = null, enemyDefense = null;
        java.util.regex.Pattern crewPattern = java.util.regex.Pattern.compile("^(.{1,40}?)\\s*[=:]\\s*(\\d{1,3})\\s*$");
        for (String line : rawText.split("\\R")) {
            String value = line.trim();
            if (value.isEmpty()) continue;
            String lower = value.toLowerCase(Locale.ROOT);
            boolean attackLabel = containsAny(lower, "ваша атака", "your attack", "атака вашего корабля");
            boolean defenseLabel = containsAny(lower, "ваша защита", "your defense", "защита вашего корабля");
            boolean enemyAttackLabel = containsAny(lower, "атака соперника", "enemy attack", "атака противника");
            boolean enemyDefenseLabel = containsAny(lower, "защита соперника", "enemy defense", "защита противника");
            if (attackLabel || defenseLabel || enemyAttackLabel || enemyDefenseLabel) {
                java.util.regex.Matcher number = java.util.regex.Pattern.compile("(\\d{1,3})").matcher(value);
                if (!number.find()) continue;
                int parsed;
                try { parsed = Integer.parseInt(number.group(1)); } catch (NumberFormatException ignored) { continue; }
                if (!validRating(parsed)) continue;
                if (attackLabel) attack = parsed;
                else if (defenseLabel) defense = parsed;
                else if (enemyAttackLabel) enemyAttack = parsed;
                else enemyDefense = parsed;
                continue;
            }
            java.util.regex.Matcher crewMatch = crewPattern.matcher(value);
            if (crewMatch.matches()) {
                try {
                    CrewCandidate candidate = new CrewCandidate(crewMatch.group(1).trim(), Integer.parseInt(crewMatch.group(2)));
                    crewLines.add(candidate.getName() + "=" + candidate.getRating());
                    crewCount++;
                } catch (IllegalArgumentException ignored) { /* OCR noise is not imported. */ }
            }
        }
        if (!crewLines.isEmpty()) crewInput.setText(android.text.TextUtils.join("\n", crewLines));
        int contextCount = 0;
        if (attack != null) { attackInput.setText(String.valueOf(attack)); contextCount++; }
        if (defense != null) { defenseInput.setText(String.valueOf(defense)); contextCount++; }
        if (enemyAttack != null) { enemyAttackInput.setText(String.valueOf(enemyAttack)); contextCount++; }
        if (enemyDefense != null) { enemyDefenseInput.setText(String.valueOf(enemyDefense)); contextCount++; }
        if (crewCount == 0 && contextCount == 0)
            return "Подходящих полей не найдено. Для экипажа используйте строки Имя=оценка, для параметров — подписи атаки/защиты и число 0–100. Ничего не изменено.";
        return "В симулятор передано: членов экипажа — " + crewCount + ", параметров боя — " + contextCount
                + ". Проверьте значения на вкладке «Экипаж» перед запуском расчёта.";
    }

    private static boolean containsAny(String text, String... terms) {
        for (String term : terms) if (text.contains(term)) return true;
        return false;
    }

    void runTrainingHypotheses(JSONObject report, String currentRules, java.util.concurrent.Executor executor) {
        if (executor == null) { resultSink.accept("Не удалось запустить фоновый расчёт симулятора."); return; }
        final List<CrewCandidate> rosterSnapshot = new ArrayList<>(savedRoster);
        final String rulesSnapshot = currentRules;
        host.runOnUiThread(() -> resultSink.accept("Отчёт загружен. Выполняю гипотезы в фоновом потоке…"));
        executor.execute(() -> {
            String message = buildTrainingHypothesesResult(report, rulesSnapshot, rosterSnapshot);
            host.runOnUiThread(() -> resultSink.accept(message));
        });
    }

    private String buildTrainingHypothesesResult(JSONObject report, String currentRules,
                                                  List<CrewCandidate> rosterSnapshot) {
        try {
            if (report == null || report.optInt("analysis_schema_version", -1) != 1)
                throw new IllegalArgumentException("Отчёт анализа имеет неподдерживаемый формат.");
            if (currentRules == null || currentRules.trim().isEmpty())
                throw new IllegalArgumentException("Не удалось определить активную версию сценария ИИ.");
            JSONArray tests = report.optJSONArray("candidate_simulator_tests");
            if (tests == null) throw new IllegalArgumentException("В отчёте нет гипотез для симулятора.");
            java.util.Map<String, CrewCandidate> roster = new java.util.HashMap<>();
            for (CrewCandidate member : rosterSnapshot) roster.put(member.getName().trim().toLowerCase(Locale.ROOT), member);
            java.util.Map<String, List<CrewPair>> pairsByContext = new java.util.LinkedHashMap<>();
            java.util.Map<String, int[]> contexts = new java.util.LinkedHashMap<>();
            java.util.Set<String> pairKeys = new java.util.HashSet<>();
            int skippedRules = 0, skippedInsufficient = 0, skippedMissingCrew = 0, matchedHypotheses = 0;
            for (int i = 0; i < tests.length(); i++) {
                JSONObject test = tests.optJSONObject(i);
                if (test == null) continue;
                if (!currentRules.equals(test.optString("rules", ""))) { skippedRules++; continue; }
                if (!"enough_data_for_descriptive_comparison".equals(test.optString("status", ""))) { skippedInsufficient++; continue; }
                JSONObject context = test.optJSONObject("context");
                JSONArray crews = test.optJSONArray("crew_candidates");
                JSONObject counts = test.optJSONObject("existing_battles_per_crew");
                if (context == null || crews == null || counts == null) continue;
                int a = context.optInt("your_attack", -1), d = context.optInt("your_defense", -1);
                int ea = context.optInt("enemy_attack", -1), ed = context.optInt("enemy_defense", -1);
                if (!validRating(a) || !validRating(d) || !validRating(ea) || !validRating(ed)) continue;
                String contextKey = a + ":" + d + ":" + ea + ":" + ed;
                int before = pairKeys.size();
                for (int c = 0; c < crews.length(); c++) {
                    String label = crews.optString(c, "").trim();
                    int split = label.indexOf(" + ");
                    if (split <= 0 || split + 3 >= label.length()) { skippedMissingCrew++; continue; }
                    String firstName = label.substring(0, split).trim();
                    String secondName = label.substring(split + 3).trim();
                    if (counts.optInt(label, 0) < 5) { skippedInsufficient++; continue; }
                    CrewCandidate first = roster.get(firstName.toLowerCase(Locale.ROOT));
                    CrewCandidate second = roster.get(secondName.toLowerCase(Locale.ROOT));
                    if (first == null || second == null) { skippedMissingCrew++; continue; }
                    String unique = contextKey + ":" + BattleSimulator.crewKey(firstName, secondName);
                    if (!pairKeys.add(unique)) continue;
                    if (pairKeys.size() > 50) throw new IllegalArgumentException("В отчёте больше 50 подходящих пар; запуск ограничен для защиты телефона.");
                    pairsByContext.computeIfAbsent(contextKey, ignored -> new ArrayList<>()).add(new CrewPair(first, second));
                    contexts.put(contextKey, new int[]{a, d, ea, ed});
                }
                if (pairKeys.size() > before) matchedHypotheses++;
            }
            if (pairKeys.isEmpty()) {
                return "Подходящих гипотез нет. Несовпадение сценария: " + skippedRules
                        + "; недостаточно наблюдений: " + skippedInsufficient
                        + "; отсутствуют участники в сохранённом экипаже: " + skippedMissingCrew
                        + ". Оценки из GitHub не подставлялись.";
            }
            StringBuilder output = new StringBuilder("Гипотезы GitHub — независимые контролируемые симуляции (500 прогонов на пару):\n");
            output.append("Групп контекста: ").append(pairsByContext.size()).append("; подходящих гипотез: ").append(matchedHypotheses).append("\n");
            for (java.util.Map.Entry<String, List<CrewPair>> entry : pairsByContext.entrySet()) {
                int[] c = contexts.get(entry.getKey());
                List<SimulationResult> results = new BattleSimulator().compareCrewPairs(entry.getValue(), c[0], c[1], c[2], c[3]);
                output.append("\nКонтекст: атака ").append(c[0]).append(", защита ").append(c[1])
                        .append(", атака соперника ").append(c[2]).append(", защита соперника ").append(c[3]).append("\n");
                for (SimulationResult result : results) output.append("• ").append(result.getCrew()).append(" — ")
                        .append(String.format(Locale.getDefault(), "%.1f%%", result.getEstimatedWinRate() * 100))
                        .append(" (95% интервал: ").append(String.format(Locale.getDefault(), "%.1f–%.1f%%", result.getSimulationLowerBound() * 100, result.getSimulationUpperBound() * 100)).append(")\n");
            }
            output.append("\nИспользованы только пары с ≥5 загруженными боями и участниками, найденными в текущем профиле. Оценки взяты из профиля. Это гипотезы, не доказательство причинного эффекта и не прогноз реального боя.");
            return output.toString();
        } catch (IllegalArgumentException error) { return error.getMessage(); }
    
    }

    private static boolean validRating(int value) { return value >= 0 && value <= 100; }


    private void appendEnergyDiagnostics(StringBuilder text, JSONObject shipSnapshot) {
        if (shipSnapshot == null) { text.append("\nЭнергия: нет активного макета.\n"); return; }
        try {
            StringBuilder raw = new StringBuilder();
            try (java.io.InputStream input = host.getAssets().open("room-energy-snapshot.json")) {
                byte[] buffer = new byte[4096]; int count;
                while ((count = input.read(buffer)) != -1) raw.append(new String(buffer, 0, count, java.nio.charset.StandardCharsets.UTF_8));
            }
            JSONObject root = new JSONObject(raw.toString()); JSONArray records = root.getJSONArray("records");
            List<EnergyBalanceCalculator.EnergyRecord> snapshot = new ArrayList<>();
            for (int i = 0; i < records.length(); i++) {
                JSONObject record = records.optJSONObject(i); if (record == null) continue;
                JSONArray levelsJson = record.optJSONArray("levels");
                int[] levels = new int[levelsJson == null ? 0 : levelsJson.length()];
                for (int j = 0; j < levels.length; j++) levels[j] = levelsJson.optInt(j);
                snapshot.add(new EnergyBalanceCalculator.EnergyRecord(record.optString("name"), record.optInt("power"),
                        levels, "generator".equals(record.optString("role")), record.optString("source")));
            }
            JSONArray rooms = shipSnapshot.optJSONArray("rooms"); List<EnergyBalanceCalculator.InstalledRoom> installed = new ArrayList<>();
            if (rooms != null) for (int i = 0; i < rooms.length(); i++) {
                JSONObject room = rooms.optJSONObject(i);
                if (room != null) installed.add(new EnergyBalanceCalculator.InstalledRoom(room.optString("name"), room.optInt("level", 0)));
            }
            EnergyBalanceCalculator.Result energy = EnergyBalanceCalculator.calculate(installed, snapshot);
            text.append("\nЭнергия по известным максимальным значениям: генерация ").append(energy.generation)
                    .append("; потребление ").append(energy.consumption).append("; разница ").append(energy.knownDifference())
                    .append("; точных совпадений ").append(energy.matchedRooms).append("/").append(energy.totalRooms).append(".\n")
                    .append("Это не фактическое распределение Power по Priority.\n");
            if (!energy.isComplete()) for (String unknown : energy.unknownRooms) text.append("Неизвестно: ").append(unknown).append("\n");
        } catch (Exception error) {
            text.append("\nЭнергия: не удалось прочитать точный справочник (" ).append(error.getMessage()).append(").\n");
        }
    }

    private static JSONObject installedRoom(JSONObject shipSnapshot,JSONObject row){
        if(shipSnapshot==null||row==null)return null;
        JSONArray rooms=shipSnapshot.optJSONArray("rooms");if(rooms==null)return null;
        java.util.Map<String,Integer> counts=RoomIdentity.counts(rooms);
        for(int i=0;i<rooms.length();i++){
            JSONObject room=rooms.optJSONObject(i);
            if(RoomIdentity.matches(row,room,shipSnapshot.optString("layout_id",""),counts))return room;
        }
        return null;
    }

    private static boolean verified(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return "yes".equals(normalized) || "true".equals(normalized) || "verified".equals(normalized);
    }

private void simulate() {
        if(closed || crewBattleTask!=null)return;
        host.hideKeyboard();
        try {
            List<CrewCandidate> crew = parseCandidates(crewInput.getText().toString());
            int attack = readRating(attackInput);
            int defense = readRating(defenseInput);
            int enemyAttack = readRating(enemyAttackInput);
            int enemyDefense = readRating(enemyDefenseInput);
            JSONObject rawShip = shipSnapshotSupplier == null ? null : shipSnapshotSupplier.get();
            final JSONObject shipSnapshot=rawShip==null?null:new JSONObject(rawShip.toString());
            JSONArray rawAi = aiScriptSupplier == null ? new JSONArray() : aiScriptSupplier.get();
            final JSONArray aiSnapshot=rawAi==null?null:new JSONArray(rawAi.toString());
            int installedRooms = shipSnapshot == null ? 0 : shipSnapshot.optJSONArray("rooms") == null
                    ? 0 : shipSnapshot.optJSONArray("rooms").length();
            int aiCommands = aiSnapshot == null ? 0 : aiSnapshot.length();
            Set<String> availableResearch = Collections.emptySet();
            if (availableResearchSupplier != null) {
                Set<String> profileResearch = availableResearchSupplier.get();
                if (profileResearch != null) availableResearch = profileResearch;
            }
            List<AiScriptAudit.Row> aiRows = new ArrayList<>();
            for (int i = 0; aiSnapshot != null && i < aiSnapshot.length(); i++) {
                JSONObject row = aiSnapshot.optJSONObject(i);
                if (row == null) { aiRows.add(null); continue; }
                String conditionResearch = row.optString("condition_research", "").trim();
                String actionResearch = row.optString("action_research", "").trim();
                String roomName = row.optString("room_name", row.optString("roomName", "")).trim();
                JSONObject installed=installedRoom(shipSnapshot,row);
                if(RoomIdentity.hasBinding(row))roomName+=installed==null?" (экземпляр недоступен)":
                        " (клетка "+installed.optInt("x",-1)+","+installed.optInt("y",-1)+")";
                aiRows.add(new AiScriptAudit.Row(row.optString("condition_code"), row.optString("action_code"),
                        roomName, verified(row.optString("condition_semantics_verified")),
                        verified(row.optString("action_semantics_verified")),
                        AiScriptAudit.researchAvailable(conditionResearch, availableResearch)
                                && AiScriptAudit.researchAvailable(actionResearch, availableResearch),
                        installed!=null));
            }
            AiScriptAudit.Result aiAudit = AiScriptAudit.analyze(aiRows);
            com.blacklotos0.pixelstarships.core.CrewLearningModel learningModel = learningModelSupplier == null
                    ? null : learningModelSupplier.get();
            if (learningModel == null) learningModel = com.blacklotos0.pixelstarships.core.CrewLearningModel.train(
                    Collections.<com.blacklotos0.pixelstarships.core.CrewLearningModel.Record>emptyList(), "", "", System.currentTimeMillis());
            final com.blacklotos0.pixelstarships.core.CrewLearningModel learned=learningModel;
            final java.util.Map<String,com.blacklotos0.pixelstarships.core.CrewFeedback> feedback=
                    new java.util.HashMap<>(historyController.getFeedbackByCrew());
            final String profile=activeProfile(),rulesKey=rulesKeySupplier.get();
            final long generation=++crewGeneration;
            crewCompareButton.setEnabled(false);
            resultSink.accept("Сравниваю пары экипажа в фоновом потоке…");
            crewBattleTask=shipBattleExecutor.submit(() -> {
                try {
                    List<SimulationResult> results = new BattleSimulator().compareCrew(
                        crew, attack, defense, enemyAttack, enemyDefense, feedback, learned);

            java.util.Map<String, BattleContext> contexts = new java.util.HashMap<>();
            for (SimulationResult result : results) {
                int separator = result.getCrew().indexOf(" + ");
                if (separator <= 0) continue;
                String firstName = result.getCrew().substring(0, separator).trim();
                String secondName = result.getCrew().substring(separator + 3).trim();
                java.util.Map<String,Integer> ratings = new java.util.HashMap<>();
                for (CrewCandidate candidate : crew) {
                    if (candidate.getName().equalsIgnoreCase(firstName) || candidate.getName().equalsIgnoreCase(secondName))
                        ratings.put(candidate.getName(), candidate.getRating());
                }
                contexts.put(BattleSimulator.crewKey(firstName, secondName), new BattleContext(
                        attack, defense, enemyAttack, enemyDefense, result.getModelWinRate(),
                        result.getParticipantAdjustedWinRate(), ratings));
            }

            StringBuilder text = new StringBuilder("Снимок корабля: ").append(shipSnapshot == null ? "не выбран" : shipSnapshot.optString("name", "без названия"))
                    .append("; отсеков: ").append(installedRooms).append("\nAI-строк: ").append(aiAudit.totalRows)
                    .append("; структурно корректных: ").append(aiAudit.structurallyValidRows)
                    .append("; допускаемых к исполнению по подтверждённой семантике: ").append(aiAudit.executableRows)
                    .append("\nAI runtime пока блокирует неподтверждённые команды и строки без привязки к отсеку.\n")
                    .append("Оценка экипажа по статистической модели дуэли:\n");
            for (String finding : aiAudit.findings) text.append("• ").append(finding).append("\n");
            appendEnergyDiagnostics(text, shipSnapshot);
            for (int i = 0; i < Math.min(5, results.size()); i++) {
                SimulationResult result = results.get(i);
                text.append(i + 1).append(". ").append(result.getCrew()).append(" — модель ")
                        .append(String.format(Locale.getDefault(), "%.1f%%", result.getParticipantAdjustedWinRate() * 100));
                if (result.getPersonalBattles() > 0) {
                    text.append(" → с вашими боями ")
                            .append(String.format(Locale.getDefault(), "%.1f%%", result.getEstimatedWinRate() * 100))
                            .append(" (").append(result.getPersonalBattles()).append(" боёв; итоговый 95% ±")
                            .append(String.format(Locale.getDefault(), "%.1f", result.getPosteriorIntervalHalfWidth()))
                            .append(" п.п.; симуляция p0 ±")
                            .append(String.format(Locale.getDefault(), "%.1f", result.getMonteCarloIntervalHalfWidth())).append(" п.п.)");
                } else {
                    text.append("; ваших боёв нет (95% симуляция p0 ±")
                            .append(String.format(Locale.getDefault(), "%.1f", result.getMonteCarloIntervalHalfWidth())).append(" п.п.)");
                }
                text.append("; прогонов: ").append(result.getTrials()).append("\n");
            }
            if (learned.hasCalibrationQuality()) {
                text.append("\nКачество прогноза: верно предсказано ").append(learned.getCalibrationCorrect())
                        .append(" из ").append(learned.getContextualBattles()).append(" (")
                        .append(String.format(Locale.getDefault(), "%.1f%%", learned.getCalibrationAccuracy() * 100))
                        .append("), Brier ").append(String.format(Locale.getDefault(), "%.3f", learned.getBrierScore())).append(".\n");
            } else {
                int remaining = Math.max(0, com.blacklotos0.pixelstarships.core.CrewLearningModel.CALIBRATION_MIN_CONTEXT_BATTLES
                        - learned.getContextualBattles());
                text.append("\nКачество прогноза: нужно ещё ").append(remaining)
                        .append(" боёв с сохранённым контекстом (минимум 20).\n");
            }
            text.append("\nДанные активного профиля: ");
            if (shipSnapshot == null) text.append("сохранённый макет корабля не найден; ");
            else text.append("корабль «").append(shipSnapshot.optString("name", "Без названия"))
                    .append("», отсеков: ").append(installedRooms).append("; ");
            text.append("команд активного AI: ").append(aiCommands).append(".");
            text.append("\nМодель экипажа пока не исполняет боевые команды и не рассчитывает урон отсеков; данные корабля и AI подключены как контекст профиля, а не как полноценная боевая физика.");
                    final String resultText=text.toString();
                    host.runOnUiThread(() -> {
                        if(closed || generation!=crewGeneration || host.isFinishing()||host.isDestroyed())return;
                        crewBattleTask=null;crewCompareButton.setEnabled(true);
                        if(!profile.equals(activeProfile())||!rulesKey.equals(rulesKeySupplier.get()))return;
                        historyController.setLatestModelContexts(contexts,rulesKey,profile);
                        resultSink.accept(resultText);
                    });
                }catch(java.util.concurrent.CancellationException cancelled){ /* task superseded */ }
                catch(Exception error){
                    String message=error.getMessage();
                    host.runOnUiThread(()->{
                        if(closed||generation!=crewGeneration||host.isFinishing()||host.isDestroyed())return;
                        crewBattleTask=null;crewCompareButton.setEnabled(true);
                        resultSink.accept("Не удалось сравнить экипаж: "+message);
                    });
                }
            });
        } catch (Exception error) {
            crewBattleTask=null;
            if(crewCompareButton!=null)crewCompareButton.setEnabled(!closed);
            resultSink.accept("Не удалось сравнить экипаж: "+error.getMessage());
        }
    }

private static List<CrewCandidate> parseCandidates(String input) {
        List<CrewCandidate> candidates = new ArrayList<>();
        for (String line : input.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split("=", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Каждый кандидат должен быть в формате Имя=оценка.");
            }
            try {
                candidates.add(new CrewCandidate(parts[0].trim(), Integer.parseInt(parts[1].trim())));
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Оценка экипажа должна быть целым числом от 0 до 100.");
            }
        }
        return candidates;
    }

private static int readRating(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value < 0 || value > 100) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Все оценки должны быть целыми числами от 0 до 100.");
        }
    }
}
