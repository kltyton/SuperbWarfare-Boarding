package com.kltyton.sortie.hangar;

import java.util.ArrayDeque;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Small, distance-sampled trace of the leader. A bend is followed in road
 * order, not cut across by steering straight through the inside wall. */
final class EscortPursuit {
    private final ArrayDeque<Vec3> track=new ArrayDeque<>(192);
    private Vec3 prior,velocity,checkpoint;
    private int stalled;
    private double previousGap;
    private boolean closing;
    private int stationary;
    private Vec3 course;
    private double curvature,anticipation;

    void reset(){
        track.clear();prior=velocity=checkpoint=course=null;curvature=anticipation=0;closing=false;stalled=stationary=0;
    }
    Vec3 observe(Vec3 center,Vec3 fallback){
        Vec3 measured=prior==null?fallback:center.subtract(prior);
        if(measured.lengthSqr()>144){reset();measured=Vec3.ZERO;}
        prior=center;
        if(track.isEmpty()||center.distanceToSqr(track.getLast())>=2.25){
            if(track.size()==192)track.removeFirst();
            track.addLast(center);
        }
        stationary=measured.horizontalDistanceSqr()<.000225?Math.min(2,stationary+1):0;
        velocity=velocity==null?measured:velocity.lerp(measured,.38);
        // Do not project a stopped leader several metres down the road.
        if(stationary>=2)velocity=velocity.multiply(0,1,0);
        return velocity;
    }
    // Follow the direction of travel without snapping to raw yaw at
    // walking speed. Predict the turn of a moving formation, not just
    // the translation of its centre.
    Vec3 course(Vec3 facing,boolean flight){
        double pace=velocity==null?0:velocity.horizontalDistance();
        Vec3 observed=pace>.06&&velocity.dot(facing)>.03
                ?velocity.multiply(1,0,1).normalize():facing;
        if(course==null)course=observed;
        double angle=Math.atan2(course.z*observed.x-course.x*observed.z,course.dot(observed));
        double change=Mth.clamp(angle*(flight?.49:.57),-.14,.14);
        course=rotate(course,change);
        curvature=curvature*.65+change*.35;
        // Bound the combined turn, including the first prediction and its
        // release when crossing taxi speed in either direction.
        double target=flight?Mth.clamp(curvature*5,-.32,.32)*Mth.clamp((pace-.16)/.36,0,1):0;
        anticipation+=Mth.clamp(target-anticipation,-.065,.065);
        return rotate(course,anticipation);
    }
    private static Vec3 rotate(Vec3 dir,double a){
        double c=Math.cos(a),s=Math.sin(a);
        return new Vec3(dir.x*c+dir.z*s,0,dir.z*c-dir.x*s);
    }
    float pitch(float nose,double altitudeError){
        // A model can retain a stale nose-down angle after a change of pilot.
        // Retain a small angle of attack, but fly along the measured track.
        double slope=-Math.toDegrees(Math.atan2(velocity.y,Math.max(.42,velocity.horizontalDistance())));
        double attack=Mth.clamp(Mth.wrapDegrees(nose-slope),-6,8);
        return (float)Mth.clamp(slope+attack+Mth.clamp(-altitudeError*.8,-9,9),-78,78);
    }
    double bend(){return Math.abs(curvature);}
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
    // A long straight gap is not a request to merge. Only trace the centre
    // line if the *remaining* road bends or the follower has left its lane.
    boolean sameStraight(Vec3 at,Vec3 station,Vec3 heading){
        if(prior==null)return false;
        Vec3 gap=station.subtract(at);
        if(gap.dot(heading)<-2||Math.abs(gap.x*heading.z-gap.z*heading.x)>2.25)return false;
        var samples=track.descendingIterator();
        while(samples.hasNext()){
            var p=samples.next();
            double x=p.x-prior.x,z=p.z-prior.z;
            if(Math.abs(x*heading.z-z*heading.x)>1.65)return false;
            if((p.x-at.x)*heading.x+(p.z-at.z)*heading.z<0)break;
        }
        return true;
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
    static double convoy(double lead,double along,double lateral){
        // Along is signed. Overshooting must reduce throttle, even when
        // the absolute distance to the moving marker starts to increase.
        if(lead<.018&&along<.95)return 0;
        double closing=Mth.clamp(along*.071,-lead,Math.max(.45,Math.min(1.22,lead*.65+.22)));
        return Math.max(0,lead+closing)*Mth.clamp(1-Math.abs(lateral)*.026,.72,1);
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
