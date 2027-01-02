package com.blacklotos0.pixelstarships.core;

import java.util.*;

/** Model: horizontally walk the bottom row of each installed room; vertical edges are lift cells only.
 * Geometry is a deliberately scoped approximation, not a replication of game movement. */
public final class CrewRoutePlanner {
    public static final class Room {
        public final String id,name;
        public final int x,y,width,height,level;
        public final boolean lift;
        public final Integer occupied;
        public final Double hp,maxHp;
        public Room(String id,String name,int x,int y,int w,int h,int level,boolean lift,Integer occupied,Double hp,Double maxHp){
            if(id==null||id.isEmpty()||name==null||x<0||y<0||w<1||h<1||level<0||occupied!=null&&(occupied<0||occupied>w))
                throw new IllegalArgumentException("Invalid room geometry or occupancy");
            this.id=id;this.name=name;this.x=x;this.y=y;this.width=w;this.height=h;this.level=level;this.lift=lift;this.occupied=occupied;this.hp=hp;this.maxHp=maxHp;
        }
        public Integer free(){return occupied==null?null:width-occupied;}
    }
    public static final class Inputs {
        public final Double walk,run,stamina,drain,repairRate;
        public final Map<Integer,Double> liftSpeed;
        public Inputs(Double walk,Double run,Double stamina,Double drain,Map<Integer,Double> liftSpeed,Double repairRate){
            for(Double v:new Double[]{walk,run,stamina,drain,repairRate})if(v!=null&&(!Double.isFinite(v)||v<0))throw new IllegalArgumentException("Invalid measured rate");
            if(walk!=null&&walk<=0||run!=null&&run<=0||repairRate!=null&&repairRate<=0)throw new IllegalArgumentException("Speeds and repair rate must be positive");
            Map<Integer,Double> speeds=new HashMap<>();
            if(liftSpeed!=null)for(Map.Entry<Integer,Double> e:liftSpeed.entrySet()){
                if(e.getKey()==null||e.getKey()<1||e.getValue()==null||!Double.isFinite(e.getValue())||e.getValue()<=0)throw new IllegalArgumentException("Invalid lift speed");
                speeds.put(e.getKey(),e.getValue());
            }
            this.walk=walk;this.run=run;this.stamina=stamina;this.drain=drain;this.liftSpeed=Collections.unmodifiableMap(speeds);this.repairRate=repairRate;
        }
    }
    public static final class Route {
        public final Room destination;
        public final boolean reachable;
        public final int walkCells,liftCells;
        public final Double travelSeconds,arrivalSeconds,remainingStamina,repairCompleteSeconds;
        public final List<Integer> path;
        private Route(Room room,boolean reachable,int walk,int lift,Double travel,Double seconds,Double stamina,Double completion,List<Integer> path){
            this.destination=room;this.reachable=reachable;walkCells=walk;liftCells=lift;
            travelSeconds=travel;arrivalSeconds=seconds;remainingStamina=stamina;repairCompleteSeconds=completion;this.path=Collections.unmodifiableList(path);
        }
        public Integer freeSlots(){return destination.free();}
        public boolean full(){return freeSlots()!=null&&freeSlots()==0;}
    }
    private final int cols,rows;
    private final boolean[] floor;
    private final int[] elevator;
    private final List<Room> rooms;
    private final Map<String,Integer> anchors=new HashMap<>();
    public CrewRoutePlanner(int cols,int rows,String mask,List<Room> rooms){
        if(cols<1||rows<1||cols>100||rows>100||rooms==null||rooms.size()>512)throw new IllegalArgumentException("Invalid bounded layout");
        this.cols=cols;this.rows=rows;this.rooms=new ArrayList<>(rooms);
        ShipHullGrid hull=new ShipHullGrid(cols,rows,mask);
        floor=new boolean[cols*rows];elevator=new int[cols*rows];Arrays.fill(elevator,-1);
        Set<String> ids=new HashSet<>();boolean[] occupiedCells=new boolean[floor.length];
        for(Room r:rooms){
            if(!ids.add(r.id)||(long)r.x+r.width>cols||(long)r.y+r.height>rows)throw new IllegalArgumentException("Room outside layout or duplicate identifier");
            for(int dy=0;dy<r.height;dy++)for(int dx=0;dx<r.width;dx++){
                int x=r.x+dx,y=r.y+dy;if(!hull.isPlayable(x,y))throw new IllegalArgumentException("Room outside hull mask");
                int i=y*cols+x;if(occupiedCells[i])throw new IllegalArgumentException("Overlapping rooms");occupiedCells[i]=true;
                if(r.lift){floor[i]=true;elevator[i]=r.level;}
                else if(dy==r.height-1)floor[i]=true;
            }
            // Approximate room standing spot at bottom-center cell.
            anchors.put(r.id,(r.y+r.height-1)*cols+r.x+(r.width-1)/2);
        }
    }
    public List<Route> routes(String sourceId,Inputs inputs){
        Integer source=anchors.get(sourceId);if(source==null)throw new IllegalArgumentException("Unknown source");
        int[] parent=new int[floor.length];Arrays.fill(parent,-1);parent[source]=source;
        int[] queue=new int[floor.length];int start=0,end=0;queue[end++]=source;
        while(start<end){
            int p=queue[start++],x=p%cols,y=p/cols;
            if(x>0)end=visit(p,p-1,parent,queue,end,false);
            if(x+1<cols)end=visit(p,p+1,parent,queue,end,false);
            if(y>0)end=visit(p,p-cols,parent,queue,end,true);
            if(y+1<rows)end=visit(p,p+cols,parent,queue,end,true);
        }
        List<Route> result=new ArrayList<>();
        for(Room room:rooms){
            int target=anchors.get(room.id);
            if(parent[target]<0){result.add(new Route(room,false,0,0,null,null,null,null,Collections.emptyList()));continue;}
            List<Integer> path=new ArrayList<>();int p=target;
            while(p!=source){path.add(p);p=parent[p];}path.add(source);Collections.reverse(path);
            result.add(estimate(room,path,inputs,room.id.equals(sourceId)));
        }
        return result;
    }
    private int visit(int from,int to,int[] parent,int[] queue,int end,boolean vertical){
        if(!floor[to]||parent[to]>=0||vertical&&(elevator[from]<0||elevator[to]<0))return end;
        parent[to]=from;queue[end++]=to;return end;
    }
    private Route estimate(Room room,List<Integer> path,Inputs v,boolean alreadyThere){
        int walk=0,lift=0;double time=0;boolean timing=true;
        Double stamina=v.stamina;
        for(int k=1;k<path.size();k++){
            int a=path.get(k-1),b=path.get(k);
            if(a/cols==b/cols){
                walk++;
                if(v.walk==null||stamina==null||stamina>0&&(v.run==null||v.drain==null)){timing=false;stamina=null;continue;}
                double runDistance=0,runSeconds=0;
                if(stamina>0){runSeconds=Math.min(1/v.run,v.drain==0?Double.POSITIVE_INFINITY:stamina/v.drain);
                    runDistance=Math.min(1,runSeconds*v.run);stamina=Math.max(0,stamina-runSeconds*v.drain);}
                time+=runSeconds+(1-runDistance)/v.walk;
            }else{
                lift++;
                // Mixed-level shaft boundary is not assigned an invented speed.
                Double speed=elevator[a]==elevator[b]?v.liftSpeed.get(elevator[a]):null;
                if(speed==null)timing=false;else time+=1/speed;
            }
        }
        Double arrival=timing?time:null;
        // Full destination blocks entry. Already-present member needs no extra slot.
        if(!alreadyThere&&(room.free()==null||room.free()==0))arrival=null;
        Double complete=null;
        if(arrival!=null&&room.hp!=null&&room.maxHp!=null&&room.hp>=0&&room.maxHp>=room.hp&&v.repairRate!=null)
            complete=arrival+(room.maxHp-room.hp)/v.repairRate;
        return new Route(room,true,walk,lift,timing?time:null,arrival,stamina,complete,path);
    }
}
