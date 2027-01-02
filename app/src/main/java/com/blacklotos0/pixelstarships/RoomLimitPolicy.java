package com.blacklotos0.pixelstarships;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Evidence-scoped ship room caps. Unknown hull/room caps are deliberately not guessed. */
final class RoomLimitPolicy {
    private RoomLimitPolicy() { }

    static int limitFor(int hullLevel, String roomName) {
        String key = canonical(roomName);
        if (key.isEmpty()) return -1;
        if (hullLevel == 12) return hull12().containsKey(key) ? hull12().get(key) : -1;
        if (hullLevel == 14) {
            if ("plasma discharger".equals(key)) return 3;
            if ("missile pod".equals(key)) return 3;
            if ("small weapons platform".equals(key)) return 2;
            return -1;
        }
        return -1;
    }

    static int count(JSONArray placements, String roomName) {
        String wanted = canonical(roomName);
        int count = 0;
        if (placements == null || wanted.isEmpty()) return 0;
        for (int i = 0; i < placements.length(); i++) {
            JSONObject item = placements.optJSONObject(i);
            if (item != null && wanted.equals(canonical(item.optString("name", "")))) count++;
        }
        return count;
    }

    static String violation(JSONArray placements, int hullLevel, String proposedRoomName) {
        int limit = limitFor(hullLevel, proposedRoomName);
        if (limit < 0) return null;
        int current = count(placements, proposedRoomName);
        if (current >= limit) return "Лимит для «" + proposedRoomName + "» на корпусе Lv" + hullLevel
                + " уже достигнут: " + current + "/" + limit + ".";
        return null;
    }

    static String firstViolation(JSONArray placements, int hullLevel) {
        if (placements == null) return null;
        for (int i = 0; i < placements.length(); i++) {
            JSONObject item = placements.optJSONObject(i);
            if (item == null) continue;
            String name = item.optString("name", "");
            int limit = limitFor(hullLevel, name);
            int current = count(placements, name);
            if (limit >= 0 && current > limit) return "Лимит для «" + name + "» на корпусе Lv" + hullLevel
                    + " превышен: " + current + "/" + limit + ".";
        }
        return null;
    }

    static String summary(JSONArray placements, int hullLevel) {
        if (hullLevel != 12 && hullLevel != 14)
            return "Лимиты отсеков для Hull " + (hullLevel > 0 ? "Lv" + hullLevel : "неизвестного уровня")
                    + " пока не подтверждены; размещение не ограничивается догадками.";
        Map<String, Integer> limits = hullLevel == 12 ? hull12() : hull14();
        StringBuilder result = new StringBuilder("Лимиты Hull Lv").append(hullLevel).append(": ");
        boolean first = true;
        for (Map.Entry<String, Integer> entry : limits.entrySet()) {
            int used = count(placements, entry.getKey());
            if (used == 0) continue;
            if (!first) result.append("; ");
            result.append(entry.getKey()).append(' ').append(used).append('/').append(entry.getValue());
            first = false;
        }
        if (first) result.append("пока нет отсеков с заданным лимитом");
        if (hullLevel == 14) result.append(". Подтверждены Plasma Discharger=3, Missile Pod=3 и Small Weapons Platform=2; остальные лимиты неизвестны");
        else result.append(". Основа: предоставленный список Hull 12; привязка к фракции/корпусу требует проверки");
        return result.toString();
    }

    private static Map<String, Integer> hull12() {
        Map<String, Integer> m = new LinkedHashMap<>();
        put(m, 2, "Mineral Mining Laser", "Bolter", "Missile Launcher", "Plasma Discharger");
        put(m, 2, "Small Weapons Platform");
        put(m, 1, "Teleport", "Medium Weapons Platform", "Hangar",
                "EMP Cannon", "Ion Cannon", "Superweapon");
        put(m, 60, "Armor");
        put(m, 5, "Small Beacon");
        put(m, 3, "Security Gate");
        put(m, 2, "Engine", "Anti Craft Laser");
        put(m, 1, "Shield Generator", "Shield Battery", "Cloak Generator", "Radar", "Android Studio",
                "Defense Platform", "Command Center", "Fleet Council");
        put(m, 40, "Lift");
        put(m, 20, "Service Vent");
        put(m, 3, "Small Reactor", "Bedroom");
        put(m, 1, "Fusion Reactor", "Bridge", "Gym", "Academy", "Laboratory", "Med Bay");
        return m;
    }

    private static Map<String, Integer> hull14() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("plasma discharger", 3);
        m.put("missile pod", 3);
        m.put("small weapons platform", 2);
        return m;
    }

    private static void put(Map<String, Integer> map, int limit, String... names) {
        for (String name : names) map.put(canonical(name), limit);
    }

    private static String canonical(String name) {
        if (name == null) return "";
        String value = name.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        value = value.replaceAll("\\s+", " ");
        if ("armour".equals(value)) return "armor";
        if ("nuclear".equals(value) || "hwacha".equals(value)) return "superweapon";
        if ("missile pod launcher".equals(value)) return "missile pod";
        return value;
    }
}
