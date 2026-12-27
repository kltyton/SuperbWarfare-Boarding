package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.CrewAssignment;
import com.kltyton.sortie.hangar.VehicleGeometry;
import com.kltyton.sortie.hangar.Vehicles;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One continuous walk, introduction and turn towards the selected vehicle. */
final class PilotShow {
    private Vec3 previous,at,goal,start;
    private Entity subject;
    private int clock;
    private float oldYaw,yaw;
    private double stride,advance,motion,arc,oldArc,turning,oldTurning;
    void reset(){previous=at=start=goal=null;subject=null;advance=motion=stride=arc=oldArc=turning=oldTurning=0;}
    private static double ease(double u){u=Mth.clamp(u,0,1);return u*u*(3-2*u);}
    static Vec3 support(Entity v,Vec3 point){return support(v.level(),point);}
    static Vec3 support(net.minecraft.world.level.Level level,Vec3 point){
        for(int i=1;i>=-2;i--){
            BlockPos floor=BlockPos.containing(point).above(i);
            if(!level.hasChunkAt(floor)||!level.getFluidState(floor).isEmpty())continue;
            var shape=level.getBlockState(floor).getCollisionShape(level,floor);
            if(shape.isEmpty())continue;
            Vec3 feet=new Vec3(point.x,floor.getY()+shape.max(net.minecraft.core.Direction.Axis.Y),point.z);
            if(level.noCollision(new AABB(feet.x-.29,feet.y+.01,feet.z-.29,feet.x+.29,feet.y+2,feet.z+.29)))return feet;
        }
        return null;
    }
    private void station(Entity v,int seat){
        var size=VehicleGeometry.profile(v);
        double side=seat==2?1:-1;
        goal=start=null;
        for(int i=0;i<12&&goal==null;i++){
            double x=side*(1.24+.31*seat);
            double z=size.halfLength()+1.35;
            if(i>0){x=side*(size.halfWidth()+.95+.87*((i-1)/2));z=size.halfLength()*.5;}
            if(i>0&&i%2==0)x=-x;
            Vec3 end=support(v,GroundCrew.at(v,x,0,z));
            if(end==null)continue;
            goal=end;start=end;
            for(int k=1;k<=12;k++){
                Vec3 a=support(v,GroundCrew.at(v,x+Math.signum(x)*.17*k,0,z-.067*k));
                if(a==null||Math.abs(a.y-end.y)>.2||VehicleGeometry.bounds(v,v.position()).inflate(.42).contains(a))break;
                start=a;
            }
        }
    }
    private static float bearing(Vec3 delta){return (float)Math.toDegrees(Math.atan2(-delta.x,delta.z));}
    void tick(Entity v,int seat,int elapsed,boolean leader,CrewAssignment pilot){
        if(v==null||!leader&&seat==0){reset();return;}
        clock=leader?86+elapsed:elapsed;
        if(subject!=v||leader!=(lastLeader)){
            boolean introduction=subject==null||leader!=lastLeader;
            lastLeader=leader;subject=v;station(v,leader?0:seat);
            if(goal==null){at=null;return;}
            if(introduction||at==null||VehicleGeometry.bounds(v,v.position()).inflate(.42).contains(at)){
                at=introduction?start:goal;
                yaw=start.distanceToSqr(goal)>.02?bearing(goal.subtract(start)):v.getYRot();
            }
        }
        if(at==null||goal==null)return;
        previous=at;oldYaw=yaw;
        Vec3 to=goal.subtract(at);
        double speed=.102*ease((clock+2)/7.)*(.33+.67*ease(to.length()/.63));
        advance=Math.min(speed,to.length());
        if(advance>0){
            Vec3 next=support(v,at.add(to.normalize().scale(advance)));
            if(next!=null&&Math.abs(next.y-at.y)<.32)at=next;else advance=0;
        }
        motion+=Mth.clamp(advance/.102-motion,-.15,.17);
        stride+=advance*Math.PI/.575;
        float front=v.getYRot()+(leader?18:(seat-2)*6+(pilot.slim()?3:-2));
        float face=bearing(v.position().subtract(at));
        double turn=ease((clock-(leader?37:57))/22.);
        float wanted=advance>.021?bearing(to):front+(float)turn*Mth.wrapDegrees(face-front);
        yaw+=Mth.clamp(Mth.wrapDegrees(wanted-yaw),-8,8);
        oldArc=arc;oldTurning=turning;
        double delta=Math.abs(yaw-oldYaw);
        arc+=delta;
        turning+=Mth.clamp(ease(delta/5)-turning,-.19,.23);
    }
    private boolean lastLeader;
    boolean portrait(CameraRig rig,int frame,boolean leader){
        if(at==null)return false;
        if(clock>=82&&!leader){
            if((clock-82)%480>=124)return false;
            rig.flightLinePortrait(subject,at,(clock-82)%480);
            return true;
        }
        rig.portrait(at,subject.getYRot(),ease(clock/82.),leader);
        return true;
    }
    void draw(Scene scene,Entity v,boolean leader,int frame,int seat,CrewAssignment pilot){
        if(at==null||v!=subject||leader!=lastLeader||!leader&&seat==0)return;
        float t=scene.delta();
        Vec3 feet=previous.lerp(at,t);
        float body=Mth.rotLerp(t,oldYaw,yaw);
        double time=clock+t;
        double turn=ease((time-(leader?30:50))/22);
        float face=bearing(v.position().subtract(feet));
        float gaze=subject.getYRot()+(float)turn*Mth.wrapDegrees(face-subject.getYRot());
        float neck=Mth.clamp(Mth.wrapDegrees(gaze-body),-35,35);
        if(leader)seat=0;
        double gesture=leader?ease((time-20)/10)*(1-ease((time-34)/10))
                :ease((time-22-seat*2)/9)*(1-ease((time-39-seat*2)/11));
        double pitch=-4*turn+Math.sin((time-seat*2)*.21)*gesture*(leader?5:pilot.slim()?4:2);
        int light=LevelRenderer.getLightColor(v.level(),BlockPos.containing(feet.add(0,1,0)));
        double roll=Math.sin(Math.toRadians(Mth.lerp(t,oldArc,arc)*4));
        double pivot=roll*Math.abs(roll)*Mth.lerp(t,oldTurning,turning)*(1-motion);
        CrewRig.pilot(scene,feet,body,neck,pitch,seat,pilot,time,stride-advance*(1-t)*Math.PI/.575,motion,gesture,pivot,light);
    }
}
