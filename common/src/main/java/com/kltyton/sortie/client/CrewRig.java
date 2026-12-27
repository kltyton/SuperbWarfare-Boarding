package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Skin-space articulated ground crew. Coordinates below are in sixteenths of
 * a block, measured up and forward from the soles. The tools, hand targets
 * and feet use the same clock and coordinate space as the work surface. */
final class CrewRig {
    private static final ResourceLocation SKIN=Platform.id("sortie","textures/entity/ground_crew.png");
    private final CrewBody mesh;
    private final Vector3f left=new Vector3f(), right=new Vector3f();
    private double transfer;
    private final Vector3f neckAnchor=new Vector3f();
    private final Quaternionf headRotation=new Quaternionf();
    private double shield;
    private final Scene scene;
    private final PoseStack pose;
    private final int light;
    private final VertexConsumer vertices;
    private final double shoulderX;
    private CrewRig(Scene scene,int light){this(scene,light,SKIN,false);}
    private CrewRig(Scene scene,int light,ResourceLocation skin,boolean slim){
        mesh=CrewBody.of(slim);shoulderX=slim?5.5:6;
        this.scene=scene;pose=scene.pose();this.light=light;
        vertices=scene.source().getBuffer(RenderType.entityCutoutNoCull(skin));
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
    // The support boot travels backwards at exactly the rate the actor
    // advances. The recovering foot clears the floor and lands heel first.
    private static double foot(int side,double stride){
        double u=(stride/(Math.PI*2)+(side<0?.5:0)+.25)%1;
        if(u<0)u++;
        return u<.5?9.2*(.5-2*u):9.2*(smooth((u-.5)*2)-.5);
    }
    private static double lift(int side,double stride){
        return 1.94*sq(Math.max(0,-side*Math.cos(stride)));
    }
    // Prescribe the knee angle before finding the pelvis height. Solving
    // backwards from a tilted boot has two roots, one of which leaves a
    // stationary pilot standing on tiptoe with both knees deeply flexed.
    private record Boot(double upper,double lower){
        static Boot step(int side,double rest,double stride,double walk,double pivot,double brace){
            double forward=mix(side*rest,foot(side,stride),walk)+side*pivot*1.22;
            double half=.04+walk*(.06+.33*lift(side,stride))+.5*pivot+.40*brace;
            double mid=Math.asin(forward/(12*Math.cos(half)));
            return new Boot(mid+half,mid-half);
        }
        double sole(){return 6*(Math.cos(upper)+Math.cos(lower))+2*Math.abs(Math.sin(lower));}
    }
    private void leg(int side,double hip,Boot boot,double knee){
        // The trailing knee settles on the floor, the other foot
        // plants ahead of the belt before the hand reaches the socket.
        double upper=mix(boot.upper,side<0?0:1.34,knee);
        double lower=mix(boot.lower,side<0?-Math.PI*.5:-.19,knee);
        pose.pushPose();
        pose.translate(side*2.02+transfer,-hip,0);
        pose.mulPose(Axis.ZP.rotation((float)Math.atan2(transfer,Math.max(6,hip))));
        pitch(-upper);
        mesh.leg(pose,vertices,light,side,upper-lower);
        pose.popPose();
    }

    // FK from the belt, through the PALM waist hinge, to both shoulder
    // joints. The head can look at the next socket before the torso turns.
    private void spine(double hip,double lean,double twist,double sway,double turn,double gaze){
        float base=(float)(lean*.58),curl=(float)(lean*.42);
        var waist=new Quaternionf().rotationX(base);
        var ribs=new Quaternionf(waist).rotateY((float)twist).rotateZ((float)sway).rotateX(curl);
        var belt=new Vector3f((float)transfer,(float)-hip,0);
        var hinge=waist.transform(new Vector3f(0,-5.65f,0)).add(belt);
        var neck=ribs.transform(new Vector3f(0,-6.35f,0)).add(hinge);
        ribs.transform(left.set((float)shoulderX,2,0)).add(neck);
        ribs.transform(right.set((float)-shoulderX,2,0)).add(neck);
        pose.pushPose();
        pose.translate(belt.x,belt.y,belt.z);pose.mulPose(waist);pose.translate(0,-12,0);
        mesh.torso(pose,vertices,light,curl,twist,sway);
        pose.popPose();
        pose.pushPose();
        pose.translate(neck.x,neck.y,neck.z);
        neckAnchor.set(neck);
        headRotation.rotationY((float)rad(-turn)).rotateZ((float)(sway*.32)).rotateX((float)rad(gaze));
        pose.mulPose(headRotation);
        mesh.head(pose,vertices,light);
        pose.popPose();
    }

    // Reapply the exact FK of the visible head, including the hat layer.
    // Draw only after the skin buffer is complete. Temple pivots stay fixed
    // while the visor slides out to clear the square brow during rotation.
    private void weldingHood(){
        pose.pushPose();
        pose.translate(neckAnchor.x,neckAnchor.y,neckAnchor.z);
        pose.mulPose(headRotation);
        pose.translate(0,-4.12,0);
        box(Blocks.GRAY_CONCRETE,0,0,-4.62,9.52,1.08,.38);
        for(int side=-1;side<=1;side+=2){
            box(Blocks.GRAY_CONCRETE,side*4.60,0,0,.34,1.03,9.15);
            box(Blocks.BLACK_CONCRETE,side*4.91,0,0,.41,1.53,1.53);
        }
        double angle=rad(-89*(1-shield));
        pitch(angle);
        double radius=5.07+1.78*Math.sin(shield*Math.PI);
        for(int side=-1;side<=1;side+=2){
            box(Blocks.GRAY_CONCRETE,side*4.91,0,radius*.5,.41,1.22,radius);
            box(Blocks.GRAY_CONCRETE,side*4.84,-.11,radius-1.45,.44,7.19,2.73);
            box(Blocks.IRON_BLOCK,side*5.21,0,0,.25,.73,.73);
        }
        box(Blocks.GRAY_CONCRETE,0,-.16,radius,9.86,9.04,.56);
        box(Blocks.BLACK_CONCRETE,0,.08,radius+.45,7.35,3.64,.39);
        box(Blocks.CYAN_TERRACOTTA,0,.08,radius+.70,6.20,2.54,.18);
        box(Blocks.BLACK_CONCRETE,0,-3.17,radius+.32,4.52,.41,.18);
        pose.popPose();
    }

    private void arm(int side,double x,double up,double forward){
        var origin=side>0?left:right;
        // Choose the elbow plane in three dimensions. A hand at the ear
        // crosses shoulder height without flipping the elbow inside out.
        Vector3f grip=new Vector3f((float)x,(float)-up,(float)-forward).sub(origin);
        float span=grip.length();
        if(span<.001f)grip.set(0,1,0);else grip.div(span);
        Vector3f pole=new Vector3f((float)side*(.33f+Math.max(0,-grip.y)*.56f),.67f,1);
        Vector3f axis=grip.cross(pole,new Vector3f());
        if(axis.lengthSquared()<1e-5f)grip.cross(new Vector3f(side,0,0),axis);
        axis.normalize();
        axis.cross(grip,pole);
        double a=4.12,b=5.88,r=Math.max(3.95,Math.min(9.992,span));
        double cos=(sq(a)+sq(r)-sq(b))/(2*a*r);
        Vector3f humerus=new Vector3f(grip).mul((float)cos)
                .fma((float)Math.sqrt(Math.max(0,1-cos*cos)),pole);
        Vector3f normal=axis.cross(humerus,new Vector3f());
        double curl=Math.acos((sq(r)-sq(a)-sq(b))/(2*a*b));
        pose.pushPose();
        pose.translate(origin.x,origin.y,origin.z);
        pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(axis,humerus,normal)));
        mesh.arm(pose,vertices,light,side,-curl);
        pose.popPose();
    }
    static void paint(Scene scene,CrewGaze neck,Vec3 pos,float yaw,float turn,float gaze,String task,
                      double time,double stride,double walking,double work,double beat,int light){
        paint(scene,neck,pos,yaw,turn,gaze,task,time,stride,walking,work,beat,light,0);
    }
    static void paint(Scene scene,CrewGaze neck,Vec3 pos,float yaw,float turn,float gaze,String task,
                      double time,double stride,double walking,double work,double beat,int light,double shield){
        var rig=new CrewRig(scene,light);
        rig.shield=shield;
        Vec3 rel=pos.subtract(scene.camera());
        var p=scene.pose();
        p.pushPose();
        try{
            p.translate(rel.x,rel.y,rel.z);p.mulPose(Axis.YP.rotationDegrees(-yaw));
            p.scale(.0625f,-.0625f,-.0625f);
            rig.animate(neck,turn,gaze,task,time,stride,walking,work,beat);
        }finally{p.popPose();}
    }
    private static final net.minecraft.world.item.ItemStack FLIGHT_HELMET=
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET);
    static void pilot(Scene scene,Vec3 pos,float yaw,double turn,double gaze,int seat,
                      com.kltyton.sortie.hangar.CrewAssignment spec,double time,double stride,double walking,double gesture,double pivot,int light){
        boolean lead=seat==0;
        boolean slim=lead?Pilot.playerSlim():spec.slim();
        var rig=new CrewRig(scene,light,lead?Pilot.playerSkin():PilotRenderer.texture(spec.skin(),slim),slim);
        var gear=lead?net.minecraft.client.Minecraft.getInstance().player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)
                :spec.helmet().isEmpty()?net.minecraft.world.item.ItemStack.EMPTY:com.kltyton.sortie.hangar.PilotHelmets.model(spec.helmet());
        if(lead&&gear.isEmpty())gear=FLIGHT_HELMET;
        Vec3 rel=pos.subtract(scene.camera());
        var p=scene.pose();
        int carry=lead||seat==2?-1:1;
        double step=Math.sin(stride),breath=Math.sin(time*.084+seat);
        double rest=carry*(.65+.15*seat);
        Boot left=Boot.step(-1,rest,stride,walking,Math.max(0,-pivot),0);
        Boot right=Boot.step(1,rest,stride,walking,Math.max(0,pivot),0);
        double hip=Math.max(left.sole(),right.sole());
        double settle=beat(time,26,34,38,49);
        double nod=beat(time,32+seat,36+seat,37+seat,43+seat);
        double shift=(1-walking)*Math.sin(time*.039+seat*1.73);
        double lean=rad((slim?1.5:2.6)+walking*3+breath*.48+settle*1.65+gesture*(lead?1.4:.8));
        double shoulder=hip+10*Math.cos(lean),chest=10*Math.sin(lean);
        double grip=slim?5.55:6.13,hold=(seat==3?1.5:0)+.34*step*walking;
        double cradle=Math.sin(time*.11+seat)*.18+walking*.3+settle*.53;
        hold+=settle*(lead?1.34:.76)+gesture*.36+shift*.12;
        p.pushPose();
        try{
            p.translate(rel.x,rel.y,rel.z);p.mulPose(Axis.YP.rotationDegrees(-yaw));p.scale(.0625f,-.0625f,-.0625f);
            rig.transfer=.47*Math.cos(stride)*walking-.24*carry*(1-walking)-.61*pivot+.28*shift-.34*carry*gesture;
            double swing=Math.sin(stride-.38);
            double counter=carry*((lead?4.8:3.4)*(1-walking)-gesture*(lead?5.3:7.1)+shift);
            rig.spine(hip,lean,rad(counter-5.4*walking*swing+turn*.21),
                    rad(carry*(1.45+gesture*1.12)+1.93*walking*Math.cos(stride-.16)),
                    -turn+shift*1.32,gaze+breath*.83+nod*(slim?5.3:3.7));
            for(int side:new int[]{-1,1}){
                rig.leg(side,hip,side<0?left:right,0);
                double x=side*grip,y=shoulder-9.71,z=chest+.9+side*swing*4.2*walking;
                if(side==carry&&!gear.isEmpty()){
                    x=side*(lead?8.35:grip-.55);y=(lead?13.95:15.6)+hold+breath*.15;z=(lead?4.65:7.55)+cradle;
                }else if(side!=carry){
                    // Open hand to the other pilots, touch the headset,
                    // check the strap, or indicate the selected vehicle.
                    double follow=beat(time,34,41,44,52);
                    double tx=switch(seat){
                        case 0 -> side*(9.8+follow*1.65);
                        case 1 -> side*4.92;
                        case 2 -> -1.36;
                        default -> side*(8.84+follow*1.34);
                    };
                    double ty=switch(seat){
                        case 0 -> 18.82-1.32*follow;
                        case 1 -> 25.63;
                        case 2 -> 18.32+nod;
                        default -> 20.45-2.4*follow;
                    };
                    double tz=switch(seat){
                        case 0 -> 8.41;
                        case 1 -> 3.35;
                        case 2 -> 8.47;
                        default -> 9.86;
                    };
                    x=mix(x,tx,gesture);y=mix(y,ty,gesture);z=mix(z,tz,gesture);
                }
                rig.arm(side,x,y,z);
            }
        }finally{p.popPose();}
        if(!gear.isEmpty())scene.carry(gear,pos,yaw,
                new Vec3(carry*(lead?8.6:grip)/16,((lead?16.85:18.76)+hold+breath*.15)/16,(lead?.29:.53)+cradle/16));
    }
    static double seam(double time){
        double u=smooth((time%38-4)/20)*(1-smooth((time%38-27)/10));
        return (2*u-1)*1.82;
    }
    private static double beat(double age,double a,double b,double c,double d){
        return smooth((age-a)/(b-a))*(1-smooth((age-c)/(d-c)));
    }
    private void animate(CrewGaze neck,float turn,float gaze,String task,double time,double stride,double walking,double work,double beat){
        double breath=Math.sin(time*.077),scan=Math.sin(time*.043);
        boolean handle=task.equals("push")||task.equals("rail")||task.equals("marshall");
        double walk=smooth(walking),stance=smooth(work)*(handle?1:1-walk);
        // Set the gaze first, then transfer the weight and extend the hand.
        // Leave a quiet beat between inspection, operation and verification.
        double age=time%206;
        double reading=beat(age,8,25,96,116),acknowledge=beat(age,131,144,170,183);
        double wrench=beat(age,12,34,92,109)+beat(age,136,147,180,197);
        double verify=beat(age,103,114,126,137);
        double radio=beat(age,38,52,94,105),point=beat(age,126,145,165,184);
        double request=beat(age,11,30,103,122);
        double release=beat(age,127,145,173,192);
        double settle=beat(age,16,37,88,112)+beat(age,138,150,180,195);
        if(task.equals("clipboard")||task.equals("inspect")){
            gaze=(float)mix(gaze,4+reading*27+acknowledge*2,stance);
            turn+=(float)((1-reading)*stance*(13*scan-19*acknowledge));
        }else if(task.equals("patrol")){
            gaze+=(float)(stance*(7*radio-12*point+4*breath));
            turn+=(float)(stance*(22*point-16*radio));
        }else if(task.equals("ratchet")||task.equals("kneel")){
            gaze+=(float)(stance*((wrench-1)*16-8*verify));
            turn+=(float)(stance*(verify*19-7*wrench));
        }else if(task.equals("marshall"))turn+=(float)(16*scan*(1-request));
        else if(task.equals("rail"))turn+=(float)(-12*beat);
        else if(task.equals("push"))gaze+=(float)(beat*7*reading);
        neck.update(scene.clock(),turn,gaze+breath*.88);
        turn=neck.yaw();gaze=neck.pitch();
        boolean inspector=task.equals("inspect")||task.equals("direct");
        boolean kneeTask=task.equals("kneel");
        boolean fitter=task.equals("weld")||task.equals("bolt");
        double knee=kneeTask?stance*(.88+.12*settle):0;
        double step=Math.sin(stride);
        double brace=stance*(task.equals("ratchet")?wrench:task.equals("rail")?beat:0);
        Boot a=Boot.step(-1,.65,stride,walk,0,brace);
        Boot b=Boot.step(1,.65,stride,walk,0,brace);
        double hip=mix(Math.max(a.sole(),b.sole()),7.93,knee);
        transfer=.49*walk*Math.cos(stride)+stance*(kneeTask?.56:fitter?-.33:scan*.22);
        leg(-1,hip,a,knee);
        leg(1,hip,b,knee);
        double torque=Math.sin(time*.43)*wrench;
        double bend=switch(task){
            case "push" -> 6+walk*3;
            case "weld","bolt" -> 10+beat*1.8;
            case "ratchet" -> 5+wrench*10+torque*1.65-2*verify;
            case "kneel" -> 7+wrench*6+torque*1.4;
            case "clipboard","inspect" -> 2+reading*5;
            case "rail" -> 7.5+beat*2.3;
            case "patrol" -> 2+point*3;
            case "marshall" -> 2+request*3;
            case "at_ease" -> 1.6+acknowledge;
            case "fasten" -> 7+beat*3;
            case "controls" -> 4;
            case "pier" -> 12+8*beat;
            default -> 1;
        };
        double lean=rad(mix(1+walk*5,bend,stance)+breath*.52);
        double shoulder=hip+10*Math.cos(lean),chest=10*Math.sin(lean);
        double effort=switch(task){
            case "bolt","ratchet","kneel" -> -5+3.1*torque+beat*2.1;
            case "weld" -> -5.8+seam(time)*1.4;
            case "rail" -> 6.2-5*beat;
            case "inspect","clipboard" -> 7.2*reading-2.3*acknowledge;
            case "marshall" -> -6.74*release;
            case "direct" -> 4.2*scan-6.1*beat;
            case "patrol" -> 6*radio-8*point;
            default -> scan*1.42;
        };
        double twist=rad(stance*effort-turn*.16-5.6*walk*Math.sin(stride-.31)*(handle?.35:1));
        double sway=rad(1.86*walk*Math.cos(stride-.23)+stance*(.74*scan+effort*.24));
        spine(hip,lean,twist,sway,turn,gaze);
        double[] handX={-6.22,6.22},handY={0,0},handZ={0,0};
        for(int side:new int[]{-1,1}){
            double signal=.5-.5*Math.cos((age-26-side*1.05)*Math.PI/18);
            int i=side<0?0:1;
            double x=side*6.22,y=shoulder-9.77,z=chest+.44+scan*.24;
            switch(task){
                case "push" -> {
                    // At rest the driver checks the hook. Keep the other hand on the brake.
                    double check=side<0?beat*radio:0;
                    x=side*(4.76+check*1.49);y=15.84+check*8.1;z=9.28-6.62*check;
                }
                case "weld","bolt" -> {
                    double rotation=task.equals("bolt")?.82*beat:0;
                    double trace=task.equals("weld")?seam(time):0;
                    x=side<0?-2.4+Math.sin(rotation)*2.96+trace:2.55+.3*trace;
                    y=side<0?18.58-Math.cos(rotation)*2.96:16.3;
                    z=side<0?9.1:8.39+.39*scan;
                    if(task.equals("bolt")&&side<0)z-=1.42*(1-smooth((time%38-24)/9))*smooth((time%38-16)/5);
                }
                case "ratchet" -> {
                    if(side<0){
                        x=mix(-5.85,-1.89+1.76*torque,wrench);
                        y=mix(13.54+verify*5.2,17.42-.52*Math.abs(torque),wrench);
                        z=mix(5.48+verify*1.37,9.89,wrench);
                    }else{x=3.24+.46*torque;y=16.7;z=9.55+.62*wrench;}
                }
                case "kneel" -> {
                    if(side<0){
                        x=-3.04;y=mix(12.8+verify*2.25,10.88,wrench);
                        z=mix(4.21,8.47,wrench);
                    }else{x=3.04;y=10.88+verify*1.2;z=8.63-verify*2.2;}
                }
                case "clipboard","inspect" -> {
                    double writing=beat(age,23,34,81,96);
                    double note=(age%15)/15;
                    x=side<0?-5.25+writing*(4.12+2.62*note):4.31;
                    y=side<0?12.58+writing*(3.9+.28*Math.sin(age*1.1))+11.6*acknowledge:15.30;
                    z=side<0?3.3+writing*(3.45+.42*scan):7.14;
                }
                case "patrol","at_ease" -> {
                    if(side<0){
                        x=-6.12-radio*.53-point*1.29;y+=radio*12.08+point*9.42;z+=2.03*radio+point*8.88;
                    }else{y+=3.4+1.02*scan;z+=2.87;x=5.49;}
                }
                case "salute" -> {
                    if(side<0){x=-4.28;y=25.42+breath*.12;z=4.42;}
                }
                case "rail" -> {
                    // Grips at two different heights on the near inclined rail.
                    double salute=side<0?beat:0;
                    x=mix(2.12+side*1.48,-4.28,salute);
                    double grip=beat(time,7,15,23,34)*(side<0?1:-.38);
                    y=mix((side<0?20.15:14.23)+grip*1.8,25.4,salute);
                    z=mix(9.36,4.42,salute);
                }
                case "direct" -> {
                    double invite=beat(time,2,10,21,36);
                    if(side<0){
                        x=mix(-6.4-2.84*invite,-4.4,beat);
                        y=mix(12.95+6.27*invite,25.13,beat);
                        z=mix(2.85+6.16*invite,4.29,beat);
                    }else{
                        double clear=beat(time,15,27,37,51)*(1-beat);
                        x=6.1+5.1*clear;
                        y=13.3+5.8*clear+.39*scan;
                        z=3.96+3.88*clear;
                    }
                }
                case "marshall" -> {
                    // Straight ahead, hold, then sweep one arm out to release.
                    x=side*(6.88+request*(3.82-1.69*signal)+release*(side<0?6.16:.55));
                    y=14.17+request*(6.3+6.32*signal)+release*(side<0?7.62:13.12);
                    z=3.76+request*(3.24-3.6*signal)+release*(side<0?1.2:-1.14);
                }
                case "controls" -> {if(side<0){x=-5.42;y=17.08+scan*.28;z=6.74;}else{y=15.02;z=6.11;}}
                case "fasten" -> {x=side*3.12;y=20.85+beat*.39;z=9.31+beat*.50;}
                case "pier" -> {x=side*2.92;y=13.84-beat*1.76;z=8.21+beat*.72;}
                default -> {z+=.28*side*breath;}
            }
            double swing=side*Math.sin(stride-.34)*4.15;
            handX[i]=mix(side*6.26,x,stance);
            handY[i]=mix(shoulder-9.58+.92*walk*step*step,y,stance);
            handZ[i]=mix(chest+.65+swing*walk,z,stance);
            if(inspector&&side>0){
                double read=task.equals("inspect")?stance:0;
                handX[i]=mix(7.38,4.31,read);
                handY[i]=mix(shoulder-8.65+.52*walk*step*step,15.30,read);
                handZ[i]=mix(chest+2.68+swing*walk*.42,7.14,read);
            }
            if(fitter){
                // Hands stay on the trolley handles while it is in motion.
                double grip=1-stance;
                handX[i]=mix(handX[i],side*4.46,grip);
                handY[i]=mix(handY[i],15.62,grip);
                handZ[i]=mix(handZ[i],9.43,grip);
            }
            if(task.equals("weld")&&side>0){
                // Lift by the right temple, letting go before reaching the handle.
                double touch=beat(shield,0,.32,.69,1);
                var temple=headRotation.transform(new Vector3f(5.73f,-3.92f,-1.36f)).add(neckAnchor);
                handX[i]=mix(handX[i],temple.x,touch);
                handY[i]=mix(handY[i],-temple.y,touch);
                handZ[i]=mix(handZ[i],-temple.z,touch);
            }
            arm(side,handX[i],handY[i],handZ[i]);
        }
        // Props are drawn after all skin parts so changing the vertex buffer
        // cannot flush a half-drawn character.
        if(inspector){
            // Keep the board in the right hand while the other arm signals.
            // Pivot about the grip, from the outside of the thigh to reading height.
            double read=task.equals("inspect")?stance:0;
            pose.pushPose();
            pose.translate(handX[1],-handY[1],-handZ[1]);
            pose.mulPose(Axis.ZP.rotationDegrees((float)(-91*(1-read))));
            box(Blocks.GRAY_CONCRETE,-2.54,-.17,0,7.52,.49,5.77);
            box(Blocks.WHITE_TERRACOTTA,-2.54,.12,0,6.86,.15,5.18);
            box(Blocks.GRAY_CONCRETE,-2.54,.26,2.14,2.38,.21,.61);
            pose.popPose();
            return;
        }
        if(stance<.08&&!fitter&&!task.equals("patrol")&&!task.equals("marshall"))return;
        double x=handX[0],y=handY[0],z=handZ[0];
        if(task.equals("clipboard")){
            box(Blocks.GRAY_CONCRETE,1.77,handY[1]-.17,handZ[1],7.52,.49,5.77);
            box(Blocks.WHITE_TERRACOTTA,1.77,handY[1]+.12,handZ[1],6.86,.15,5.18);
            box(Blocks.GRAY_CONCRETE,1.77,handY[1]+.26,handZ[1]+2.14,2.38,.21,.61);
        }else if(task.equals("weld")){
            box(Blocks.BLACK_CONCRETE,x,y,z,1.48,2.17,2.3);
            box(Blocks.COPPER_BLOCK,x,y,z+1.36,1.22,1.22,1.2);
            box(Blocks.IRON_BLOCK,x,y,z+2.44,.59,.59,1.31);
            weldingHood();
        }else if(task.equals("bolt")){
            // Pivot at the socket. The free end and the wrist trace the same arc.
            pose.pushPose();
            double turnSocket=.82*beat*stance;
            pose.translate(x-Math.sin(turnSocket)*2.96,-y-Math.cos(turnSocket)*2.96,-z-1.61);
            pose.mulPose(Axis.ZP.rotation((float)-turnSocket));
            box(Blocks.IRON_BLOCK,0,-1.88,0,.64,4.05,.58);
            box(Blocks.GRAY_CONCRETE,0,-3.59,0,1.10,1.78,1.26);
            box(Blocks.IRON_BLOCK,0,0,.51,1.62,1.62,1.88);
            pose.popPose();
        }else if(task.equals("marshall")){
            for(int i=0;i<2;i++){
                pose.pushPose();
                pose.translate(handX[i],-handY[i],-handZ[i]);
                pose.mulPose(Axis.ZP.rotationDegrees((float)((i==0?-1:1)*(8+release*(i==0?61:2)))));
                box(Blocks.BLACK_CONCRETE,0,.37,0,.95,3.71,.95);
                box(Blocks.ORANGE_CONCRETE,0,5.28,0,1.26,6.21,1.26);
                box(Blocks.WHITE_CONCRETE,0,7.7,0,1.29,.58,1.29);
                pose.popPose();
            }
        }else if(task.equals("patrol")){
            box(Blocks.GRAY_CONCRETE,x,y,z+.64,1.54,2.78,1.12);
            box(Blocks.BLACK_CONCRETE,x-.42,y+2.16,z+.64,.29,2.27,.29);
        }else if(task.equals("ratchet")){
            // Fixed socket over the bench block. Swing the handle about it.
            double socket=mix(x,1.78,wrench);
            double end=mix(y-.4,16.29,wrench);
            double dz=socket-x,dy=end-y;
            pose.pushPose();pose.translate(x,-y,-z);
            pose.mulPose(Axis.ZP.rotation((float)-Math.atan2(dy,dz)));
            double length=Math.hypot(dz,dy);
            box(Blocks.IRON_BLOCK,length*.5,0,0,length+.42,.59,.68);
            box(Blocks.BLACK_CONCRETE,0,0,0,1.68,.91,.95);
            pose.popPose();
            box(Blocks.GRAY_CONCRETE,socket,end,z,1.49,1.49,1.62);
            box(Blocks.IRON_BLOCK,socket,end,z+1.41,.68,.69,1.64);
        }else if(kneeTask){
            box(Blocks.GRAY_CONCRETE,x,y+.04,z+.31,1.24,1.49,2.81);
            box(Blocks.YELLOW_TERRACOTTA,x,y,z+1.13,1.31,1.54,.44);
            pose.pushPose();pose.translate(x,-y,-z-2.47);
            pose.mulPose(Axis.ZP.rotation((float)(time*.82*wrench)));
            box(Blocks.IRON_BLOCK,0,0,0,.61,.61,1.78);
            pose.popPose();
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
