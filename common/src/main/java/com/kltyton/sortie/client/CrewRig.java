package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Skin-space articulated ground crew. Coordinates below are in sixteenths of
 * a block, measured up and forward from the soles. The tools, hand targets
 * and feet use the same clock and coordinate space as the work surface. */
final class CrewRig {
    private static final ResourceLocation SKIN=Platform.id("sortie","textures/entity/ground_crew.png");
    private static final ModelPart MESH=makeMesh();
    private static ModelPart makeMesh(){
        MeshDefinition mesh=new MeshDefinition();
        var root=mesh.getRoot();
        part(root,"head",0,0,32,0,8,8,8,-8,.43f);
        part(root,"body",16,16,16,32,8,12,4,-12,.24f);
        for(int side:new int[]{-1,1}){
            boolean left=side==1;
            for(int half=0;half<2;half++){
                int offset=half*6;
                part(root,"arm"+side+half,left?32:40,(left?48:16)+offset,left?48:40,(left?48:32)+offset,4,6,4,half==0?-2:0,.21f);
                part(root,"leg"+side+half,left?16:0,(left?48:16)+offset,0,(left?48:32)+offset,4,6,4,0,.19f);
            }
        }
        return LayerDefinition.create(mesh,64,64).bakeRoot();
    }
    private static void part(PartDefinition root,String key,int u,int v,int outerU,int outerV,int w,int h,int d,int y,float extra){
        root.addOrReplaceChild(key,CubeListBuilder.create()
                .texOffs(u,v).addBox(-w/2f,y,-d/2f,w,h,d)
                .texOffs(outerU,outerV).addBox(-w/2f,y,-d/2f,w,h,d,new CubeDeformation(extra)),PartPose.ZERO);
    }
    private final Scene scene;
    private final PoseStack pose;
    private final int light;
    private final VertexConsumer vertices;
    private CrewRig(Scene scene,int light){
        this.scene=scene;pose=scene.pose();this.light=light;
        vertices=scene.source().getBuffer(RenderType.entityCutoutNoCull(SKIN));
    }
    private void draw(String key){
        pose.pushPose();
        pose.scale(16,16,16);
        MESH.getChild(key).render(pose,vertices,light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
    private void pitch(double angle){pose.mulPose(Axis.XP.rotation((float)angle));}
    private static double rad(double d){return Math.toRadians(d);}
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double clamp(double t){return Math.max(0,Math.min(1,t));}
    private static double smooth(double t){double u=clamp(t);return u*u*(3-2*u);}
    private static double sq(double d){return d*d;}
    private void box(Block b,double x,double up,double f,double w,double h,double d){
        scene.part(b,x,-up,-f,w,h,d,light);
    }
    private void leg(int side,double hip,double forward,double lift,double knee){
        // Solve the ankle from the planted sole. During the inspection the
        // trailing knee rests on the floor and its shin points backwards.
        double down=hip-lift;
        double a=Math.atan2(forward,down);
        double flex=Math.acos(clamp(Math.hypot(forward,down)/12));
        double upper=a+flex,lower=a-flex;
        if(side<0){
            upper=mix(upper,0,knee);
            lower=mix(lower,-Math.PI*.5,knee);
        }
        pose.pushPose();pose.translate(side*2.08,-hip,0);
        pitch(-upper);draw("leg"+side+0);
        pose.translate(0,6,0);pitch(upper-lower);draw("leg"+side+1);
        pose.popPose();
    }
    private void arm(int side,double shoulder,double chest,double x,double up,double forward){
        // A shoulder-to-elbow segment is 4 skin pixels and the forearm is 6.
        double across=x-side*6,down=shoulder-up,f=forward-chest;
        double offset=Math.hypot(down,across);
        double length=Math.max(2.02,Math.min(9.996,Math.hypot(offset,f)));
        double bend=Math.acos(Math.max(-1,Math.min(1,(sq(length)-52)/48)));
        double upper=Math.atan2(f,offset)-Math.atan2(6*Math.sin(bend),4+6*Math.cos(bend));
        pose.pushPose();pose.translate(side*6,-shoulder,-chest);
        pose.mulPose(Axis.ZP.rotation((float)-Math.atan2(across,down)));
        pitch(-upper);draw("arm"+side+0);
        pose.translate(0,4,0);pitch(-bend);draw("arm"+side+1);
        pose.popPose();
    }
    static void paint(Scene scene,Vec3 pos,float yaw,float turn,float gaze,String task,
                      double time,double stride,double walking,double work,double beat,int light){
        var rig=new CrewRig(scene,light);
        Vec3 rel=pos.subtract(scene.camera());
        var p=scene.pose();
        p.pushPose();
        try{
            p.translate(rel.x,rel.y,rel.z);p.mulPose(Axis.YP.rotationDegrees(-yaw));
            p.scale(.0625f,-.0625f,-.0625f);
            rig.animate(turn,gaze,task,time,stride,walking,work,beat);
        }finally{p.popPose();}
    }
    private void animate(float turn,float gaze,String task,double time,double stride,double walking,double work,double beat){
        double breath=Math.sin(time*.077),scan=Math.sin(time*.043);
        double walk=smooth(walking),stance=smooth(work)*(1-walk);
        boolean kneeTask=task.equals("kneel");
        double knee=kneeTask?stance:0;
        double step=Math.sin(stride);
        double hip=mix(11.86-(.20+.63*step*step)*walk,7.93,knee);
        for(int side:new int[]{-1,1}){
            double f=mix(side*.65,side*4.55*step,walk);
            double up=1.5*walk*Math.max(0,-side*Math.cos(stride));
            if(side>0)f=mix(f,5.84,knee);
            leg(side,hip,f,up,knee);
        }
        double torque=Math.sin(time*.32)*smooth((Math.cos(time*.071)+.26)*3);
        double bend=switch(task){
            case "ratchet" -> 13+torque*1.9+scan*1.2;
            case "kneel" -> 9+scan*2;
            case "clipboard" -> 4;
            case "fasten" -> 7+beat*3;
            case "controls" -> 4;
            case "pier" -> 12+8*beat;
            default -> 1;
        };
        double lean=rad(mix(1+walk*5,bend,stance)+breath*.52);
        double shoulder=hip+10*Math.cos(lean),chest=10*Math.sin(lean);
        pose.pushPose();pose.translate(0,-hip,0);pitch(lean);draw("body");
        pose.translate(0,-12,0);
        pose.mulPose(Axis.YP.rotationDegrees(-turn));
        pitch(rad(gaze+breath*.88)-lean);draw("head");pose.popPose();
        double[] handX={-6.22,6.22},handY={0,0},handZ={0,0};
        double signal=smooth((Math.sin(time*.085)+.68)/1.35);
        for(int side:new int[]{-1,1}){
            int i=side<0?0:1;
            double x=side*6.22,y=shoulder-9.77,z=chest+.44+scan*.24;
            switch(task){
                case "ratchet" -> {
                    x=side*3.45;y=16.7+(side<0?.6+torque*.49:0);
                    z=side<0?10.43+torque*.54:10.08;
                }
                case "kneel" -> {
                    x=side*3.1;y=side<0?11+torque*.49:10.7;
                    z=side<0?8.43+torque*.65:8.24;
                }
                case "clipboard" -> {
                    double writing=smooth((Math.sin(time*.041)+.18)*2.2);
                    x=side<0?-4.64+writing*3.25:4.31;
                    y=side<0?12.58+writing*(3.9+torque*.43):15.30;
                    z=side<0?3.3+writing*3.48:7.14;
                }
                case "salute" -> {
                    if(side<0){x=-4.28;y=25.42+breath*.12;z=4.42;}
                }
                case "rail" -> {
                    x=side*5.17;y=16.74+side*.32+breath*.14;z=8.58;
                }
                case "marshall" -> {x=side*(7.1+signal*1.8);y=18+signal*9;z=5.1-signal*2;}
                case "controls" -> {if(side<0){x=-5.42;y=17.08+scan*.28;z=6.74;}else{y=15.02;z=6.11;}}
                case "fasten" -> {x=side*3.12;y=20.85+beat*.39;z=9.31+beat*.50;}
                case "pier" -> {x=side*2.92;y=13.84-beat*1.76;z=8.21+beat*.72;}
                default -> {z+=.28*side*breath;}
            }
            double swing=-side*step*4.15;
            handX[i]=mix(side*6.26,x,stance);
            handY[i]=mix(shoulder-9.58+.92*walk*step*step,y,stance);
            handZ[i]=mix(chest+.65+swing*walk,z,stance);
            arm(side,shoulder,chest,handX[i],handY[i],handZ[i]);
        }
        // Props are drawn after all skin parts so changing the vertex buffer
        // cannot flush a half-drawn character.
        if(stance<.08)return;
        double x=handX[0],y=handY[0],z=handZ[0];
        if(task.equals("clipboard")){
            box(Blocks.GRAY_CONCRETE,1.77,handY[1]-.17,handZ[1],7.52,.49,5.77);
            box(Blocks.WHITE_TERRACOTTA,1.77,handY[1]+.12,handZ[1],6.86,.15,5.18);
            box(Blocks.GRAY_CONCRETE,1.77,handY[1]+.26,handZ[1]+2.14,2.38,.21,.61);
        }else if(task.equals("ratchet")||kneeTask){
            box(Blocks.GRAY_CONCRETE,x,y+.04,z+.31,1.24,1.49,2.81);
            box(Blocks.IRON_BLOCK,x,y,z+2.47,.61,.61,1.78);
        }else if(task.equals("fasten")){
            box(Blocks.GRAY_CONCRETE,x,y+.3,z+.41,2.29,2.61,3.29);
            box(Blocks.YELLOW_TERRACOTTA,x,y+.3,z+.13,2.36,1.91,1.44);
            box(Blocks.IRON_BLOCK,x,y+.41,z+2.87,.6,.61,1.91);
        }else if(task.equals("pier")){
            box(Blocks.GRAY_CONCRETE,x,y-1.9,z,.82,6,.82);
            box(Blocks.IRON_BLOCK,x,y-4.9,z,2.3,1.38,1.67);
        }
    }
}
