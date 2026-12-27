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
    private float oldYaw,yaw,approachYaw;
    private double oldMotion;
    private float oldNeck,neck;
    private CrewGaze gaze=new CrewGaze();
    private double stride,advance,motion,arc,oldArc,turning,oldTurning;
    void reset(){previous=at=start=goal=null;subject=null;advance=oldMotion=motion=stride=arc=oldArc=turning=oldTurning=0;}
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
            if(introduction)gaze=new CrewGaze();
            if(goal==null){at=null;return;}
            if(introduction||at==null||VehicleGeometry.bounds(v,v.position()).inflate(.42).contains(at)){
                at=introduction?start:goal;
                approachYaw=yaw=start.distanceToSqr(goal)>.02?bearing(goal.subtract(start)):v.getYRot();
            }
        }
        if(at==null||goal==null)return;
        previous=at;oldYaw=yaw;oldMotion=motion;
        float front=v.getYRot()+(leader?18:(seat-2)*6+(pilot.slim()?3:-2));
        if(clock<=82){
            // Four planted half-strides. Use the measured aisle length so a
            // short path decelerates instead of hitting the stop at full speed.
            double u=Mth.clamp(clock/32.,0,1);
            double ramp=.21;
            double travelled=(u<ramp?u*u/(2*ramp):u>1-ramp?1-ramp-(1-u)*(1-u)/(2*ramp):u-ramp*.5)/(1-ramp);
            at=start.lerp(goal,travelled);
            advance=previous.distanceTo(at);
            motion=Math.min(1,start.distanceTo(goal)/2.3)*ease(u/ramp)*ease((1-u)/ramp);
            float settle=approachYaw+Mth.wrapDegrees(front-approachYaw);
            float face=bearing(v.position().subtract(goal));
            double turn=ease((clock-(leader?45:51))/(leader?32.:28.));
            yaw=approachYaw+(float)ease((clock-19)/19.)*(settle-approachYaw)
                    +(float)turn*Mth.wrapDegrees(face-settle);
        }else{
            Vec3 to=goal.subtract(at);
            double speed=.102*(.33+.67*ease(to.length()/.63));
            advance=Math.min(speed,to.length());
            if(advance>0){
                Vec3 next=support(v,at.add(to.normalize().scale(advance)));
                if(next!=null&&Math.abs(next.y-at.y)<.32)at=next;else advance=0;
            }
            motion+=Mth.clamp(advance/.102-motion,-.15,.17);
            float wanted=advance>.021?bearing(to):bearing(v.position().subtract(at));
            yaw+=Mth.clamp(Mth.wrapDegrees(wanted-yaw),-8,8);
        }
        // Lead the shoulders by a few ticks on the very same signed arc.
        // A separate shortest path from the eyes can flip at the rear meridian.
        double aim;
        if(clock<=82){
            float settle=approachYaw+Mth.wrapDegrees(front-approachYaw);
            float target=settle+Mth.wrapDegrees(bearing(v.position().subtract(goal))-settle);
            double look=ease((clock-(leader?39:45))/(leader?32.:28.));
            double eyes=approachYaw+ease((clock-11)/21.)*(settle-approachYaw);
            aim=eyes+look*(target-settle)-yaw;
        }else aim=Mth.wrapDegrees(bearing(v.position().subtract(at))-yaw);
        oldNeck=neck;
        gaze.update(clock,Mth.clamp(aim,-29,29),0);
        neck=gaze.yaw();
        if(clock<=1)oldNeck=neck;
        stride+=advance*Math.PI/.575;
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
        double time=clock-1+t;
        double pace=Mth.lerp(t,oldMotion,motion);
        double turn=ease((time-(leader?39:45))/28);
        float look=Mth.lerp(t,oldNeck,neck);
        if(leader)seat=0;
        double gesture=leader?ease((time-22)/11)*(1-ease((time-38)/11))
                :ease((time-22-seat*2)/9)*(1-ease((time-39-seat*2)/11));
        // Glance at the helmet as the load moves onto the forearm,
        // make eye contact, then settle on the cockpit instead of the floor.
        double check=ease((time-4)/10)*(1-ease((time-17)/9));
        double range=Math.max(2,feet.distanceTo(v.position()));
        double height=VehicleGeometry.profile(v).height();
        double tilt=Math.toDegrees(Math.atan2(1.56-height*.59,range));
        double pitch=Mth.clamp(tilt,-17,14)*turn+11.7*check
                +Math.sin((time-seat*2)*.21)*gesture*(leader?2.7:pilot.slim()?2.2:1.4);
        int light=LevelRenderer.getLightColor(v.level(),BlockPos.containing(feet.add(0,1,0)));
        double roll=Math.sin(Math.toRadians(Mth.lerp(t,oldArc,arc)*4));
        double pivot=roll*Math.abs(roll)*Mth.lerp(t,oldTurning,turning)*(1-pace);
        CrewRig.pilot(scene,feet,body,look,pitch,seat,pilot,time,stride-advance*(1-t)*Math.PI/.575,pace,gesture,pivot,light);
    }
}
