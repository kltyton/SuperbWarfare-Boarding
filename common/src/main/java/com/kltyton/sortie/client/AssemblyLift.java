package com.kltyton.sortie.client;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The same subassembly travels on the dolly, under the hoist and onto the jig.
 * All anchors are measured on the posed mesh, in camera-relative level space. */
final class AssemblyLift {
    static final double DECK=.46;
    final int section;
    final float start,duration;
    private final Vector3f low=new Vector3f(),high=new Vector3f();
    private final Vector3f[] upper={new Vector3f(),new Vector3f()},lower={new Vector3f(),new Vector3f()};
    private final double[] best=new double[4];
    private Vec3 center,delta=Vec3.ZERO;
    private boolean alongZ;
    private double halfSpan;
    private AssemblyTransport.Rail rail;
    private double loadHeight,clearance;
    private float phase;

    AssemblyLift(int section,int i,int count){
        this.section=section;
        duration=.85f/Math.max(1,count);
        start=.103f+i*duration;
    }
    private static double ease(double x){x=Mth.clamp(x,0,1);return x*x*(3-2*x);}
    boolean done(float u){return u>=start+duration;}
    boolean active(float u){return u>=start&&u<start+duration;}
    boolean ready(){return low.isFinite()&&high.isFinite();}
    void reset(float u){
        phase=(u-start)/duration;
        low.set(Float.POSITIVE_INFINITY);high.set(Float.NEGATIVE_INFINITY);
        java.util.Arrays.fill(best,Double.POSITIVE_INFINITY);
        delta=Vec3.ZERO;
    }
    void include(Vector3f p){low.min(p);high.max(p);}
    void contacts(){
        alongZ=high.z-low.z>high.x-low.x;
        halfSpan=(alongZ?high.z-low.z:high.x-low.x)*.29;
        center=new Vec3((low.x+high.x)*.5,low.y,(low.z+high.z)*.5);
        loadHeight=high.y-low.y;
    }
    void probe(Vector3f point){
        double a=alongZ?point.z-center.z:point.x-center.x;
        double cross=alongZ?point.x-center.x:point.z-center.z;
        double h=point.y-low.y;
        int side=a<0?0:1;
        double x=Math.abs(a)-halfSpan;
        double distance=x*x+.34*cross*cross;
        double top=distance+2.25*(loadHeight-h)*(loadHeight-h);
        double base=distance+1.62*h*h;
        if(top<best[side]){best[side]=top;upper[side].set(point);}
        if(base<best[side+2]){best[side+2]=base;lower[side].set(point);}
    }
    // Pre-roll the next delivery during the current fit. The operator does not
    // reverse the dolly until the sling has taken the weight and cleared it.
    double travel(){
        double feed=ease(1+phase/Math.min(1.48,start/duration));
        return feed*(1-ease((phase-.38)/.96));
    }
    double clamp(){return ease((phase-.049)/.105)*(1-ease((phase-.75)/.075));}
    double withdraw(){return ease((phase-.774)/.081);}
    double bridge(){return ease((phase-.79)/.21);}
    double winch(){return ease(phase/.113)*(1-withdraw());}
    double support(){return 1-ease((phase-.242)/.108);}
    double working(){return ease((phase-.67)/.09)*(1-ease((phase-.84)/.09));}
    Vec3 shift(){return delta;}
    Vec3 hook(Scene s){return s.camera().add(center).add(delta).add(0,loadHeight+.16,0);}
    Vec3 grip(Scene s,int i){return s.camera().add(new Vec3(upper[i])).add(delta);}
    Vec3 toe(int i){return new Vec3(lower[i]).subtract(center);}
    double overhang(Vec3 direction){
        return (Math.abs(direction.x)*(high.x-low.x)+Math.abs(direction.z)*(high.z-low.z))*.5;
    }
    double baseOffset(int k){return lower[k].y-low.y;}
    double overrun(){return Math.max(0,overhang(rail.ahead())-1.025);}
    double height(){return loadHeight;}
    void place(Scene s,Entity v,AssemblyTransport transport,AssemblyCrane crane){
        if(!ready())return;
        for(int k=0;k<2;k++){
            if(!Double.isFinite(best[k]))upper[k].set(upper[1-k]);
            if(!Double.isFinite(best[k+2]))lower[k].set(lower[1-k]);
        }
        rail=transport.rail(section);
        Vec3 goal=s.camera().add(center);
        Vec3 load=rail.at(phase<0?travel():1).add(rail.ahead().scale(overrun())).add(0,DECK,0);
        double top=crane.maxHeight()-loadHeight-.79;
        double over=Math.min(top,Math.max(goal.y,load.y)+Math.min(1.85,.79+loadHeight*.31));
        clearance=Math.max(Math.max(goal.y,load.y)+.08,over);
        double raised=ease((phase-.169)/.167);
        double line=ease((phase-.315)/.289);
        double settle=ease((phase-.582)/.135);
        // Leave a short diagonal approach for the locating pins. Do not
        // shift the cargo while the operator is still rolling back the jack.
        double engagement=section==5||section==6?.119:.035;
        double engage=line*(1-engagement)+engagement*ease((phase-.623)/.117);
        double y=Mth.lerp(raised,load.y,clearance);
        y=Mth.lerp(settle,y,goal.y+.052);
        y-=.052*ease((phase-.707)/.033);
        delta=phase>=.74?Vec3.ZERO:new Vec3((load.x-goal.x)*(1-engage),y-goal.y,(load.z-goal.z)*(1-engage));
    }
}
