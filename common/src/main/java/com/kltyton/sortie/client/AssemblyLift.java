package com.kltyton.sortie.client;

import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Tooling lives for a single fit. Measured vertices are relative to the camera,
 * including pose, root rotation, scale and the vehicle's actual ground offset. */
final class AssemblyLift {
    private final int section;
    final float start;
    private final float duration,stroke;
    private final Vector3f low=new Vector3f(), high=new Vector3f(), shift=new Vector3f();
    private final Vector3f bottom=new Vector3f(),top=new Vector3f();

    AssemblyLift(int section,int i,int count,float stroke){
        this.section=section;this.stroke=stroke;
        duration=.909f/Math.max(1,count);
        start=.076f+i*duration;
    }
    boolean active(float u){return u>=start&&u<start+duration;}
    private float feedTime(){return Math.min(start,duration*.93f);}
    boolean feeding(float u){return u>=start-feedTime()&&u<start;}
    boolean present(float u){return feeding(u)||u>=start;}
    private float rise(float u){return ease(1+(u-start)/feedTime());}
    void reset(){
        low.set(Float.POSITIVE_INFINITY);high.set(Float.NEGATIVE_INFINITY);
    }
    void include(Vector3f p){
        if(p.y<low.y)bottom.set(p);
        if(p.y>high.y)top.set(p);
        low.min(p);high.max(p);
    }
    boolean ready(){return low.isFinite()&&high.isFinite();}
    private static float ease(float x){x=Mth.clamp(x,0,1);return x*x*(3-2*x);}
    private boolean roller(){return section<=2||section>=4&&section<=7;}
    Vector3f offset(Scene scene,Entity vehicle,float u){
        float t=(u-start)/duration;
        // Long approach on the floor, short stroke to seat the locating pins,
        // then separate the support from the load before it is withdrawn.
        float remaining=1-.89f*ease((t-.10f)/.52f)-.11f*ease((t-.57f)/.21f);
        float travel=stroke*remaining;
        float x=0,z=0,y=travel;
        if(section==0)y=travel*.24f;
        else if(section==1||section==2){
            z=(section==1?-1:1)*travel;
            y=travel*.19f;
        }else if(section>=4&&section<=7){
            x=(section%2==0?1:-1)*travel;
            y=travel*(section<6?.15f:.24f);
        }
        // Bring each section up on a freight platform before coupling the
        // hook or rolling it into the jig. Compute the depth from the actual
        // highest vertex so no part is already in sight on its first frame.
        if(u<start){
            float ceiling=(float)(scene.camera().y+top.y-vehicle.getY());
            float distance=Math.max(.06f,ceiling+y+.082f);
            y-=distance*(1-rise(u));
        }
        return shift.set(x,y,z).rotateY(-vehicle.getYRot()*Mth.DEG_TO_RAD);
    }
    void render(Scene s,Entity v,float progress){
        if(!ready()||s.camera().distanceToSqr(v.position())>72*72)return;
        double release=release(progress);
        double carrier=rise(progress)*(1-release);
        if(carrier<.002)return;
        if(release>.998)return;
        Vec3 offset=s.camera().add(new Vec3(shift));
        Vec3 contact=offset.add(new Vec3(bottom));
        if(feeding(progress)){
            // Painted threshold strips slide apart as the deck is raised.
            var p=s.pose();
            Vec3 at=offset.add(new Vec3((low.x+high.x)*.5,0,(low.z+high.z)*.5)).subtract(s.camera());
            int light=LevelRenderer.getLightColor(v.level(),v.blockPosition().above());
            double stroke=Math.sin(Math.PI*rise(progress));
            double width=Math.min(4.2,high.x-low.x+.32),depth=Math.min(3.6,high.z-low.z+.32);
            p.pushPose();p.translate(at.x,v.getY()-s.camera().y+.023,at.z);
            for(int side:new int[]{-1,1})
                s.part(Blocks.YELLOW_TERRACOTTA,side*(width*.5+.1),0,0,.065,.028,depth*stroke,light);
            p.popPose();
        }
        if(roller()&&contact.y-v.getY()>.05&&contact.y-v.getY()<4.35){
            Vec3 foot=PilotShow.support(v,new Vec3(contact.x,v.getY(),contact.z));
            if(foot!=null&&Math.abs(foot.y-v.getY())<=.45&&contact.y>foot.y+.05){
                trolley(s,v,foot,contact.y-foot.y,release);
                return;
            }
        }
    }
    private void trolley(Scene s,Entity v,Vec3 foot,double height,double release){
        int light=LevelRenderer.getLightColor(v.level(),BlockPos.containing(foot.add(0,.6,0)));
        var p=s.pose();
        Vec3 r=foot.subtract(s.camera());
        p.pushPose();p.translate(r.x,r.y,r.z);p.mulPose(Axis.YP.rotationDegrees(-v.getYRot()));
        if(section>=4)p.mulPose(Axis.YP.rotationDegrees(90));
        double h=Math.max(.004,height*(1-release));
        double wheel=Math.min(.122,h*.19);
        double track=Math.min(.53,Math.max(.24,height*.29));
        for(int a=-1;a<=1;a+=2)for(int b=-1;b<=1;b+=2){
            s.part(Blocks.BLACK_CONCRETE,a*track*.78,wheel,b*track,wheel*1.06,wheel*2,wheel*2,light);
            s.part(Blocks.IRON_BLOCK,a*(track*.78+wheel*.55),wheel,b*track,.016,wheel*.79,wheel*.79,light);
        }
        double deck=wheel*1.8;
        s.part(Blocks.GRAY_CONCRETE,0,deck,0,track*1.54,wheel*.82,track*2.18,light);
        double raised=h-deck;
        s.part(Blocks.YELLOW_TERRACOTTA,0,deck+raised*.28,0,track*.72,raised*.56,track*.72,light);
        s.part(Blocks.IRON_BLOCK,0,deck+raised*.77,0,track*.38,raised*.48,track*.38,light);
        s.part(Blocks.BLACK_CONCRETE,0,h-wheel*.28,0,track*1.57,wheel*.56,track*1.41,light);
        p.popPose();
    }
    Vec3 pickup(Scene s){
        return ready()&&!roller()?s.camera().add(new Vec3(top)).add(new Vec3(shift)):null;
    }
    float lower(float progress){return ease((progress-start)/(duration*.11f));}
    float release(float progress){return ease(((progress-start)/duration-.78f)/.22f);}
}
