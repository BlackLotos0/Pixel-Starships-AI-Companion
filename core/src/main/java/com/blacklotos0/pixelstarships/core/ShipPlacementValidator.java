package com.blacklotos0.pixelstarships.core;

import java.util.List;

/** Pure geometry checks for ship-room placement. */
public final class ShipPlacementValidator {
    private ShipPlacementValidator() { }

    public static final class Placement {
        public final int x;
        public final int y;
        public final int width;
        public final int height;

        public Placement(int x, int y, int width, int height) {
            this.x = x; this.y = y; this.width = width; this.height = height;
        }
    }

    public static boolean isValidMask(String mask, int columns, int rows) {
        if (mask == null || columns < 1 || rows < 1 || mask.length() != (long) columns * rows) return false;
        for (int i = 0; i < mask.length(); i++) {
            char cell = mask.charAt(i);
            if (cell != '0' && cell != '1' && cell != '2') return false;
        }
        return true;
    }

    public static boolean fitsMask(int x, int y, int width, int height, int columns, String mask) {
        if (x < 0 || y < 0 || width < 1 || height < 1 || columns < 1) return false;
        if (mask == null || mask.isEmpty()) return true;
        if (mask.length() % columns != 0) return false;
        int rows = mask.length() / columns;
        if (!isValidMask(mask, columns, rows)) return false;
        if (x + width > columns || y + height > rows) return false;
        for (int dx = 0; dx < width; dx++) {
            for (int dy = 0; dy < height; dy++) {
                if (mask.charAt((y + dy) * columns + x + dx) == '0') return false;
            }
        }
        return true;
    }

    public static boolean overlaps(List<Placement> existing, int x, int y,
                                   int width, int height, int excludedIndex) {
        if (x < 0 || y < 0 || width < 1 || height < 1) return true;
        if (existing == null) return false;
        for (int i = 0; i < existing.size(); i++) {
            if (i == excludedIndex) continue;
            Placement room = existing.get(i);
            if (room == null) continue;
            if (room.width < 1 || room.height < 1) {
                // Unknown legacy footprint: only its saved anchor is known to be occupied.
                if (x <= room.x && x + width > room.x && y <= room.y && y + height > room.y) return true;
                continue;
            }
            if (x < room.x + room.width && x + width > room.x
                    && y < room.y + room.height && y + height > room.y) return true;
        }
        return false;
    }
}
