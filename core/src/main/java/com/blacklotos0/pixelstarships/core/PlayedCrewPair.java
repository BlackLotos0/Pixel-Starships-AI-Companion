package com.blacklotos0.pixelstarships.core;

/** Validates the two names recorded for a battle without coupling them to current candidates. */
public final class PlayedCrewPair {
    private PlayedCrewPair() { }

    public static String key(String playedCrew) {
        if (playedCrew == null) {
            throw new IllegalArgumentException("Состав боя укажите как Имя + Имя.");
        }
        String[] names = playedCrew.trim().split("\\s*\\+\\s*", 2);
        if (names.length != 2 || names[0].trim().isEmpty() || names[1].trim().isEmpty()
                || names[0].trim().equalsIgnoreCase(names[1].trim())) {
            throw new IllegalArgumentException("Состав боя укажите как два разных имени: Имя + Имя.");
        }
        return BattleSimulator.crewKey(names[0].trim(), names[1].trim());
    }
}
