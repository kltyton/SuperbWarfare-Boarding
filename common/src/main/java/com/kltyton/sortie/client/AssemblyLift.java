package com.kltyton.sortie.client;

import java.util.LinkedHashMap;
import java.util.Map;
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

    final boolean jack;
    private final boolean sidePanel,fixture,track;
    private final Map<String,Mount> mounts=new LinkedHashMap<>();
    private Vec3 dock,axis,loadPoint;
    private double axleSpan;
    private final double returnTime;

    // In camera-relative space, accumulated over all children of one PartUnit.
    static final class Mount {
        final Vector3f min=new Vector3f(),max=new Vector3f();
        void clear(){min.set(Float.POSITIVE_INFINITY);max.set(Float.NEGATIVE_INFINITY);}
        Mount(){clear();}
        Vec3 center(){return new Vec3((min.x+max.x)*.5,(min.y+max.y)*.5,(min.z+max.z)*.5);}
        double radius(Vec3 along){
            return .5*(Math.abs(along.x)*(max.x-min.x)+Math.abs(along.z)*(max.z-min.z));
        }
    }
    AssemblyLift(int section,int i,int count,AssemblyRecipe recipe){
        this.section=section;
        jack=(section==3||section==4)&&recipe.line!=AssemblyRecipe.Line.BOAT;
        sidePanel=(section==5||section==6)&&recipe.runningGear();
        fixture=recipe.rack(section);
        track=recipe.line==AssemblyRecipe.Line.TRACK;
        duration=.85f/Math.max(1,count);
        start=.103f+i*duration;
        returnTime=Math.min(1.24,(.999-start)/duration-.83);
    }
    private static double ease(double x){x=Mth.clamp(x,0,1);return x*x*(3-2*x);}
    boolean measuring(float u){return (u-start)/duration<(jack?.83+returnTime:1.0);}
    boolean active(float u){return u>=start&&u<start+duration;}
    boolean ready(){return low.isFinite()&&high.isFinite();}
    void reset(float u){
        phase=(u-start)/duration;
        low.set(Float.POSITIVE_INFINITY);high.set(Float.NEGATIVE_INFINITY);
        java.util.Arrays.fill(best,Double.POSITIVE_INFINITY);
        delta=Vec3.ZERO;
        for(var mount:mounts.values())mount.clear();
    }
    void include(Vector3f min,Vector3f max,String name){
        low.min(min);high.max(max);
        if(jack||fixture){
            String key=track?"bogie":name;
            var mount=mounts.computeIfAbsent(key,k->new Mount());
            mount.min.min(min);mount.max.max(max);
        }
    }
    Iterable<Mount> mounts(){return mounts.values();}
    void contacts(){
        alongZ=high.z-low.z>high.x-low.x+.0005;
        halfSpan=(alongZ?high.z-low.z:high.x-low.x)*.29;
        center=new Vec3((low.x+high.x)*.5,low.y,(low.z+high.z)*.5);
        loadHeight=high.y-low.y;
    }
    void probe(Vector3f point){
        double a=alongZ?point.z-center.z:point.x-center.x;
        double cross=alongZ?point.x-center.x:point.z-center.z;
        double h=point.y-low.y;
        int side=a<-.0001?0:1;
        double x=Math.abs(a)-halfSpan;
        double distance=x*x+.34*cross*cross;
        double top=distance+2.25*(loadHeight-h)*(loadHeight-h);
        double base=distance+1.62*h*h;
        if(top<best[side]-.0005){best[side]=top;upper[side].set(point);}
        if(base<best[side+2]-.0005){best[side+2]=base;lower[side].set(point);}
    }
    // Pre-roll the next delivery during the current fit. The operator does not
    // reverse the dolly until the sling has taken the weight and cleared it.
    double travel(){
        if(jack){
            double feed=ease(1+(phase-.31)/Math.min(1.72,.31+start/duration));
            return feed*(1-ease((phase-.83)/returnTime));
        }
        double feed=ease(1+phase/Math.min(1.48,start/duration));
        return feed*(1-ease((phase-.38)/.96));
    }
    double clamp(){return ease((phase-.049)/.105)*(1-ease((phase-.75)/.075));}
    double withdraw(){return ease((phase-.774)/.081);}
    double bridge(){return ease((phase-.79)/.21);}
    double winch(){return ease(phase/.113)*(1-withdraw());}
    double support(){return jack?1-ease((phase-.765)/.09):1-ease((phase-.242)/.108);}
    double torque(){return ease((phase-.58)/.10)*(1-ease((phase-.76)/.067));}
    double turns(){return ease((phase-.605)/.154)*Math.PI*3.5;}
    Vec3 axle(){return axis;}
    Vec3 carrier(){return jack&&ready()?rail.base().lerp(dock,travel()):rail.at(travel());}
    Vec3 hub(Mount mount){return loadPoint.add(mount.center().subtract(center));}
    double underside(Scene scene){return scene.camera().y+center.y;}
    boolean track(){return track;}
    double local(float u){return (u-start)/duration;}
    Vec3 mountOffset(Mount mount){return mount.center().subtract(center);}
    double under(Mount mount){return mount.min.y-low.y;}
    Vec3 clampPoint(Scene s,Mount mount){return s.camera().add(mount.center()).add(delta).add(0,(mount.max.y-mount.min.y)*.5,0);}
    boolean fixture(){return fixture;}
    double working(){return ease((phase-.67)/.09)*(1-ease((phase-.84)/.09));}
    Vec3 shift(){return delta;}
    Vec3 hook(Scene s){return s.camera().add(center).add(delta).add(0,loadHeight+.43,0);}
    Vec3 grip(Scene s,int i){return s.camera().add(new Vec3(upper[i])).add(delta);}
    Vec3 toe(int i){return new Vec3(lower[i]).subtract(center);}
    double overhang(Vec3 direction){
        return (Math.abs(direction.x)*(high.x-low.x)+Math.abs(direction.z)*(high.z-low.z))*.5;
    }
    double baseOffset(int k){return lower[k].y-low.y;}
    double overrun(){return Math.max(0,overhang(rail.ahead())-1.025);}
    double height(){return loadHeight;}
    void place(Scene s,Entity v,AssemblyTransport transport,AssemblyCrane crane){
        rail=transport.rail(section);
        if(!ready())return;
        for(int k=0;k<2;k++){
            if(!Double.isFinite(best[k]))upper[k].set(upper[1-k]);
            if(!Double.isFinite(best[k+2]))lower[k].set(lower[1-k]);
        }
        Vec3 goal=s.camera().add(center);
        if(jack){
            // Wheel carriers come up the rear aisles and mate sideways.
            // Keep each spindle on the dolly until the nuts have been tightened.
            axis=GroundCrew.at(v,section==3?-1:1,0,0).subtract(v.position());
            axleSpan=overhang(axis);
            dock=goal.add(axis.scale(axleSpan+1.32));
            dock=new Vec3(dock.x,rail.base().y,dock.z);
            Vec3 cart=carrier();
            double height=Mth.lerp(ease((phase-.28)/.21),DECK,goal.y-dock.y+.021);
            height-=.021*ease((phase-.59)/.05);
            // Stage the wheels just inboard of the mast, never through its deck.
            Vec3 feed=cart.subtract(axis.scale(axleSpan+.73)).add(0,height,0);
            loadPoint=feed.lerp(goal,ease((phase-.46)/.18));
            if(phase>=.64)loadPoint=goal;
            delta=phase>=.64?Vec3.ZERO:loadPoint.subtract(goal);
            return;
        }
        Vec3 load=rail.at(phase<0?travel():1).add(rail.ahead().scale(overrun())).add(0,DECK,0);
        double top=crane.maxHeight()-loadHeight-1.06;
        double over=Math.min(top,Math.max(goal.y,load.y)+Math.min(1.85,.79+loadHeight*.31));
        clearance=Math.max(Math.max(goal.y,load.y)+.08,over);
        double raised=ease((phase-.169)/.167);
        double line=ease((phase-.315)/.289);
        double settle=ease((phase-.582)/.135);
        // Leave a short diagonal approach for the locating pins. Do not
        // shift the cargo while the operator is still rolling back the jack.
        if(sidePanel){
            Vec3 out=GroundCrew.at(v,section==5?-1:1,0,0).subtract(v.position());
            Vec3 wait=goal.add(out.scale(.73));
            Vec3 aligned=load.lerp(wait,ease((phase-.298)/.244));
            double y=Mth.lerp(raised,load.y,clearance);
            y=Mth.lerp(ease((phase-.536)/.113),y,goal.y);
            Vec3 fit=new Vec3(aligned.x,y,aligned.z).lerp(goal,ease((phase-.641)/.099));
            delta=phase>=.74?Vec3.ZERO:fit.subtract(goal);
            return;
        }
        double engagement=section==5||section==6?.119:.035;
        double engage=line*(1-engagement)+engagement*ease((phase-.623)/.117);
        double y=Mth.lerp(raised,load.y,clearance);
        y=Mth.lerp(settle,y,goal.y+.052);
        y-=.052*ease((phase-.707)/.033);
        delta=phase>=.74?Vec3.ZERO:new Vec3((load.x-goal.x)*(1-engage),y-goal.y,(load.z-goal.z)*(1-engage));
    }
}
