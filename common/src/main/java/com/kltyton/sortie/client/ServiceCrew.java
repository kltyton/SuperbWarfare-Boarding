package com.kltyton.sortie.client;

import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A side ladder can roll away from the fuselage without crossing the
 * pilot's approach. Distances are in world metres, times in game ticks. */
final class ServiceCrew {
    private static final Minecraft mc=Minecraft.getInstance();
    private static final Map<UUID,Job> active=new HashMap<>();
    private static CameraRig camera;
    private static int age;
    static void restore(){
        if(camera!=null){camera.restore();camera=null;age=0;}
    }
    private static void camera(){
        if(mc.screen!=null||!mc.player.isAlive()){restore();return;}
        var v=com.kltyton.interactiveanimation.client.playback.ClientScenes.subjectFor(mc.player,"superbwarfare_boarding_rider");
        boolean exit=v==null;
        if(exit)v=com.kltyton.interactiveanimation.client.playback.ClientScenes.subjectFor(mc.player,"superbwarfare_boarding_exit_rider");
        if(!com.kltyton.sortie.hangar.Vehicles.isVehicle(v)||com.kltyton.sortie.hangar.Vehicles.superb(v)
                ||!exit&&mc.player.getVehicle()==v){restore();return;}
        if(camera==null)camera=new CameraRig();
        camera.boarding(v,exit,age++);
    }
    private static final class Job {
        final CompoundTag n;
        final Vec3 foot;
        final boolean exit,ladder,local;
        final int length;
        int cue=-1;
        final long zero;
        Job(CompoundTag n){
            this.n=n;
            foot=new Vec3(n.getDouble("x"),n.getDouble("y"),n.getDouble("z"));
            exit=n.getBoolean("exit");ladder=n.getBoolean("ladder");
            local=mc.player!=null&&mc.player.getUUID().equals(n.getUUID("actor"));
            length=n.getInt("duration");
            zero=n.getLong("start")+n.getInt("approach");
        }
        int time(){return (int)(mc.level.getGameTime()-zero);}
        void sound(int t){
            if(!local||n.getBoolean("unattended"))return;
            if(cue<0){
                cue=0;
                if(ladder)GroundCrew.queue(exit?12:8);
                else if(exit)GroundCrew.queue(13);
            }
            if(exit)return;
            if(t>=length*.64&&cue<1){cue=1;GroundCrew.queue(9);}
            if(ladder&&t>=length-1&&cue<2){cue=2;GroundCrew.queue(10);}
            if(ladder&&t>=length+14&&cue<3){cue=3;GroundCrew.queue(11);}
        }
        void draw(Scene s,Entity v){
            double age=time()+s.delta();
            Vec3 side=new Vec3(1,0,0).yRot(-n.getFloat("yaw")*Mth.DEG_TO_RAD);
            Vec3 out=side.scale(foot.subtract(v.position()).dot(side)<0?-1:1);
            Vec3 along=new Vec3(-out.z,0,out.x);
            double retreat=smooth((age-length+(exit?-5:5))/21);
            Vec3 center=foot.add(out.scale(2.02*retreat-.35));
            Vec3 rel=center.subtract(s.camera());
            int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(foot.add(0,1,0)));
            float yaw=(float)Math.toDegrees(Math.atan2(-out.x,out.z));
            if(ladder){
                var p=s.pose();p.pushPose();
                p.translate(rel.x,rel.y,rel.z);p.mulPose(Axis.YP.rotationDegrees(-yaw));
                double h=n.getDouble("rise");
                int steps=(int)Math.ceil(h/.292);
                for(int i=1;i<=steps;i++){
                    double f=i/(double)steps;
                    s.part(Blocks.IRON_BLOCK,0,h*f,-f*.41,.64,.055,.155,light);
                    s.part(Blocks.GRAY_CONCRETE,0,h*f+.032,.048-f*.41,.55,.012,.03,light);
                }
                for(int sign:new int[]{-1,1}){
                    double x=sign*.35;
                    p.pushPose();
                    p.mulPose(Axis.XP.rotation((float)-Math.atan2(.41,h)));
                    double span=Math.hypot(h,.41);
                    s.part(Blocks.YELLOW_TERRACOTTA,x,span*.5,0,.066,span,.082,light);
                    s.part(Blocks.IRON_BLOCK,x,span+.18,0,.048,.38,.05,light);
                    p.popPose();
                    s.part(Blocks.GRAY_CONCRETE,x,.13,-.11,.09,.1,.8,light);
                    for(double dz:new double[]{-.45,.21})s.part(Blocks.BLACK_CONCRETE,x,.08,dz,.091,.16,.16,light);
                }
                p.popPose();
            }
            Vec3 tech=center.add(along.scale(ladder?.94:1.34)).add(out.scale(ladder?0:.68));
            double moving=Math.sin(Math.PI*retreat);
            double salute=smooth((age-length*.65)/8)*(1-smooth((age-length+10)/8))+smooth((age-length-13)/6);
            float face=(float)Math.toDegrees(Math.atan2(along.x,-along.z));
            if(!ladder)face=yaw+180;
            CrewRig.paint(s,tech,face,(float)(-18*salute),ladder?-9:0,salute>.01?"salute":ladder?"rail":"clipboard",
                    age,retreat*10,moving*.76,salute>.01?salute:1,0,light);
        }
    }
    static void receive(CompoundTag n){active.put(n.getUUID("service"),new Job(n));}
    static void tick(){
        if(mc.level==null||mc.player==null){active.clear();restore();return;}
        camera();
        active.entrySet().removeIf(e->{
            var j=e.getValue();int t=j.time();
            Entity v=mc.level.getEntity(j.n.getInt("id"));
            if(t>j.length+28||t< -240||v!=null&&!v.getUUID().equals(e.getKey()))return true;
            if(v==null&&t>4)return true;
            j.sound(t);return false;
        });
    }
    private static double smooth(double a){a=Mth.clamp(a,0,1);return a*a*(3-2*a);}
    // The stock J-10C window node is empty. Drive only the optional shaped
    // glass, without rotating hull geometry or adding parts to the vehicle.
    static float opening(Entity vehicle,float partial){
        Job job=active.get(vehicle.getUUID());
        if(job==null||!job.ladder)return 0;
        double t=job.time()+partial;
        double raised=smooth((t+(job.exit?0:9))/14.0);
        double remaining=smooth((job.length+(job.exit?7:-2)-t)/15.0);
        return (float)(Math.toRadians(39)*raised*remaining);
    }
    static void draw(Scene scene){
        for(var j:active.values()){
            Entity v=mc.level.getEntity(j.n.getInt("id"));
            if(v!=null&&!j.n.getBoolean("unattended")&&j.foot.distanceToSqr(scene.camera())<96*96)j.draw(scene,v);
        }
    }
}
