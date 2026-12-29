package com.blacklotos0.pixelstarships.core;

public enum CrewStat {
    HP("hp", "HP"),
    PILOT("pilot", "Пилотирование"),
    ATTACK("attack", "Атака"),
    REPAIR("repair", "Ремонт"),
    WEAPON("weapon", "Оружие"),
    SCIENCE("science", "Наука"),
    ENGINE("engine", "Двигатель"),
    RESEARCH("research", "Исследования");

    private final String apiKey;
    private final String displayName;

    CrewStat(String apiKey, String displayName) {
        this.apiKey = apiKey;
        this.displayName = displayName;
    }

    public String getApiKey() { return apiKey; }
    public String getDisplayName() { return displayName; }
}
