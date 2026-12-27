package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.VehicleGeometry;
import com.kltyton.sortie.hangar.Vehicles;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Three cuts with a continuous screen direction. Frame relative to the
 * interpolated hull, so a network correction cannot make the subject slide. */
final class EntryCamera {
    private final Entity leader;
    private final VehicleGeometry.Profile hull;
    private final int style,side;
    private final boolean flight;
    private int previous=-1;
    private Vec3 arm,focus;
    private double roll;
    private int safety;

    EntryCamera(Entity lead,int style,int side,boolean aircraft){
        leader=lead;this.style=style;
        hull=VehicleGeometry.profile(lead);
        // Never alternate between the ground and air rigs over a bump.
        flight=aircraft&&!lead.onGround()&&!lead.isInWater()&&lead.level().noCollision(lead,
                lead.getBoundingBox().move(0,-1.4,0).deflate(.03));
        var at=FlightDirector.Show.at(lead,1);
        var across=Vec3.directionFromRotation(0,lead.getYRot()-90).scale(side*(hull.halfWidth()+hull.halfLength()*2.2));
        this.side=clearance(at,across)+.13<clearance(at,across.scale(-1))?-side:side;
    }
    double lens(int shot){
        return switch(shot){
            case 7 -> flight?41:39;
            case 10 -> flight?40:46;
            default -> flight?34:37;
        };
    }
    private record Plan(Vec3 arm,Vec3 aim,double roll){}

    FlightDirector.Frame frame(List<Entity> actors,int shot,double u,float t,double elapsed){
        Vec3 base=FlightDirector.Show.at(leader,t);
        float yaw=Mth.rotLerp(t,leader.yRotO,leader.getYRot());
        Vec3 nose=Vec3.directionFromRotation(0,yaw);
        Vec3 right=new Vec3(nose.z,0,-nose.x);
        double bank=flight?Mth.clamp(Vehicles.roll(leader,t),-55,55):0;
        Plan plan=shot==10?pass(nose,right,u,bank):portrait(actors,shot,base,t,nose,right,u,bank);
        boolean cut=previous!=shot;
        if(cut){previous=shot;safety=0;}
        double gain=cut?1:-Math.expm1(-.31*Math.max(0,elapsed));
        arm=cut?plan.arm:arm.lerp(plan.arm,gain);
        focus=cut?plan.aim:focus.lerp(plan.aim,gain);
        roll+=(plan.roll-roll)*gain;
        Vec3 eye=safeEye(base,nose,right);
        Vec3 look=base.add(safety==0||shot==8&&safety==1?focus:Vec3.ZERO).subtract(eye);
        return new FlightDirector.Frame(eye,(float)Math.toDegrees(Math.atan2(-look.x,look.z)),
                -(float)Math.toDegrees(Math.atan2(look.y,look.horizontalDistance())),(float)roll);
    }
    private Plan pass(Vec3 forward,Vec3 right,double u,double bank){
        double w=hull.halfWidth(),l=hull.halfLength(),h=hull.height();
        double range=Math.max(Math.max(w,l),h*.85);
        if(flight){
            double y=style%2==0?-.43+.78*u:.55-.47*u;
            Vec3 arm=right.scale(side*(w+range*(1.21-.27*u)))
                    .add(forward.scale(l*(-1.26+2.83*u))).add(0,y*range,0);
            return new Plan(arm,forward.scale(l*(.61*u-.12)).add(0,.045*h,0),side*(5-8*u)-bank*.25);
        }
        // Wheel-height tracking pass, with enough room to clear the door
        // mirror and a neighbouring lane. The eye never crosses the bonnet.
        double slide=style%2==0?u:1-u;
        double reach=Math.max(w+range*1.09,h*1.95);
        double along=l*(.14+1.58*slide);
        double aboveRoad=Math.max(.62,h*(.26+.29*slide));
        Vec3 boom=right.scale(side*reach).add(forward.scale(along))
                .add(0,aboveRoad-Math.max(.43,h*.47),0);
        return new Plan(boom,forward.scale(l*(.09+.32*slide)).add(0,-h*.057,0),0);
    }
    // Solve the horizontal and vertical frustum inequalities separately.
    // The closest side of the closest hull sets the minimum distance.
    private static final class Fit {
        final Vec3 sight,x,y;
        final double horizontal,vertical;
        double left=Double.POSITIVE_INFINITY,right=-left,bottom=left,top=-left;
        Fit(Vec3 sight,double fov){
            this.sight=sight;
            x=new Vec3(sight.z,0,-sight.x).normalize();
            y=sight.cross(x);
            var window=Minecraft.getInstance().getWindow();
            vertical=Math.tan(Math.toRadians(fov*.5));
            horizontal=vertical*window.getWidth()/Math.max(1,window.getHeight());
        }
        void add(Vec3 p){
            double depth=p.dot(sight);
            double a=p.dot(x),b=p.dot(y);
            left=Math.min(left,a-depth*horizontal*.91);
            right=Math.max(right,a+depth*horizontal*.91);
            bottom=Math.min(bottom,b-depth*vertical*(.685));
            top=Math.max(top,b+depth*vertical*(.685));
        }
        Plan compose(double minimum,double zoom,boolean badge,double roll){
            double d=Math.max(minimum,Math.max((right-left)/(1.82*horizontal),(top-bottom)/(1.37*vertical)))*zoom;
            Vec3 center=x.scale((left+right)*.5).add(y.scale((top+bottom)*.5));
            if(badge)center=center.subtract(y.scale(d*vertical*.316));
            return new Plan(center.add(sight.scale(d)),center,roll);
        }
    }
    private Plan portrait(List<Entity> actors,int shot,Vec3 base,float t,Vec3 nose,Vec3 right,double u,double bank){
        boolean reveal=shot==8;
        boolean group=actors.size()>1;
        double arc,slope;
        if(flight){
            arc=reveal?150+21*u:(style%2==0?114:34)-28*u;
            slope=reveal?.31+.21*u:(style%3==1?.24:-.23)+.14*u;
        }else{
            // A shallow diagonal offsets the rear car from the lead. Gain
            // elevation across the reveal so both rows stay readable.
            arc=reveal?(group?19-11*u:48-31*u):(style%2==0?66:41)-22*u;
            slope=reveal?(group?.36+.15*u:.10+.16*u):.048+.14*u;
        }
        double a=Math.toRadians(arc);
        Vec3 sight=nose.scale(Math.cos(a)).add(right.scale(side*Math.sin(a))).add(0,slope,0).normalize();
        Fit fit=new Fit(sight,lens(shot));
        double range=Math.max(hull.halfLength(),hull.halfWidth());
        for(var unit:actors){
            if(!unit.isAlive()||!reveal&&unit!=leader)continue;
            var p=VehicleGeometry.profile(unit);
            var delta=FlightDirector.Show.at(unit,t).subtract(base);
            double limit=flight?Math.max(74,range*6.5):Math.max(26,range*6);
            double fade=1-Mth.smoothstep(Mth.clamp((delta.length()-limit)/(.58*limit),0,1));
            if(fade<=0)continue;
            Vec3 axis=Vec3.directionFromRotation(flight?Vehicles.pitch(unit,t):0,Mth.rotLerp(t,unit.yRotO,unit.getYRot()));
            Vec3 cross=new Vec3(axis.z,0,-axis.x).normalize();
            Vec3 up=axis.cross(cross);
            for(int i=-1;i<=1;i+=2)for(int k=-1;k<=1;k+=2){
                var corner=delta.add(axis.scale(i*p.halfLength()*.91)).add(cross.scale(k*p.halfWidth()*.92));
                fit.add(corner.add(up.scale(-.47*p.height())).scale(fade));
                fit.add(corner.add(up.scale(.53*p.height())).scale(fade));
            }
        }
        return fit.compose(range*(flight?2.43:2.05),reveal?1.005+.075*u:1.16-.17*u,
                reveal,flight?side*(3.6-5*u)-bank*.10:0);
    }
    private double clearance(Vec3 base,Vec3 offset){
        return clearance(leader,base,offset);
    }
    static double clearance(Entity leader,Vec3 base,Vec3 offset){
        double distance=offset.length();
        if(distance<.01)return 0;
        var level=leader.level();
        Vec3 end=base.add(offset);
        double limit=1;
        // Cover the near plane, not only a ray through its centre.
        for(int i=0;i<5;i++){
            Vec3 pad=switch(i){
                case 1 -> new Vec3(.17,.17,0);
                case 2 -> new Vec3(-.17,-.17,0);
                case 3 -> new Vec3(0,.17,-.17);
                case 4 -> new Vec3(0,-.17,.17);
                default -> Vec3.ZERO;
            };
            var origin=base.add(pad);
            var hit=level.clip(new ClipContext(origin,end.add(pad),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,leader));
            if(hit.getType()!=HitResult.Type.MISS)
                limit=Math.min(limit,Math.max(0,(hit.getLocation().distanceTo(origin)-.38)/distance));
        }
        return limit;
    }
    private Vec3 safeEye(Vec3 base,Vec3 nose,Vec3 right){
        double length=Math.max(hull.halfLength(),hull.height());
        // Stay on an alternate rail until the cut. Reconsidering the
        // original rail on every pass caused a wall-edge strobe.
        Vec3 best=Vec3.ZERO;
        double score=-1;
        for(int step=0;step<6;step++){
            int choice=(safety+step)%6;
            Vec3 offset=switch(choice){
                case 0 -> arm;
                case 1 -> previous==8
                        ?nose.scale((flight?-1:1)*arm.horizontalDistance()*.94).add(0,arm.y+arm.length()*.21,0)
                        :arm.add(0,Math.max(length,arm.length()*.63),0);
                case 2 -> nose.scale(-length*2.6).add(0,length*1.38,0);
                case 3,4 -> right.scale((choice==3?side:-side)*(hull.halfWidth()+length*1.75)).add(0,length*.62,0);
                default -> nose.scale(length*.38).add(0,length*3.6,0);
            };
            double fraction=clearance(base,offset);
            if(fraction>=.97){safety=choice;return base.add(offset.scale(fraction));}
            if(offset.length()*fraction>score){score=offset.length()*fraction;best=offset.scale(fraction);}
        }
        return base.add(best);
    }
}
