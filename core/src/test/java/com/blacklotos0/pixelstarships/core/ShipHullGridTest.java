package com.blacklotos0.pixelstarships.core;

import java.util.HashSet;
import java.util.Set;

public final class ShipHullGridTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        ShipHullGrid bent = new ShipHullGrid(3, 2, "110010");
        check(bent.hasKnownMask(), "valid hull metadata lost");
        check(bent.isPlayable(0, 0) && bent.isPlayable(1, 1), "valid cells hidden");
        check(!bent.isPlayable(0, 1) && !bent.isPlayable(2, 0), "empty hull cells made clickable");
        check(!bent.isPlayable(-1, 0) && !bent.isPlayable(3, 0), "outside grid accepted");
        Set<String> edges = new HashSet<>();
        int[] boundaries = {0};
        bent.forEachEdge((x1,y1,x2,y2,boundary) -> {
            check(edges.add(x1 + ":" + y1 + ":" + x2 + ":" + y2), "duplicate edge");
            if (boundary) boundaries[0]++;
        });
        check(edges.size() == 10 && boundaries[0] == 8, "L-shaped mask expected 8 perimeter + 2 inner edges");
        check(!edges.contains("2:0:3:0") && !edges.contains("0:2:1:2"), "phantom rectangular outline");
        ShipHullGrid expanded = new ShipHullGrid(3, 2, "120020");
        check(expanded.hasKnownMask() && expanded.isExpansionCell(1, 0), "extension cell missing");
        check(ShipPlacementValidator.fitsMask(1,0,1,2,3,"120020"), "occupied T2 cells rejected");
        check(!ShipPlacementValidator.fitsMask(2,0,1,1,3,"120020"), "outside hull accepted");
        int[] expandedEdges = {0};
        expanded.forEachEdge((a,b,c,d,e) -> expandedEdges[0]++);
        check(expandedEdges[0] == 10, "expansion mask silhouette incorrect");
        ShipHullGrid free = new ShipHullGrid(2, 2, "");
        check(!free.hasKnownMask(), "free grid claimed as hull");
        check(free.isPlayable(0, 0) && free.isPlayable(1, 1), "free grid fallback broken");
        int[] freeEdges = {0};
        free.forEachEdge((a,b,c,d,e) -> freeEdges[0]++);
        check(freeEdges[0] == 12, "rectangular free grid edges incorrect");
        check(!new ShipHullGrid(2, 2, "11x1").hasKnownMask(), "invalid mask claimed as valid");
        System.out.println("ShipHullGridTest passed");
    }
}
