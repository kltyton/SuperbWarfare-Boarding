package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.Berth;
import com.kltyton.sortie.hangar.Hangar;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Eight independent floor lanes. Tugs park in their own stalls, including
 * before an order is placed, during the reveal and between successive jobs. */
final class AssemblyTransport {
    private final Rail[] rails=new Rail[8];
    private final CrewGaze[] necks=new CrewGaze[8];
    private final AssemblyLift[] loads=new AssemblyLift[8];
    private static final double[] DX={-10.32,4.11,-3.04,-6.42,6.42,-8.96,8.96,10.32};
    private static final double[] DZ={0,12.78,-12.78,-12.25,-12.25,12.25,12.25,0};
    private static final double[] EX={-4.64,0,0,-5.37,5.37,-5.37,5.37,6.15};
    private static final double[] EZ={0,7.39,-7.39,-7.7,-7.7,7.7,7.7,0};

    record Rail(Vec3 base,Vec3 stop,Vec3 ahead,float yaw,boolean usable){
        Vec3 at(double t){return base.lerp(stop,t);}
        Vec3 operator(double t){return at(t).subtract(ahead.scale(1.78));}
    }
    Rail rail(int i){return rails[i];}
    AssemblyTransport(Hangar h,Berth bay){
        var level=h.getLevel();
        for(int i=0;i<rails.length;i++){
            necks[i]=CrewGaze.at(h,10+i);
            Vec3 base=bay.local(h.getBlockPos(),DX[i],0,DZ[i]);
            Vec3 stop=bay.local(h.getBlockPos(),EX[i],0,EZ[i]);
            Vec3 direction=stop.subtract(base).normalize();
            float yaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
            boolean clear=true;
            Vec3 side=new Vec3(direction.z,0,-direction.x);
            int count=(int)Math.ceil((base.distanceTo(stop)+2.76)*2.5);
            for(int j=0;j<=count&&clear;j++){
                Vec3 at=base.subtract(direction.scale(1.78)).lerp(stop.add(direction),j/(double)count);
                for(int k=-1;k<=1;k++){
                    var floor=PilotShow.support(level,at.add(side.scale(.62*k)));
                    if(floor==null||Math.abs(floor.y-base.y)>.08){clear=false;break;}
                }
            }
            rails[i]=new Rail(base,stop,direction,yaw,clear);
        }
    }
    private double supportHeight;
    double supportHeight(){return supportHeight;}
    AssemblyLift active(float progress){
        for(var load:loads)if(load!=null&&load.active(progress))return load;
        return null;
    }
    double fitted(int lane){
        var step=loads[lane];
        return step==null?0:step.start+(step.jack?.64:.74)*step.duration;
    }
    private float previous=-1;
    void sound(float progress){
        float from=previous;previous=progress;
        if(from<0||progress<from||progress-from>.04)return;
        for(var stage:loads){
            if(stage==null)continue;
            var lane=rails[stage.section];
            if(!lane.usable)continue;
            float a=(from-stage.start)/stage.duration,b=(progress-stage.start)/stage.duration;
            if(a<-.69&&b>=-.69)AssemblyScene.play(lane.base,"cart",.19f,.89f);
            if(a<.15&&b>=.15)AssemblyScene.play(lane.stop,"lock",.24f,1.14f);
            if(a<.737&&b>=.737)AssemblyScene.play(lane.stop.lerp(rails[0].stop.lerp(rails[7].stop,.43),.81),
                    "impact",.32f,.79f+stage.section*.025f);
        }
    }
    void paint(Scene s,List<AssemblyLift> stages){
        var level=Minecraft.getInstance().level;
        java.util.Arrays.fill(loads,null);
        for(var step:stages)loads[step.section]=step;
        if(!stages.isEmpty()&&stages.get(0).ready())
            supportHeight=stages.get(0).underside(s)-rails[0].base.y;
        double time=s.clock();
        for(int i=0;i<rails.length;i++){
            var rail=rails[i];
            if(!rail.usable)continue;
            var step=loads[i];
            double travel=step==null?0:step.travel();
            Vec3 center=step==null?rail.at(travel):step.carrier();
            int light=LevelRenderer.getLightColor(level,BlockPos.containing(center.add(0,1,0)));
            double distance=rail.base.distanceTo(center);
            double stride=distance*5.43;
            double moving=Math.min(1,Math.min(travel,1-travel)*13);
            double grip=1;
            double gaze=step==null?0:step.clamp();
            double relax=1-Math.min(1,travel*12+gaze);
            double scan=.5+.5*Math.sin((time+67*i)*.045);
            CrewRig.paint(s,necks[i],center.subtract(rail.ahead.scale(1.78)),rail.yaw,(float)(Math.sin(time*.044+i*3.1)*(1-moving)*14),
                    (float)(6-25*gaze+relax*scan*9),"push",time+i*7,stride,moving,grip,relax,light);
            cart(s,rail,center,distance,light);
            if(step!=null&&step.ready()&&step.support()>.001){
                if(step.jack){
                    wheelJack(s,step,center,light);
                    continue;
                }
                if(step.fixture()){
                    Vec3 root=center.add(0,.39,0);
                    double min=-.18,max=.18;
                    for(var mount:step.mounts())if(mount.min.isFinite()){
                        double along=(step.overrun()+step.mountOffset(mount).dot(rail.ahead))*step.support();
                        min=Math.min(min,along);max=Math.max(max,along);
                    }
                    AssemblyCrane.bar(s,root.add(rail.ahead.scale(min)),root.add(rail.ahead.scale(max)),.084,Blocks.GRAY_CONCRETE,light);
                    for(var mount:step.mounts()){
                        if(!mount.min.isFinite())continue;
                        Vec3 toe=center.add(rail.ahead.scale(step.overrun())).add(step.mountOffset(mount));
                        double rise=step.support();
                        Vec3 seat=root.lerp(new Vec3(toe.x,center.y+AssemblyLift.DECK+step.under(mount),toe.z),rise);
                        Vec3 stem=new Vec3(seat.x,root.y,seat.z);
                        Vec3 hinge=root.add(rail.ahead.scale(stem.subtract(root).dot(rail.ahead)));
                        AssemblyCrane.bar(s,hinge,stem,.057,Blocks.IRON_BLOCK,light);
                        AssemblyCrane.bar(s,stem,seat,.062,Blocks.YELLOW_TERRACOTTA,light);
                        AssemblyCrane.bar(s,seat.add(0,-.046,0),seat,.16*rise,Blocks.BLACK_CONCRETE,light);
                    }
                    continue;
                }
                for(int k=0;k<2;k++){
                    // Extend a rail to an actual underside vertex, not an empty
                    // bounding-box corner. The piston stays on the truck as the part rises.
                    Vec3 toe=center.add(rail.ahead.scale(step.overrun())).add(step.toe(k));
                    double rise=step.support();
                    Vec3 seat=new Vec3(toe.x,center.y+AssemblyLift.DECK+step.baseOffset(k),toe.z);
                    Vec3 stem=new Vec3(seat.x,center.y+.39,seat.z);
                    Vec3 root=center.add(0,.39,0);
                    // Return the entire slider with its shoe, fixed to the truck.
                    stem=root.lerp(stem,rise);
                    Vec3 tip=stem.add(0,(seat.y-stem.y)*rise,0);
                    AssemblyCrane.bar(s,root,stem,.092,Blocks.GRAY_CONCRETE,light);
                    AssemblyCrane.bar(s,stem,tip,.076*rise,Blocks.YELLOW_TERRACOTTA,light);
                    AssemblyCrane.bar(s,tip.add(0,-.064*rise,0),tip,.136*rise,Blocks.BLACK_CONCRETE,light);
                }
            }
        }
    }
    private static void wheelJack(Scene s,AssemblyLift step,Vec3 center,int light){
        Vec3 axis=step.axle(),root=center.add(0,.405,0);
        double grip=step.support();
        for(var mount:step.mounts()){
            if(!mount.min.isFinite())continue;
            Vec3 hub=step.hub(mount);
            if(step.track()){
                Vec3 tangent=axis.cross(new Vec3(0,1,0));
                double span=mount.radius(tangent)*.65;
                for(int end=-1;end<=1;end+=2){
                    Vec3 pad=hub.add(tangent.scale(span*end)).add(axis.scale(mount.radius(axis)));
                    Vec3 outer=pad.add(axis.scale(.34));
                    AssemblyCrane.bar(s,root,root.lerp(outer,grip),.084,Blocks.GRAY_CONCRETE,light);
                    AssemblyCrane.bar(s,root.lerp(outer,grip),root.lerp(pad,grip),.135*grip,Blocks.YELLOW_TERRACOTTA,light);
                }
            }
            Vec3 face=hub.add(axis.scale(mount.radius(axis)));
            Vec3 mast=face.add(axis.scale(.44));
            Vec3 end=root.lerp(new Vec3(mast.x,root.y,mast.z),grip);
            Vec3 head=end.lerp(mast,grip);
            Vec3 chuck=head.lerp(face,grip);
            AssemblyCrane.bar(s,root,end,.101,Blocks.GRAY_CONCRETE,light);
            AssemblyCrane.bar(s,end,head,.09,Blocks.YELLOW_TERRACOTTA,light);
            AssemblyCrane.bar(s,head,chuck,.08,Blocks.IRON_BLOCK,light);
            AssemblyCrane.bar(s,chuck,chuck.add(axis.scale(.094*grip)),.164*grip,Blocks.BLACK_CONCRETE,light);
            double torque=step.torque();
            if(torque<=.001)continue;
            var up=new Vec3(0,1,0);
            Vec3 arm=up.scale(Math.sin(step.turns())).add(axis.cross(up).scale(Math.cos(step.turns())));
            Vec3 pivot=chuck.add(axis.scale(.132));
            AssemblyCrane.bar(s,pivot.subtract(arm.scale(.135*torque)),pivot.add(arm.scale(.135*torque)),
                    .049,Blocks.YELLOW_TERRACOTTA,light);
        }
    }
    private static void cart(Scene s,Rail rail,Vec3 pos,double distance,int light){
        Vec3 r=pos.subtract(s.camera());
        var p=s.pose();
        p.pushPose();p.translate(r.x,r.y,r.z);p.mulPose(Axis.YP.rotationDegrees(-rail.yaw));
        for(int side=-1;side<=1;side+=2){
            double x=side*.567;
            for(int end=-1;end<=1;end+=2){
                p.pushPose();p.translate(x,.14,.82*end);
                p.mulPose(Axis.XP.rotation((float)(distance/.14)));
                for(int j=0;j<3;j++){
                    s.part(Blocks.BLACK_CONCRETE,0,0,0,.157,.26,.15,light);
                    p.mulPose(Axis.XP.rotationDegrees(60));
                }
                s.part(Blocks.IRON_BLOCK,side*.082,0,0,.021,.102,.102,light);
                s.part(Blocks.GRAY_CONCRETE,side*.096,0,.028,.021,.029,.029,light);
                p.popPose();
            }
            s.part(Blocks.GRAY_CONCRETE,x,.29,0,.158,.12,2.22,light);
            s.part(Blocks.YELLOW_TERRACOTTA,side*.67,.349,0,.065,.092,2.24,light);
            s.part(Blocks.IRON_BLOCK,side*.296,.635,-1.20,.057,.716,.057,light);
            s.part(Blocks.BLACK_CONCRETE,side*.296,.99,-1.20,.224,.07,.074,light);
            s.part(Blocks.IRON_BLOCK,side*.296,.305,-1.11,.067,.079,.244,light);
        }
        s.part(Blocks.IRON_BLOCK,0,.99,-1.20,.53,.05,.05,light);
        s.part(Blocks.GRAY_CONCRETE,0,.353,0,1.286,.102,2.207,light);
        for(int k=-1;k<=1;k++)s.part(Blocks.BLACK_CONCRETE,0,.427,.76*k,1.276,.055,.17,light);
        p.popPose();
    }
}
