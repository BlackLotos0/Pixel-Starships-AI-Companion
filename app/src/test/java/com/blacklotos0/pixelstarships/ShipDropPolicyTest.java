package com.blacklotos0.pixelstarships;

import com.blacklotos0.pixelstarships.core.ShipHullGrid;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShipDropPolicyTest {
    private final ShipHullGrid hull=new ShipHullGrid(3,3,"010111010");
    @Test public void deliberateDropOutsideKnownHullOrViewReturns(){
        assertTrue(ShipDropPolicy.returnToInventory(true,false,false,20,20,300,300,0,0,hull));
        assertTrue(ShipDropPolicy.returnToInventory(true,false,false,-5,20,300,300,1,1,hull));
        assertTrue(ShipDropPolicy.returnToInventory(true,false,false,300,20,300,300,1,1,hull));
    }
    @Test public void tapCancelPinchAndInHullDropNeverReturn(){
        assertFalse(ShipDropPolicy.returnToInventory(false,false,false,20,20,300,300,0,0,hull));
        assertFalse(ShipDropPolicy.returnToInventory(true,true,false,20,20,300,300,0,0,hull));
        assertFalse(ShipDropPolicy.returnToInventory(true,false,true,20,20,300,300,0,0,hull));
        assertFalse(ShipDropPolicy.returnToInventory(true,false,false,150,150,300,300,1,1,hull));
        assertFalse(ShipDropPolicy.returnToInventory(true,false,false,20,20,300,300,0,0,new ShipHullGrid(3,3,"")));
    }
}
