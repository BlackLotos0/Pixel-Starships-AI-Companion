package com.blacklotos0.pixelstarships.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class AiRuleCatalog {
    private static final Map<Integer, Entry> CONDITIONS;
    private static final Map<Integer, Entry> ACTIONS;

    static {
        Map<Integer, Entry> conditions = new HashMap<>();
        add(conditions, 1, "None", 0);
        add(conditions, 18, "Enemy Ship has Shields", 0);
        add(conditions, 33, "Friendly Room HP < 100%", 0);
        add(conditions, 53, "Current HP <= 50%", 94);
        add(conditions, 54, "Current HP <= 25%", 95);
        add(conditions, 69, "Target Room HP < 100%", 96);
        add(conditions, 70, "Target Room Has Enemy Crew", 96);
        add(conditions, 74, "Target Room Destroyed", 96);
        CONDITIONS = Collections.unmodifiableMap(conditions);

        Map<Integer, Entry> actions = new HashMap<>();
        add(actions, 3, "Increase Power By 1", 0);
        add(actions, 6, "Target Enemy Shield Room", 0);
        add(actions, 21, "Target Random Enemy Room", 0);
        add(actions, 29, "Target Condition Room", 0);
        add(actions, 34, "Use Special Power", 0);
        add(actions, 58, "Do Not Use Special Power", 0);
        add(actions, 85, "Skip Next Power Action", 213);
        add(actions, 86, "Skip Next Target Action", 213);
        add(actions, 87, "Skip Next Ammo Action", 213);
        add(actions, 88, "Skip Next Special Power Action", 213);
        ACTIONS = Collections.unmodifiableMap(actions);
    }

    private AiRuleCatalog() {
    }

    public static Entry condition(int id) {
        return CONDITIONS.get(id);
    }

    public static Entry action(int id) {
        return ACTIONS.get(id);
    }

    public static int conditionCount() {
        return CONDITIONS.size();
    }

    public static int actionCount() {
        return ACTIONS.size();
    }

    private static void add(Map<Integer, Entry> destination, int id, String name, int requiredResearch) {
        destination.put(id, new Entry(name, requiredResearch));
    }

    public static final class Entry {
        private final String name;
        private final int requiredResearch;

        private Entry(String name, int requiredResearch) {
            this.name = name;
            this.requiredResearch = requiredResearch;
        }

        public String getName() {
            return name;
        }

        public int getRequiredResearch() {
            return requiredResearch;
        }
    }
}
