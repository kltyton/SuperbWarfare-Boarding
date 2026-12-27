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
import net.minecraft.world.phys.AABB;
import com.kltyton.sortie.hangar.Vehicles;

/** A side ladder can roll away from the fuselage without crossing the
 * pilot's approach. Distances are in world metres, times in game ticks. */
public final class ServiceCrew {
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
        Vec3 pier,outward;
        final CrewGaze neck=new CrewGaze();
        boolean surveyed;
        // Find the top of a real quay or slab, including player-built docks.
        // Never treat water, a lily pad, or the bottom of the basin as a floor.
        private Vec3 footing(Vec3 point,double drop,double rise){
            BlockPos start=BlockPos.containing(point.x,point.y+rise,point.z);
            for(BlockPos at=start;at.getY()>=Math.floor(point.y-drop)-1;at=at.below()){
                if(!mc.level.hasChunkAt(at))continue;
                var state=mc.level.getBlockState(at);
                var shape=state.getCollisionShape(mc.level,at);
                if(shape.isEmpty()||state.is(Blocks.LILY_PAD))continue;
                for(var box:shape.toAabbs()){
                    double y=at.getY()+box.maxY;
                    if(y<point.y-drop||y>point.y+rise||box.getXsize()<.57||box.getZsize()<.57)continue;
                    if(point.x-at.getX()<box.minX||point.x-at.getX()>box.maxX||
                            point.z-at.getZ()<box.minZ||point.z-at.getZ()>box.maxZ)continue;
                    var feet=BlockPos.containing(point.x,y+.02,point.z);
                    var body=new AABB(point.x-.31,y+.001,point.z-.31,point.x+.31,y+1.87,point.z+.31);
                    if(mc.level.getFluidState(feet).isEmpty()&&!mc.level.getBlockCollisions(null,body).iterator().hasNext())
                        return new Vec3(point.x,y,point.z);
                }
            }
            return null;
        }
        private Vec3 findPier(Entity v){
            Vec3 best=null;
            double range=121;
            var size=com.kltyton.sortie.hangar.VehicleGeometry.profile(v);
            for(int x=-10;x<=10;x++)for(int z=-10;z<=10;z++){
                var pt=new Vec3(Math.floor(foot.x)+x+.5,v.getY(),Math.floor(foot.z)+z+.5);
                double distance=pt.distanceToSqr(foot);
                if(distance>=range)continue;
                Vec3 local=pt.subtract(v.position()).yRot(n.getFloat("yaw")*Mth.DEG_TO_RAD);
                if(Math.abs(local.x)<size.halfWidth()+.55&&Math.abs(local.z)<size.halfLength()+.6)continue;
                Vec3 hit=footing(pt,.22,1.6);
                if(hit!=null){range=distance;best=hit;}
            }
            return best;
        }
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
            if(Vehicles.kind(v).equals("BOAT")){
                if(!surveyed){pier=findPier(v);surveyed=true;}
                if(pier==null||footing(pier,.02,.02)==null)return;
                Vec3 toward=v.position().subtract(pier);
                float heading=(float)Math.toDegrees(Math.atan2(-toward.x,toward.z));
                int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(pier.add(0,1,0)));
                CrewRig.paint(s,neck,pier,heading,0,3,"marshall",age,0,0,1,0,light);
                return;
            }
            Vec3 side=new Vec3(1,0,0).yRot(-n.getFloat("yaw")*Mth.DEG_TO_RAD);
            if(outward==null)outward=side.scale(foot.subtract(v.position()).dot(side)<0?-1:1);
            Vec3 out=outward;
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
            if(n.getBoolean("unattended"))return;
            Vec3 tech=center.add(along.scale(ladder?.94:1.34)).add(out.scale(ladder?0:.68));
            // The mechanic stays clear of the door sweep and the pilot's approach.
            Vec3 ground=footing(tech,.41,.38);
            if(ground==null)ground=footing(new Vec3(Math.floor(tech.x)+.5,tech.y,Math.floor(tech.z)+.5),.41,.38);
            if(ground==null)return;
            tech=ground;
            double moving=Math.sin(Math.PI*retreat);
            double salute=smooth((age-length*.65)/8)*(1-smooth((age-length+10)/8))+smooth((age-length-13)/6);
            float face=(float)Math.toDegrees(Math.atan2(along.x,-along.z));
            if(!ladder)face=yaw+180;
            double climb=smooth((age-length*.17)/Math.max(12,length*.54));
            double signal=salute*(1-smooth((age-length+6)/8))+
                    smooth((age-length-16)/6)*(1-smooth((age-length-23)/5));
            if(ladder){
                CrewRig.paint(s,neck,tech,face,(float)(-14*signal),(float)(4-28*(exit?1-climb:climb)+16*retreat),
                        "rail",age,retreat*11.25,moving*.82,1,signal,light);
            }else{
                CrewRig.paint(s,neck,tech,face,(float)(-10+14*climb),(float)(4+7*(1-climb)),
                        "direct",age,retreat*11.25,moving*.82,1,signal,light);
            }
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
    public static float opening(Entity vehicle,float partial){
        Job job=active.get(vehicle.getUUID());
        if(job==null||!job.ladder)return 0;
        double t=job.time()+partial;
        double raised=smooth((t+(job.exit?0:9))/14.0);
        double remaining=smooth((job.length*(job.exit?.89:1)-t)/(job.exit?16.0:8.0));
        return (float)(Math.toRadians("ywzj_vehicle:j10c".equals(Vehicles.key(vehicle))?56:39)*raised*remaining);
    }
    static void draw(Scene scene){
        for(var j:active.values()){
            Entity v=mc.level.getEntity(j.n.getInt("id"));
            if(v!=null&&(!j.n.getBoolean("unattended")||j.ladder)&&j.foot.distanceToSqr(scene.camera())<96*96)j.draw(scene,v);
        }
    }
}
