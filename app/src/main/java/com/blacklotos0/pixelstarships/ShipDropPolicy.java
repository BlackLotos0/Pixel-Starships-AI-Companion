package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.core.ShipHullGrid;

/** Pointer release outside the drawable ship is meaningfully different from an invalid placement inside it. */
final class ShipDropPolicy {
    private ShipDropPolicy(){}
    static boolean returnToInventory(boolean dragged,boolean cancelled,boolean pinched,double x,double y,
                                     int viewWidth,int viewHeight,int pointerColumn,int pointerRow,ShipHullGrid hull){
        if(!dragged||cancelled||pinched||hull==null||!Double.isFinite(x)||!Double.isFinite(y)||viewWidth<=0||viewHeight<=0)
            return false;
        return x<0||y<0||x>=viewWidth||y>=viewHeight||!hull.isPlayable(pointerColumn,pointerRow);
    }
}
