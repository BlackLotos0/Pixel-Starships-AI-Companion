#!/usr/bin/env python3
"""Exercise an isolated CI emulator through accessibility, not hard-coded pixels."""
import os
import json
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.blacklotos0.pixelstarships"
SERIAL = os.environ.get("ANDROID_SERIAL", "emulator-5554")
DUMP = "/sdcard/companion-functional-smoke.xml"


def adb(*args, timeout=25):
    return subprocess.run(["adb", "-s", SERIAL, *args], check=True, timeout=timeout,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True).stdout.strip()


def normalize(value):
    return " ".join(value.split()).casefold()


def rect(node):
    match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    if not match:
        return None
    x1, y1, x2, y2 = map(int, match.groups())
    return (x1, y1, x2, y2) if x2 > x1 and y2 > y1 else None


def find(root, label, *, prefix=False, description=False):
    want = normalize(label)
    matches = []
    for node in root.iter("node"):
        if node.get("package") != PACKAGE or rect(node) is None:
            continue
        got = normalize(node.get("content-desc" if description else "text", ""))
        if (got.startswith(want) if prefix else got == want):
            matches.append(node)
    return matches


def hierarchy():
    # Remove first so a failed dump cannot accidentally return stale XML.
    adb("shell", "rm", "-f", DUMP)
    adb("shell", "uiautomator", "dump", DUMP, timeout=30)
    return ET.fromstring(adb("shell", "cat", DUMP))


def scroll(root, *, toward_top=False):
    boxes = [rect(n) for n in root.iter("node")
             if n.get("package") == PACKAGE and n.get("scrollable") == "true" and rect(n)]
    if not boxes:
        raise AssertionError("No scrollable Companion view")
    x1, y1, x2, y2 = max(boxes, key=lambda b: (b[2]-b[0])*(b[3]-b[1]))
    x = (x1+x2)//2
    low, high = y1+(y2-y1)//5, y1+(y2-y1)*4//5
    start, end = (low, high) if toward_top else (high, low)
    adb("shell", "input", "swipe", str(x), str(start), str(x), str(end), "350")


def locate(label, *, prefix=False, description=False, swipes=0, toward_top=False):
    last = None
    for attempt in range(swipes+4):
        try:
            root = hierarchy()
            matches = find(root, label, prefix=prefix, description=description)
            if len(matches) == 1:
                return matches[0]
            if len(matches) > 1:
                raise AssertionError(f"Ambiguous UI label: {label}")
            if attempt < swipes:
                scroll(root, toward_top=toward_top)
            last = "not visible"
        except (subprocess.SubprocessError, ET.ParseError) as exc:
            last = str(exc)
        time.sleep(0.5)
    raise AssertionError(f"Companion UI label not found: {label} ({last})")


def see(label, **kwargs):
    locate(label, **kwargs)
    print(f"Visible: {label}", flush=True)


def tap(label, **kwargs):
    node = locate(label, **kwargs)
    x1, y1, x2, y2 = rect(node)
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    print(f"Tapped: {label}", flush=True)
    time.sleep(0.4)


def check_process(pid):
    assert adb("shell", "pidof", PACKAGE) == pid, "Companion process restarted or exited"
    crash = adb("logcat", "-b", "crash", "-d")
    events = adb("logcat", "-b", "events", "-d", "-s", "am_anr", "am_crash")
    pattern = re.escape(PACKAGE) + r"(?=[:,\s]|$)"
    assert not re.search(r"Process: " + pattern, crash), "Companion fatal exception"
    assert not re.search(r"am_(?:anr|crash).*[, ]" + pattern, events), "Companion crash/ANR event"


def multi_room_battle_smoke():
    # Only this disposable, debug CI emulator: synthetic fixtures after the
    # preceding fresh-install UI journey, never data on a physical device.
    assert adb("shell", "getprop", "ro.kernel.qemu") == "1", "Fixture requires an emulator"
    def room(name, level, x, power, priority, kind):
        return dict(id=name, name=name, level=level, x=x, y=0, width=1, height=1,
                    power=power, priority=priority, hp=10, max_hp=10, type=kind)
    a = dict(name="CI Alpha",columns=5,rows=2,mask="1111111111",rooms=[room("Small Reactor", 1, 0, 0, 1, "Reactor"),
             room("K Blaster", 1, 1, 0, 1, "Other"), room("Photon Phaser", 2, 2, 0, 2, "Other")])
    # Explicit measured fixture for a single timed transfer; no real character stats inferred.
    a["rooms"][0].update(initial_crew=[dict(instance_id="11111111-1111-4111-8111-111111111111",alias="CI repair",repair_stat=2)],crew_reload_stat_sum=0)
    a["rooms"][1].update(initial_crew=[],crew_reload_stat_sum=0)
    a["rooms"][2].update(initial_crew=[],crew_reload_stat_sum=0)
    b = dict(name="CI Beta", rooms=[room("Small Reactor", 1, 0, 0, 1, "Reactor"),
             room("K Blaster", 1, 1, 0, 1, "Other")])
    def row(name, level, code):
        return dict(room_name=name, room_level=level, condition_code="C001", condition_name="None",
                    action_code=code, action_name="Set Maximum Power" if code=="A035" else "Set Zero Power")
    script = [row("K Blaster", 1, "A035"), row("K Blaster", 1, "A036"), row("Photon Phaser", 2, "A035")]
    extra = [dict(row("K Blaster",1,"A035"),condition_code="C601",condition_name="Enemy Ship no Active Shields"),
             dict(row("K Blaster",1,"A036"),condition_code="C602",condition_name="Enemy Ship has Shields")]
    prefs=ET.Element("map")
    for key,value in {"active_profile":"CI Fixture", "profile:ci fixture:active_ship_name":"CI Alpha",
                      "profile:ci fixture:ships":json.dumps([a,b]),
                      "profile:ci fixture:ai_script":json.dumps(script),
                      "profile:ci fixture:ai_scenarios":json.dumps([dict(id="fixture-extra",name="Дополнительные пары")]),
                      "profile:ci fixture:ai_scenario_fixture-extra":json.dumps(extra)}.items():
        ET.SubElement(prefs,"string",name=key).text=value
    adb("shell", "am", "force-stop", PACKAGE)
    subprocess.run(["adb","-s",SERIAL,"shell","-T","run-as",PACKAGE,"sh","-c",
        "'mkdir -p shared_prefs && cat > shared_prefs/user_ship_profiles.xml'"],
        input=ET.tostring(prefs,encoding="unicode"), text=True, check=True, timeout=25)
    adb("shell","am","start","-n",PACKAGE+"/.MainActivity")
    time.sleep(2)
    new_pid=adb("shell","pidof",PACKAGE)
    assert new_pid,"Companion fixture startup failed"
    tap("Экипаж")
    tap("Маршруты экипажа и время реакции",swipes=24)
    see("Маршруты экипажа и время реакции")
    tap("Рассчитать маршруты и время",swipes=5)
    see("Доступно по геометрии: 3/3",prefix=True,swipes=4)
    tap("Целевой отсек маршрута",description=True,swipes=4,toward_top=True)
    tap("K Blaster (1,0) • 0/1")
    tap("Walking Speed (клеток/с)",description=True,swipes=4)
    adb("shell","input","text","1")
    adb("shell","input","keyevent","4")
    tap("Текущая выносливость",description=True,swipes=4)
    adb("shell","input","text","0")
    adb("shell","input","keyevent","4")
    tap("Запланировать переход в бою",swipes=5)
    see("Переход одного члена экипажа")
    tap("Добавить переход")
    tap("Закрыть")
    tap("Назначить AI каждому отсеку и запустить",swipes=32)
    see("AI отдельных отсеков")
    see("Ваш корабль: CI Alpha: K Blaster Lv1 (1,0)",description=True,swipes=5)
    tap("Корабль противника: CI Beta: K Blaster Lv1 (1,0)",description=True,swipes=8)
    tap("Сценарий: Основной (2 строк)")
    tap("Запустить общий бой")
    see("Общая симуляция отсеков")
    report=locate("БОЙ ДВУХ КОРАБЛЕЙ",prefix=True).get("text","")
    assert "AI строк A: 3; AI строк B: 2" in report, "Wrong combined AI counts"
    assert "Переходы экипажа: вышли 1, прибыли 1" in report,"Timed crew transfer was not applied in battle"
    for label in ("A / K Blaster Lv1 (1,0) | AI: 2", "A / Photon Phaser Lv2 (2,0) | AI: 1",
                  "B / K Blaster Lv1 (1,0) | AI: 2"):
        assert label in report, "Missing per-room report: "+label
    assert "Все запрашивающие отсеки имеют один Priority" not in report, "Priority strategy must not add a user warning"
    assert "Лимит игры: 50 Power" in report and "Последний тик: доступная генерация" in report and "AI-координатор: включён" in report and "Priority " in report and "Стратегия A:" in report, "New energy summary not shown"
    tap("График энергии")
    see("График энергобюджета")
    charts=[n for n in hierarchy().iter("node") if n.get("content-desc")=="График генерации, запроса и выделенной мощности" and rect(n)]
    assert charts,"Energy chart not visible"
    tap("Закрыть")
    check_process(new_pid)
    print("Multi-room battle functional smoke passed: two independently scripted rooms on A and one on B, energy budget and graph.",flush=True)
    tap("100 симуляций ИИ отсека",swipes=8)
    see("100 симуляций: выберите отсек")
    tap("K Blaster Lv1 • группа")
    see("Поиск ИИ: 100 из 100 вариантов")
    tap("Запустить поиск")
    see("Готово: 100 / 100 симуляций",swipes=0)
    tap("1. Вариант",prefix=True)
    tap("2. Вариант",prefix=True)
    tap("Сохранить выбранные")
    time.sleep(.5)
    xml=ET.fromstring(adb("shell","run-as",PACKAGE,"cat","shared_prefs/user_ship_profiles.xml"))
    settings={x.get("name"):x.text for x in xml if x.tag=="string"}
    assert json.loads(settings["profile:ci fixture:ai_script"])==script,"100-run search overwrote source"
    saved=json.loads(settings["profile:ci fixture:ai_scenarios"])
    assert len(saved)==3,"Two selected candidate scenarios were not saved separately"
    assert all(len(json.loads(settings["profile:ci fixture:ai_scenario_"+x["id"]]))<=50 for x in saved),"Saved candidate exceeds limit"
    check_process(new_pid)
    print("100-run room AI search functional smoke passed: 100 completed distinct model runs and two selected scenarios saved; source unchanged.",flush=True)



def room_drop_smoke():
    # Synthetic test model on disposable CI emulator. The 1x1 fixture room is not game geometry evidence.
    assert adb("shell","getprop","ro.kernel.qemu")=="1"
    profile="CI Builder"
    key="profile:ci builder:ship_draft"
    draft=dict(name="CI room return",hull_key="custom",columns=5,rows=5,
               mask="00000"+"01110"*3+"00000",
               rooms=[dict(id="fixture",name="Tactical Nuke Launcher",level=1,x=2,y=2,width=1,height=1)])
    prefs=ET.Element("map")
    for k,v in {"active_profile":profile,key:json.dumps(draft)}.items():
        ET.SubElement(prefs,"string",name=k).text=v
    adb("shell","am","force-stop",PACKAGE)
    subprocess.run(["adb","-s",SERIAL,"shell","-T","run-as",PACKAGE,"sh","-c",
                    "'mkdir -p shared_prefs && cat > shared_prefs/user_ship_profiles.xml'"],
                   input=ET.tostring(prefs,encoding="unicode"),text=True,check=True,timeout=25)
    adb("shell","am","start","-n",PACKAGE+"/.MainActivity")
    time.sleep(2)
    pid=adb("shell","pidof",PACKAGE)
    tap("Корабль")
    tap("Открыть конструктор корабля")
    see("Мои корабли")
    density=int(re.findall(r"(?:Physical|Override) density: (\d+)",adb("shell","wm","density"))[-1])
    expected=340*density/160
    def full_grid():
        # Adapt when scrolling overshoots or exposes only the top/bottom of the grid.
        for _ in range(24):
            root=hierarchy()
            boxes=[rect(n) for n in root.iter("node") if n.get("package")==PACKAGE and n.get("scrollable")=="true" and rect(n)]
            assert boxes,"No builder scroll container"
            x1,y1,x2,y2=max(boxes,key=lambda b:(b[2]-b[0])*(b[3]-b[1]))
            grids=find(root,"Сетка корабля",description=True)
            if grids:
                candidate=rect(grids[0])
                if candidate[3]-candidate[1]>=expected-5:return candidate
                toward_top=candidate[1]<=y1+5
            else:
                # Undo and saved-layout buttons are below the grid.
                toward_top=bool(find(root,"Отменить") or find(root,"Загрузить сохранённый макет"))
            edge=x1+max(2,int(density/160)*3)
            center=(y1+y2)//2;delta=max(40,(y2-y1)//5)
            start,end=(center-delta//2,center+delta//2) if toward_top else (center+delta//2,center-delta//2)
            adb("shell","input","swipe",str(edge),str(start),str(edge),str(end),"450")
            time.sleep(.3)
        raise AssertionError("Full ship grid was not visible")
    box=full_grid()
    x1,y1,x2,y2=box
    cx=(x1+x2)//2;cy=(y1+y2)//2;cell=min(x2-x1,y2-y1)/5
    # Center room -> nonplayable left-hand cell; release is in view but beyond hull mask.
    adb("shell","input","swipe",str(cx),str(cy),str(round(cx-2*cell)),str(cy),"650")
    time.sleep(.7)
    def read_draft():
        xml=ET.fromstring(adb("shell","run-as",PACKAGE,"cat","shared_prefs/user_ship_profiles.xml"))
        return json.loads(next(x.text for x in xml if x.get("name")==key))
    removed=read_draft()
    assert not removed["rooms"],"Outside drop did not return the room"
    assert len(removed.get("room_inventory",[]))==1,"Room instance was not retained in inventory"
    original_id=removed["room_inventory"][0]["instance_id"]
    for _ in range(7):
        root=hierarchy()
        if find(root,"Отменить"):break
        boxes=[rect(n) for n in root.iter("node") if n.get("package")==PACKAGE and n.get("scrollable")=="true" and rect(n)]
        assert boxes,"No builder scroll container for Undo"
        a,b,c,d=max(boxes,key=lambda r:(r[2]-r[0])*(r[3]-r[1]))
        edge=a+max(2,int(density/160)*3)
        adb("shell","input","swipe",str(edge),str(b+(d-b)*4//5),str(edge),str(b+(d-b)//3),"350")
        time.sleep(.3)
    tap("Отменить")
    time.sleep(.7)
    restored=read_draft()["rooms"]
    assert len(restored)==1 and restored[0]["name"]=="Tactical Nuke Launcher","Undo did not restore returned room"
    assert restored[0]["instance_id"]==original_id and not read_draft().get("room_inventory"),"Undo identity or inventory mismatch"
    tap("Повторить")
    time.sleep(.7)
    assert len(read_draft().get("room_inventory",[]))==1 and not read_draft()["rooms"],"Redo did not return room to inventory"
    # Scroll at the container edge so the grid does not interpret the scroll as ship panning.
    def edge_scroll(root,toward_top):
        boxes=[rect(n) for n in root.iter("node") if n.get("package")==PACKAGE and n.get("scrollable")=="true" and rect(n)]
        assert boxes,"No builder scroll container"
        a,b,c,d=max(boxes,key=lambda r:(r[2]-r[0])*(r[3]-r[1]))
        edge=a+max(2,int(density/160)*3)
        start,end=(b+(d-b)//4,b+(d-b)*3//4) if toward_top else (b+(d-b)*4//5,b+(d-b)//3)
        adb("shell","input","swipe",str(edge),str(start),str(edge),str(end),"350")
        time.sleep(.3)
    for _ in range(10):
        root=hierarchy()
        if find(root,"Инвентарь снятых отсеков: 1"):break
        edge_scroll(root,True)
    tap("Инвентарь снятых отсеков: 1")
    see("Снятые отсеки")
    tap("Tactical Nuke Launcher Lv1",prefix=True)
    box=full_grid()
    x1,y1,x2,y2=box
    cx=(x1+x2)//2;cy=(y1+y2)//2;cell=min(x2-x1,y2-y1)/5
    adb("shell","input","tap",str(round(cx+cell)),str(cy))
    time.sleep(.7)
    reinstalled=read_draft()
    assert len(reinstalled["rooms"])==1 and not reinstalled.get("room_inventory"),"Reinstallation did not move stored instance"
    assert reinstalled["rooms"][0]["instance_id"]==original_id and reinstalled["rooms"][0]["x"]==3,"Reinstallation changed identity or target position"
    check_process(pid)
    print("Builder gesture smoke passed: outside hull returns exact instance; Undo, Redo and reinstallation work.",flush=True)


def main():
    pid = adb("shell", "pidof", PACKAGE)
    assert pid, "Companion must already be running"
    see("Конструктор ИИ")
    tap("Экипаж")
    see("Кандидаты экипажа (Имя=оценка 0–100)")
    tap("Каталог экипажа — список персонажей")
    see("Официальный каталог экипажа")
    total=locate("Найдено:",prefix=True)
    n=re.search(r"Найдено: (\d+) / (\d+)",total.get("text",""))
    assert n and int(n.group(1))>=557 and n.group(1)==n.group(2),"Full catalogue not visible"
    assert any(item.get("class")=="android.widget.ListView" and rect(item) and list(item) for item in hierarchy().iter("node")),"Crew list not visible"
    tap("Поиск экипажа",description=True)
    adb("shell","input","text","Helen")
    time.sleep(1)
    filtered=locate("Найдено:",prefix=True)
    m=re.search(r"Найдено: (\d+) / (\d+)",filtered.get("text",""))
    assert m and 0<int(m.group(1))<int(m.group(2)),"Crew search did not filter"
    adb("shell","input","keyevent","4")
    if find(hierarchy(),"Закрыть"):
        tap("Закрыть")
    see("Каталог экипажа — список персонажей")
    tap("Индивидуальный ИИ экипажа")
    see("Пока нет экземпляров экипажа.")
    tap("Закрыть")
    tap("Корабль")
    tap("Открыть конструктор корабля")
    see("Мои корабли")
    see("Корпус")
    tap("Закрыть")
    tap("Каталог")
    tap("Открыть каталог отсеков")
    see("Каталог отсеков")
    tap("Закрыть")
    tap("ИИ")
    tap("Шаблон")
    see("Применить шаблон?")
    tap("Добавить строки")
    # The fresh emulator's first stored template has six exact catalogue rows.
    see("Профиль:", prefix=True, swipes=2)
    root = hierarchy()
    assert any("Команд: 6 / 50" in n.get("text", "") for n in root.iter("node")
               if n.get("package") == PACKAGE), "Template did not create six rows"
    tap("Автооптимизатор вариантов ИИ", swipes=4)
    tap("Только готовые пары")
    see("Кандидатов: 6", prefix=True)
    tap("Автоматически оценить по целям и состояниям", swipes=4)
    see("Цели и состояния")
    # A and B independently desire the catalogue action paired with None.
    # Under the explicit compatibility assumption, this known pair scores +2.
    for state in ("A", "B"):
        tap(f"Ситуация {state}: желаемое действие", description=True, swipes=5)
        tap("Установить нулевую мощность")
    tap("В этой условной проверке считать пары допустимыми", prefix=True, swipes=5)
    tap("Заполнить оценки")
    tap("Перебрать")
    see("Лучшие варианты (", prefix=True)
    tap("TOP 1", prefix=True)
    see("Вариант AI")
    see("Средняя условная полезность: 2.00", prefix=True)
    tap("Сохранить отдельным")
    see("Новый сценарий, 1 строк")
    tap("Сохранить")
    see("Создан отдельный сценарий", prefix=True)
    tap("Основной — оптимизация", swipes=6, toward_top=True)
    tap("Основной")
    node = locate("Профиль:", prefix=True, swipes=3)
    assert "Команд: 6 / 50" in node.get("text", ""), "Original six-row script did not survive candidate save"
    tap("Автооптимизатор вариантов ИИ", swipes=4)
    tap("Только готовые пары")
    tap("Автоматическая проверка 32 ситуаций", swipes=4)
    see("Матрица целей — 32 ситуации")
    tap("Считать пары допустимыми только в этой гипотезе",prefix=True,swipes=4)
    tap("Эволюционный многоцелевой поиск",prefix=True,swipes=4)
    tap("Перебрать")
    see("Эволюция:",prefix=True)
    tap("Рекомендован по весам",prefix=True)
    see("Почему выбран этот вариант")
    tap("Назад")
    tap("Закрыть")
    tap("Лаборатория ИИ — эксперименты",swipes=4)
    see("Локальная лаборатория ИИ")
    tap("Новый эксперимент")
    see("План эксперимента")
    tap("Отмена")
    tap("Расширенный анализ условий и конфликтов",swipes=5,toward_top=True)
    see("Расширенный анализ ИИ")
    tap("Два состояния вручную")
    tap("32 состояния маскировки/экипажа/HP отсека")
    tap("Анализировать")
    see("Покрытие условий и конфликты")
    see("Состояний: 32",prefix=True)
    tap("Строки")
    tap("1.",prefix=True)
    see("Покрытие строки 1")
    tap("Закрыть")
    # Insert two commands at once via the same editor used for clipboard content.
    tap("Импорт сценария ИИ",swipes=9,toward_top=True)
    see("Импорт сценария из текста")
    tap("Текст ИИ для пакетного импорта",description=True)
    adb("shell","input","text","C001%sA035")
    adb("shell","input","keyevent","66")
    adb("shell","input","text","C001%sA036")
    adb("shell","input","keyevent","4")
    see("Распознано: 2 строк",prefix=True,swipes=5)
    tap("Добавить все")
    node=locate("Профиль:",prefix=True,swipes=4)
    assert "Команд: 8 / 50" in node.get("text",""),"Bulk append did not add both rows"
    check_process(pid)
    print("Functional smoke passed: catalogue search, individual crew, automatic goal and separate save, evolution, research, expanded coverage and bulk AI paste.", flush=True)
    multi_room_battle_smoke()
    room_drop_smoke()


if __name__ == "__main__":
    try:
        main()
    except Exception:
        # Only a synthetic fresh CI emulator is in scope; print its last visible
        # Companion labels, not other packages or a full device dump.
        try:
            for n in hierarchy().iter("node"):
                if n.get("package") == PACKAGE and n.get("text"):
                    print("UI:", n.get("text"), flush=True)
        except Exception:
            pass
        raise
