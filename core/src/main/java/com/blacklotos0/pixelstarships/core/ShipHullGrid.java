package com.blacklotos0.pixelstarships.core;

/** Cell occupancy and unique grid edges shared by rendering and empty-cell hit testing. */
public final class ShipHullGrid {
    @FunctionalInterface
    public interface EdgeConsumer {
        void accept(int x1, int y1, int x2, int y2, boolean boundary);
    }
    private final int columns, rows;
    private final String mask;
    public ShipHullGrid(int columns, int rows, String mask) {
        if (columns < 1 || rows < 1) throw new IllegalArgumentException("Invalid grid size");
        this.columns = columns;
        this.rows = rows;
        this.mask = (long) columns * rows <= Integer.MAX_VALUE
                && ShipPlacementValidator.isValidMask(mask, columns, rows) ? mask : "";
    }
    public boolean hasKnownMask() { return !mask.isEmpty(); }
    public boolean isPlayable(int x, int y) {
        return x >= 0 && x < columns && y >= 0 && y < rows
                && (mask.isEmpty() || mask.charAt(y * columns + x) != '0');
    }
    public boolean isExpansionCell(int x, int y) { return isPlayable(x, y) && hasKnownMask() && mask.charAt(y * columns + x) == '2'; }
    public void forEachEdge(EdgeConsumer consumer) {
        for (int y = 0; y < rows; y++) for (int x = 0; x < columns; x++) {
            if (!isPlayable(x, y)) continue;
            consumer.accept(x, y, x, y + 1, !isPlayable(x - 1, y));
            consumer.accept(x, y, x + 1, y, !isPlayable(x, y - 1));
            if (!isPlayable(x + 1, y)) consumer.accept(x + 1, y, x + 1, y + 1, true);
            if (!isPlayable(x, y + 1)) consumer.accept(x, y + 1, x + 1, y + 1, true);
        }
    }
}
