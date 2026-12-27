package com.kltyton.sortie.hangar;

import net.minecraft.world.phys.Vec3;

/** Run with the mapped Minecraft classpath, without starting a level. */
public final class EscortPursuitChecks {
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    public static void main(String[] args){
        var path=new EscortPursuit();
        check(path.trail(9,Vec3.ZERO)==null,"empty trace");
        for(int i=0;i<=30;i++)path.observe(new Vec3(0,0,i),Vec3.ZERO);
        for(int i=1;i<=30;i++)path.observe(new Vec3(i,0,30),Vec3.ZERO);
        var curve=path.trail(8,new Vec3(0,0,13));
        check(curve!=null&&Math.abs(curve.x)<.01&&curve.z>13&&curve.z<25,"cut inside bend");
        var finalSlot=path.trail(8,new Vec3(21,0,30));
        check(finalSlot.distanceToSqr(new Vec3(22,0,30))<.01,"spacing on exit");
        check(path.regroup(40,30)&&path.regroup(24,30)&&!path.regroup(15,30),"regroup hysteresis");
        path.reset();
        check(path.trail(6,Vec3.ZERO)==null&&!path.regroup(24,30),"hold reset");
        for(int i=0;i<500;i++){
            var here=new Vec3(.7*i,0,0);
            check(!path.stuck(here,18,9),"false recovery at cruise");
        }
        path.reset();
        for(int i=0;i<60;i++)check(!path.stuck(Vec3.ZERO,28,9),"premature recovery");
        check(path.stuck(Vec3.ZERO,28,9),"blocked vehicle");
        for(boolean water:new boolean[]{false,true}){
            path.reset();
            double follow=-40,cruise=0;
            for(int tick=0;tick<360;tick++){
                double lead=tick*.94;
                Vec3 speed=path.observe(new Vec3(0,0,lead),Vec3.ZERO);
                double gap=lead-8+3*speed.z-follow;
                double goal=EscortPursuit.speed(speed.z,gap,0,false,false,water,false);
                cruise+=Math.max(-.06,Math.min(water?.034:.043,goal-cruise));
                if(goal==0)cruise=0;
                follow+=cruise;
                if(tick>165)check(lead-follow<15&&lead-follow>4,"catch-up or unsafe overrun at "+tick);
            }
        }
        path.reset();
        path.observe(Vec3.ZERO,new Vec3(0,0,1));
        Vec3 old=path.course(new Vec3(0,0,1),true);
        for(int i=1;i<=70;i++){
            path.observe(new Vec3(i,0,0),new Vec3(1,0,0));
            Vec3 current=path.course(new Vec3(1,0,0),true);
            check(old.dot(current)>.946&&Math.abs(current.length()-1)<1e-5,"formation snapped during a turn");
            old=current;
        }
        check(old.x>.999&&path.bend()<.001,"failed to reacquire heading");
        check(Math.abs(path.pitch(83,0))<=8,"following a stale nose-down angle");
        path.reset();
        path.observe(Vec3.ZERO,new Vec3(0,1,1));
        check(Math.abs(path.pitch(-48,0)+48)<.01&&path.pitch(-48,4)<-48,"missed climbing turn");
        check(EscortPursuit.speed(2.4,15,0,true,false,false,false)>2,"jet formation");
        check(EscortPursuit.speed(.9,0,0,false,false,false,false)==0,"no overshoot at rest");
        check(EscortPursuit.convoy(.25,-5,.1)==0,"turning back after overtaking");
        check(EscortPursuit.convoy(0,.32,1)==0,"creeping while parked");
        check(EscortPursuit.convoy(.83,100,0)>1.35,"catch-up velocity");
        check(Math.abs(EscortPursuit.convoy(.36,0,0)-.36)<1e-6,"steady lead");
        path.reset();
        for(int i=0;i<=160;i++)path.observe(new Vec3(0,0,i),Vec3.ZERO);
        for(double lane:new double[]{-2.42,3.5,0}){
            check(path.sameStraight(new Vec3(lane,0,35),new Vec3(lane,0,149),new Vec3(0,0,1)),
                    "straight rejoin should keep original lane");
        }
        for(int i=1;i<=70;i++)path.observe(new Vec3(i,0,160),Vec3.ZERO);
        check(!path.sameStraight(new Vec3(0,0,35),new Vec3(60,0,160),new Vec3(1,0,0)),"cut corner");
        check(path.sameStraight(new Vec3(33,0,160),new Vec3(60,0,160),new Vec3(1,0,0)),"old corner behind escort");
        var delayed=path.trail(17,new Vec3(0,0,35));
        check(delayed!=null&&Math.abs(delayed.x)<.01&&delayed.z>35&&delayed.z<46,"lost long route");
        System.out.println("OK pursuit: corner, spacing, hold/resume, stall, moving convoy, road, water, jet");
    }
}
