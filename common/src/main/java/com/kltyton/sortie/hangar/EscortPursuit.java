package com.kltyton.sortie.hangar;

import java.util.ArrayDeque;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Small, distance-sampled trace of the leader. A bend is followed in road
 * order, not cut across by steering straight through the inside wall. */
final class EscortPursuit {
    private final ArrayDeque<Vec3> track=new ArrayDeque<>(64);
    private Vec3 prior,velocity,checkpoint;
    private int stalled;
    private double previousGap;
    private boolean closing;
    private int stationary;

    void reset(){
        track.clear();prior=velocity=checkpoint=null;closing=false;stalled=stationary=0;
    }
    Vec3 observe(Vec3 center,Vec3 fallback){
        Vec3 measured=prior==null?fallback:center.subtract(prior);
        if(measured.lengthSqr()>144){reset();measured=Vec3.ZERO;}
        prior=center;
        if(track.isEmpty()||center.distanceToSqr(track.getLast())>=2.25){
            if(track.size()==64)track.removeFirst();
            track.addLast(center);
        }
        stationary=measured.horizontalDistanceSqr()<.000225?Math.min(2,stationary+1):0;
        velocity=velocity==null?measured:velocity.lerp(measured,.38);
        // Do not project a stopped leader several metres down the road.
        if(stationary>=2)velocity=velocity.multiply(0,1,0);
        return velocity;
    }
    Vec3 trail(double back,Vec3 from){
        if(prior==null||track.isEmpty()||back<=0)return null;
        Vec3 ahead=prior,goal=null;
        var samples=track.descendingIterator();
        double left=back;
        while(samples.hasNext()){
            var p=samples.next();
            double segment=p.distanceTo(ahead);
            if(segment>=left&&segment>.001){
                goal=ahead.lerp(p,left/segment);
                break;
            }
            left-=segment;ahead=p;
        }
        // An incomplete trace covers less than one spacing. Do not pull
        // the last car to the first observed location on a standing start.
        if(goal==null)return null;
        // Pick the nearest sample behind our desired station and look a few
        // metres forward from it. A following car should actually take the bend.
        Vec3 closest=goal;
        double best=from.distanceToSqr(goal);
        if(best<20)return goal;
        while(samples.hasNext()){
            var p=samples.next();
            double dist=from.distanceToSqr(p);
            if(dist+1<best){closest=p;best=dist;}
        }
        if(closest==goal)return goal;
        boolean found=false;
        for(var p:track){
            if(p==closest)found=true;
            if(found&&p.distanceToSqr(closest)>=14)return p.distanceToSqr(prior)<back*back?goal:p;
        }
        return goal;
    }
    boolean regroup(double gap,double radius){
        if(gap>radius)closing=true;
        else if(gap<radius*.66)closing=false;
        return closing;
    }
    boolean stuck(Vec3 at,double gap,double tolerance){
        if(checkpoint==null||gap<=tolerance||gap<previousGap-2){
            checkpoint=at;stalled=0;previousGap=gap;return false;
        }
        stalled++;
        // A slow turn is allowed time. Only long deadlocks or a fruitless loop
        // count; a correctly following unit keeps making progress in world space.
        if(stalled<60)return false;
        double moved=at.distanceToSqr(checkpoint);
        if(moved<2.25)return true;
        if(gap<=previousGap+3&&moved>=16){
            checkpoint=at;previousGap=gap;stalled=0;return false;
        }
        return stalled>=140&&gap>tolerance*1.5;
    }
    static double speed(double pace,double gap,double rudder,boolean flying,boolean rotor,boolean boat,boolean runway){
        if(flying&&!rotor)return Mth.clamp(pace,.42,9);
        double max=flying?4.2:runway?2.2:boat?1.65:1.85;
        double ceiling=Math.max(max,Math.min(flying?7:3,pace*1.3));
        double desired=pace+Math.min(gap*.034,Math.max(.32,pace*.55));
        double braking=Math.sqrt(Math.max(0,gap-.3)*(flying?.28:.15));
        return Math.min(ceiling,Math.min(desired,braking))*Mth.clamp(1-Math.abs(rudder)/95,0,1);
    }
}
