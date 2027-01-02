package com.blacklotos0.pixelstarships;
import com.blacklotos0.pixelstarships.core.CrewRoutePlanner;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class CrewRoutePlannerTest {
    private CrewRoutePlanner.Room r(String id,int x,int y,int w,int h,boolean lift,Integer occupied,Double hp,Double maxHp){
        return new CrewRoutePlanner.Room(id,id,x,y,w,h,1,lift,occupied,hp,maxHp);
    }
    @Test public void liftOnlyVerticalAndStaminaAndRepairEta(){
        CrewRoutePlanner p=new CrewRoutePlanner(4,4,"",Arrays.asList(r("start",0,0,2,2,false,1,10.0,10.0),r("lift",2,0,1,4,true,0,null,null),r("target",0,2,2,2,false,1,5.0,10.0),r("blocked",3,0,1,1,false,0,null,null)));
        List<CrewRoutePlanner.Route> routes=p.routes("start",new CrewRoutePlanner.Inputs(1.0,2.0,1.0,1.0,Collections.singletonMap(1,1.0),2.0));
        CrewRoutePlanner.Route target=routes.get(2);
        assertTrue(target.reachable);assertEquals(4,target.walkCells);assertEquals(2,target.liftCells);
        assertEquals(5.0,target.arrivalSeconds,1e-8);assertEquals(7.5,target.repairCompleteSeconds,1e-8);
        assertEquals(0,target.remainingStamina,1e-8);
    }
    @Test public void noLiftIsUnreachableAndFullRoomWaits(){
        CrewRoutePlanner p=new CrewRoutePlanner(3,3,"",Arrays.asList(r("start",0,0,1,1,false,1,1.0,1.0),r("full",1,0,1,1,false,1,1.0,1.0),r("unknown",2,0,1,1,false,null,1.0,1.0),r("down",0,1,1,1,false,0,1.0,1.0)));
        List<CrewRoutePlanner.Route> routes=p.routes("start",new CrewRoutePlanner.Inputs(1.0,2.0,0.0,null,null,null));
        assertTrue(routes.get(1).full());assertEquals(1.0,routes.get(1).travelSeconds,0);assertNull(routes.get(1).arrivalSeconds);
        assertEquals(2.0,routes.get(2).travelSeconds,0);assertNull(routes.get(2).arrivalSeconds);
        assertFalse(routes.get(3).reachable);
    }
    @Test public void missingRatesStayUnknownAndDestroyedRoomStillWalkable(){
        CrewRoutePlanner p=new CrewRoutePlanner(3,1,"",Arrays.asList(r("s",0,0,1,1,false,1,1.0,1.0),r("ruined",1,0,1,1,false,0,0.0,1.0),r("t",2,0,1,1,false,0,1.0,1.0)));
        CrewRoutePlanner.Route route=p.routes("s",new CrewRoutePlanner.Inputs(null,null,null,null,null,null)).get(2);
        assertTrue(route.reachable);assertEquals(2,route.walkCells);assertNull(route.travelSeconds);assertNull(route.arrivalSeconds);
    }
}
