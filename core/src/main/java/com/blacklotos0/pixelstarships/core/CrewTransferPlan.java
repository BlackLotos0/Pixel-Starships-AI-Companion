package com.blacklotos0.pixelstarships.core;

/** Explicit user-selected modeled transfer, not a synthetic in-game command or an inferred crew route. */
public final class CrewTransferPlan {
    public final String memberId,sourceRoomId,destinationRoomId;
    public final int departureTick,travelTicks;
    public final double repairStat;
    public final Double sourceReloadStat,destinationReloadStat;
    public CrewTransferPlan(String memberId,String source,String destination,int departure,int travel,double repair,Double sourceStat,Double destinationStat){
        if(memberId==null||memberId.isEmpty()||source==null||source.isEmpty()||destination==null||destination.isEmpty()||source.equals(destination)
            ||departure<0||travel<1||departure>72000||travel>72000||!Double.isFinite(repair)||repair<0||repair>100000)
            throw new IllegalArgumentException("Invalid explicit crew transfer");
        if(sourceStat!=null)EnergyManager.crewReloadMultiplier(sourceStat);
        if(destinationStat!=null)EnergyManager.crewReloadMultiplier(destinationStat);
        this.memberId=memberId;sourceRoomId=source;destinationRoomId=destination;departureTick=departure;travelTicks=travel;
        repairStat=repair;sourceReloadStat=sourceStat;destinationReloadStat=destinationStat;
    }
}
