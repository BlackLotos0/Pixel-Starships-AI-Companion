package com.blacklotos0.pixelstarships.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Calculates only exact room-name/level matches from the verified partial energy snapshot. */
public final class EnergyBalanceCalculator {
    private EnergyBalanceCalculator() { }

    public static final class InstalledRoom {
        public final String name;
        public final int level;
        public InstalledRoom(String name, int level) {
            this.name = name == null ? "" : name.trim(); this.level = level;
        }
    }

    public static final class EnergyRecord {
        public final String name;
        public final int power;
        public final int[] levels;
        public final boolean generator;
        public final String source;
        public EnergyRecord(String name, int power, int[] levels, boolean generator, String source) {
            this.name = name == null ? "" : name.trim(); this.power = power;
            this.levels = levels == null ? new int[0] : levels.clone();
            this.generator = generator; this.source = source == null ? "" : source;
        }
        boolean matches(String roomName, int roomLevel) {
            if (!name.equals(roomName) || roomLevel < 1) return false;
            for (int level : levels) if (level == roomLevel) return true;
            return false;
        }
    }

    public static final class Result {
        public final int generation;
        public final int consumption;
        public final int matchedRooms;
        public final int totalRooms;
        public final List<String> unknownRooms;
        Result(int generation, int consumption, int matchedRooms, int totalRooms, List<String> unknownRooms) {
            this.generation = generation; this.consumption = consumption;
            this.matchedRooms = matchedRooms; this.totalRooms = totalRooms;
            this.unknownRooms = Collections.unmodifiableList(new ArrayList<>(unknownRooms));
        }
        public int knownDifference() { return generation - consumption; }
        public boolean isComplete() { return unknownRooms.isEmpty(); }
    }

    public static Result calculate(List<InstalledRoom> installed, List<EnergyRecord> snapshot) {
        int generation = 0, consumption = 0, matched = 0;
        List<String> unknown = new ArrayList<>();
        if (installed == null) installed = Collections.emptyList();
        if (snapshot == null) snapshot = Collections.emptyList();
        for (InstalledRoom room : installed) {
            if (room == null || room.name.isEmpty() || room.level < 1) {
                unknown.add(room == null ? "Неизвестный отсек" : room.name + " (уровень не указан)");
                continue;
            }
            EnergyRecord match = null;
            for (EnergyRecord record : snapshot) {
                if (record != null && record.matches(room.name, room.level)) { match = record; break; }
            }
            if (match == null) {
                unknown.add(room.name + " Lv" + room.level);
                continue;
            }
            matched++;
            if (match.generator) generation += match.power;
            else consumption += match.power;
        }
        return new Result(generation, consumption, matched, installed.size(), unknown);
    }
}
