package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.Action;
import com.kltyton.sortie.hangar.VehicleGeometry;
import com.kltyton.sortie.hangar.Vehicles;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Ace Combat 8 inspired squadron introduction choreography.
 * Four archetypes (M18 Lux Lunae canopy-orbit, M04 Shark tail-to-nose unbroken glide,
 * M01 Joker broadside-to-head-on symmetrical lock, M25 low-angle backlit echelon)
 * let the intro theme build first, then sweep into a hero front-quarter formation
 * portrait as the squadron emblem locks onto the lower-left.
 */
final class EntryCamera {
    static final int END=Action.ENTRY_TICKS;
    static final int SWEEP_TICK=212, REVEAL_TICK=222;

    private final Entity leader;
    private final VehicleGeometry.Profile hull;
    private final int style,side;
    private final boolean flight;
    private int previousCut=-1;
    private Vec3 arm,focus;
    private double roll,currentFov=34;
    private int safety;

    EntryCamera(Entity lead,int style,int side,boolean aircraft){
        this.leader=lead;
        this.style=Math.floorMod(style,4);
        this.hull=VehicleGeometry.profile(lead);
        this.flight=aircraft&&!lead.onGround()&&!lead.isInWater()&&lead.level().noCollision(lead,
                lead.getBoundingBox().move(0,-1.4,0).deflate(.03));
        var at=FlightDirector.Show.at(lead,1);
        double probeDist=hull.halfWidth()+hull.halfLength()*2.35;
        var across=Vec3.directionFromRotation(0,lead.getYRot()-90).scale(side*probeDist);
        this.side=clearance(at,across)+.12<clearance(at,across.scale(-1))?-side:side;
    }

    double lens(){return currentFov;}

    private record Plan(Vec3 arm,Vec3 aim,double roll,double fov,int cut){}

    private static double smooth(double x){
        double t=Mth.clamp(x,0,1);
        return t*t*(3-2*t);
    }
    private static double quintic(double x){
        double t=Mth.clamp(x,0,1);
        return t*t*t*(10+t*(6*t-15));
    }
    private static double glide(double x){
        double t=Mth.clamp(x,0,1);
        return .62*t+.38*smooth(t);
    }

    FlightDirector.Frame frame(List<Entity> actors,double time,float partial,double elapsed){
        Vec3 base=FlightDirector.Show.at(leader,partial);
        float yaw=Mth.rotLerp(partial,leader.yRotO,leader.getYRot());
        float pitch=flight?Mth.clamp(Vehicles.pitch(leader,partial),-18,18):0;
        Vec3 nose=Vec3.directionFromRotation(pitch*.35f,yaw);
        Vec3 right=new Vec3(nose.z,0,-nose.x).normalize();
        double bank=flight?Mth.clamp(Vehicles.roll(leader,partial),-55,55):0;

        Plan plan=switch(style){
            case 0 -> planLuxLunae(actors,base,partial,nose,right,time,bank);
            case 1 -> planShark(actors,base,partial,nose,right,time,bank);
            case 2 -> planJoker(actors,base,partial,nose,right,time,bank);
            default -> planEchelon(actors,base,partial,nose,right,time,bank);
        };

        boolean cut=previousCut!=plan.cut;
        if(cut){previousCut=plan.cut;safety=0;}
        double gain=cut?1:-Math.expm1(-.34*Math.max(0,elapsed));
        arm=cut?plan.arm:arm.lerp(plan.arm,gain);
        focus=cut?plan.aim:focus.lerp(plan.aim,gain);
        roll=cut?plan.roll:roll+(plan.roll-roll)*gain;
        currentFov=cut?plan.fov:currentFov+(plan.fov-currentFov)*gain;

        // Subtle cinema-rig breathing so high-speed tracking feels alive without jitter
        double sec=time*.05;
        double amp=flight?.026:.014;
        Vec3 breath=right.scale(Math.sin(sec*2.3)*amp).add(0,Math.cos(sec*1.7)*amp*.75,0);
        double microRoll=Math.sin(sec*1.35)*(flight?.32:.08);

        Vec3 eye=safeEye(base,nose,right).add(breath);
        Vec3 lookTarget=base.add(safety==0?focus:focus.scale(.55));
        Vec3 look=lookTarget.subtract(eye);
        return new FlightDirector.Frame(eye,
                (float)Math.toDegrees(Math.atan2(-look.x,look.z)),
                -(float)Math.toDegrees(Math.atan2(look.y,look.horizontalDistance())),
                (float)(roll+microRoll));
    }

    /**
     * Archetype 0 (M18 LUX LUNAE 22ND):
     * Act I  (0..82t):   Front-nose tight canopy pull-out revealing menacing head-on silhouette.
     * Act II (82..138t): Intimate pilot/cockpit front-cheek close-up.
     * Act III(138..300t): Unbroken signature orbit from tight cockpit-side around the nose,
     *                     pulling back & slightly up as wingmen rise into formation behind lead.
     */
    private Plan planLuxLunae(List<Entity> actors,Vec3 base,float t,Vec3 nose,Vec3 right,double time,double bank){
        double w=hull.halfWidth(),l=hull.halfLength(),h=hull.height();
        double range=Math.max(Math.max(w,l),h*.9);
        if(time<82){
            double u=glide(time/82.);
            double fov=Mth.lerp(u,28,36);
            double d=flight?range*(1.55+1.35*u):range*(1.85+1.15*u);
            double a=Math.toRadians(flight?(10-6*u):(16-10*u));
            double slope=flight?(-.04+.12*u):(.04+.08*u);
            Vec3 sight=nose.scale(Math.cos(a)).add(right.scale(side*Math.sin(a))).add(0,slope,0).normalize();
            Vec3 aim=nose.scale(l*(.38-.28*u)).add(0,h*(flight?.16:.05),0);
            return new Plan(aim.add(sight.scale(d)),aim,flight?side*(2.5-3.5*u)-bank*.12:0,fov,0);
        }
        if(time<138){
            double u=glide((time-82)/56.);
            double fov=flight?26:32;
            if(flight){
                double along=l*(.78-.22*u);
                Vec3 aim=nose.scale(l*(.32-.06*u)).add(0,h*.28,0);
                Vec3 cam=right.scale(side*(w*.58+range*.58)).add(nose.scale(along+range*.85)).add(0,h*(.36+.09*u),0);
                return new Plan(cam,aim,side*(3.2-1.8*u)-bank*.22,fov,1);
            }
            Vec3 aim=nose.scale(l*(.18+.18*u)).add(0,h*.14,0);
            Vec3 cam=right.scale(side*(w+range*.85)).add(nose.scale(l*(.45+.55*u))).add(0,Math.max(.55,h*.24)-Math.max(.43,h*.47)+.18*u,0);
            return new Plan(cam,aim,0,fov,1);
        }
        // Unbroken orbit sweep from tight cockpit/nose flank -> full hero formation lock
        // Keep slope low-level (-0.06 -> +0.06) for aircraft so skyscrapers & golden clouds fill the frame,
        // and keep the lead jet bold and prominent in the upper foreground like AC8 M18!
        double raw=(time-138)/(END-138.);
        double orbit=quintic(Mth.clamp(raw/.48,0,1));
        double drift=glide(Mth.clamp((raw-.44)/.56,0,1));
        double arc=flight?(72-52*orbit-8*drift):(64-44*orbit-7*drift);
        double slope=flight?(-.04+.09*orbit+.04*drift):(.06+.17*orbit+.07*drift);
        double fov=Mth.lerp(orbit,flight?29:33,flight?34:37);
        Plan close=tightOrbitPlan(nose,right,arc,slope,range*(flight?1.52:1.68),
                nose.scale(l*(.34-.22*orbit)).add(0,h*(flight?.18:.08),0),fov,flight?side*(4.2-5.5*orbit)-bank*.12:0,2);
        Plan hero=formationPortrait(actors,base,t,nose,right,arc,slope,fov,
                1.00+.08*drift,true,flight?side*(2.6-3.8*drift)-bank*.10:0,2);
        double blend=quintic(Mth.clamp((raw-.14)/.38,0,1));
        return blendPlans(close,hero,blend,2);
    }

    /**
     * Archetype 1 (M04 SHARK):
     * Act I (0..78t):   Distant narrow-telephoto formation establishing shot (music swells).
     * Act II(78..300t): EPIC 11-second UNBROKEN glide: tight along tail fins & engines ->
     *                   forward past cockpit & wing -> continuous arc around nose cone pulling
     *                   out to reveal all wingmen emerging behind lead on emblem slam!
     */
    private Plan planShark(List<Entity> actors,Vec3 base,float t,Vec3 nose,Vec3 right,double time,double bank){
        double w=hull.halfWidth(),l=hull.halfLength(),h=hull.height();
        double range=Math.max(Math.max(w,l),h*.9);
        if(time<78){
            double u=glide(time/78.);
            double arc=flight?(52-18*u):(42-14*u);
            double slope=flight?(-.10+.08*u):(.18+.06*u);
            return formationPortrait(actors,base,t,nose,right,arc,slope,flight?21:25,
                    1.28-.14*u,false,flight?side*(2.2-1.6*u)-bank*.08:0,10);
        }
        double raw=(time-78)/(END-78.);
        if(raw<.36){
            // Continuous forward glide along tail fins -> wing -> cockpit side
            double u=glide(raw/.36);
            double along=l*(-1.08+1.82*u);
            double lat=w+range*(flight?.76:.94)-range*.10*u;
            double elev=flight?h*(.26-.04*u):Math.max(.56,h*.28)-Math.max(.43,h*.47)+h*.10*u;
            Vec3 cam=right.scale(side*lat).add(nose.scale(along)).add(0,elev,0);
            Vec3 aim=nose.scale(l*(-.45+1.02*u)).add(0,h*(flight?.18:.06),0);
            return new Plan(cam,aim,flight?side*(3.8-2.2*u)-bank*.18:0,flight?30:34,11);
        }
        // Seamless continuation around nose -> front-quarter formation pullback
        double sweep=quintic(Mth.clamp((raw-.36)/.34,0,1));
        double hold=glide(Mth.clamp((raw-.66)/.34,0,1));
        double arc=flight?(86-66*sweep-9*hold):(82-62*sweep-8*hold);
        double slope=flight?(-.02+.08*sweep+.05*hold):(.06+.18*sweep+.08*hold);
        double fov=Mth.lerp(sweep,flight?30:34,flight?34:37);
        double closeDist=range*(flight?1.68:1.82);
        Vec3 closeAim=nose.scale(l*(.57-.45*sweep)).add(0,h*(flight?.16:.06),0);
        Plan close=tightOrbitPlan(nose,right,arc,slope,closeDist,closeAim,fov,flight?side*(1.6-3.2*sweep)-bank*.14:0,11);
        Plan hero=formationPortrait(actors,base,t,nose,right,arc,slope,fov,
                1.00+.08*hold,true,flight?side*(2.0-3.5*hold)-bank*.09:0,11);
        double blend=quintic(Mth.clamp((raw-.38)/.32,0,1));
        return blendPlans(close,hero,blend,11);
    }

    /**
     * Archetype 2 (M01 JOKER):
     * Act I (0..86t):   Wide high-oblique formation cruise against skyline/clouds.
     * Act II(86..300t): Unbroken 90-degree broadside -> graceful arc around front to
     *                   symmetrical dead-head-on formation lock!
     */
    private Plan planJoker(List<Entity> actors,Vec3 base,float t,Vec3 nose,Vec3 right,double time,double bank){
        double l=hull.halfLength(),h=hull.height(),w=hull.halfWidth();
        double range=Math.max(Math.max(w,l),h*.9);
        if(time<86){
            double u=glide(time/86.);
            double arc=flight?(66-22*u):(50-16*u);
            double slope=flight?(.24-.08*u):(.26-.06*u);
            return formationPortrait(actors,base,t,nose,right,arc,slope,flight?24:27,
                    1.26-.10*u,false,flight?-side*(2.5-2*u)-bank*.08:0,20);
        }
        double raw=(time-86)/(END-86.);
        double arcU=quintic(Mth.clamp(raw/.56,0,1));
        double hold=glide(Mth.clamp((raw-.54)/.46,0,1));
        // Broadside (90 deg) sweeping all the way to symmetrical front (6 deg -> 2 deg)
        double arc=flight?(90-84*arcU-4*hold):(84-72*arcU-6*hold);
        double slope=flight?(-.03+.08*arcU+.04*hold):(.08+.16*arcU+.07*hold);
        double fov=Mth.lerp(arcU,flight?30:33,flight?33:36);
        Plan close=tightOrbitPlan(nose,right,arc,slope,range*(flight?1.95:2.05),
                nose.scale(l*(.12*(1-arcU))).add(0,h*(flight?.10:.05),0),fov,flight?side*(2.8-3.0*arcU)-bank*.12:0,21);
        Plan hero=formationPortrait(actors,base,t,nose,right,arc,slope,fov,
                1.02+.08*hold,true,flight?side*(1.2-2.4*hold)-bank*.08:0,21);
        double blend=quintic(Mth.clamp((raw-.16)/.40,0,1));
        return blendPlans(close,hero,blend,21);
    }

    /**
     * Archetype 3 (M25 LUX LUNAE 33RD/44TH):
     * Act I  (0..74t):   Dramatic low under-belly / asphalt wheel-level high-speed skim.
     * Act II (74..144t): High-speed wingtip/flank tracking pass across formation.
     * Act III(144..300t): Hero backlit low-angle 3/4 front-side echelon staircase framing
     *                     the entire squad towering against sky & towers!
     */
    private Plan planEchelon(List<Entity> actors,Vec3 base,float t,Vec3 nose,Vec3 right,double time,double bank){
        double w=hull.halfWidth(),l=hull.halfLength(),h=hull.height();
        double range=Math.max(Math.max(w,l),h*.9);
        if(time<74){
            double u=glide(time/74.);
            if(flight){
                Vec3 cam=right.scale(side*(w*.42+range*(.62-.15*u)))
                        .add(nose.scale(l*(-.95+2.05*u)))
                        .add(0,-Math.max(h*.65,range*.42),0);
                Vec3 aim=nose.scale(l*(.25+.35*u)).add(0,h*.08,0);
                return new Plan(cam,aim,side*(6.5-8.5*u)-bank*.28,42,30);
            }
            double above=Math.max(.52,h*.22)-Math.max(.43,h*.47);
            Vec3 cam=right.scale(side*(w+range*.95)).add(nose.scale(l*(-1.15+2.35*u))).add(0,above,0);
            Vec3 aim=nose.scale(l*(-.15+.65*u)).add(0,-h*.06,0);
            return new Plan(cam,aim,0,38,30);
        }
        if(time<144){
            double u=glide((time-74)/70.);
            double along=l*(-1.30+2.95*u);
            double lat=w+range*(flight?1.18:1.12)-range*.26*u;
            double elev=flight?range*(.34-.22*u):h*(.32-.12*u);
            Vec3 cam=right.scale(side*lat).add(nose.scale(along)).add(0,elev,0);
            Vec3 aim=nose.scale(l*(-.15+.62*u)).add(0,h*(flight?.12:.04),0);
            return new Plan(cam,aim,flight?side*(4.5-6.5*u)-bank*.22:0,flight?36:40,31);
        }
        double u=glide((time-144)/(END-144.));
        double arc=flight?(42-18*u):(36-18*u);
        // Low upward heroic look for aircraft; rising clear road angle for convoy
        double slope=flight?(-.12+.14*u):(.18+.16*u);
        return formationPortrait(actors,base,t,nose,right,arc,slope,flight?33:36,
                1.00+.09*u,true,flight?side*(3.8-4.5*u)-bank*.10:0,32);
    }

    private Plan tightOrbitPlan(Vec3 nose,Vec3 right,double arcDeg,double slope,double dist,Vec3 aim,double fov,double roll,int cut){
        double a=Math.toRadians(arcDeg);
        Vec3 sight=nose.scale(Math.cos(a)).add(right.scale(side*Math.sin(a))).add(0,slope,0).normalize();
        return new Plan(aim.add(sight.scale(dist)),aim,roll,fov,cut);
    }

    private static Plan blendPlans(Plan a,Plan b,double w,int cut){
        return new Plan(a.arm.lerp(b.arm,w),a.aim.lerp(b.aim,w),Mth.lerp(w,a.roll,b.roll),Mth.lerp(w,a.fov,b.fov),cut);
    }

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
            left=Math.min(left,a-depth*horizontal*.89);
            right=Math.max(right,a+depth*horizontal*.89);
            bottom=Math.min(bottom,b-depth*vertical*.66);
            top=Math.max(top,b+depth*vertical*.66);
        }
        Plan compose(double minimum,double maximum,double zoom,boolean badge,double roll,double fov,int cut){
            double rawD=Math.max(minimum,Math.max((right-left)/(1.78*horizontal),(top-bottom)/(1.32*vertical)));
            // Keep the lead jet heroic & bold in foreground; let trailing wingmen recede naturally in depth
            double d=Math.min(maximum,rawD)*zoom;
            Vec3 center=x.scale((left+right)*.5).add(y.scale((top+bottom)*.5));
            // Anchor composition strongly toward the leader while giving clean room to wingmen
            center=center.scale(.45);
            // Push the formation cleanly into the upper ~62% so the lower-left emblem never overlaps the lead hull
            if(badge)center=center.subtract(y.scale(d*vertical*.26));
            return new Plan(center.add(sight.scale(d)),center,roll,fov,cut);
        }
    }

    private Plan formationPortrait(List<Entity> actors,Vec3 base,float t,Vec3 nose,Vec3 right,
                                   double arcDeg,double slope,double fov,double zoom,boolean badge,double roll,int cut){
        double a=Math.toRadians(arcDeg);
        Vec3 sight=nose.scale(Math.cos(a)).add(right.scale(side*Math.sin(a))).add(0,slope,0).normalize();
        Fit fit=new Fit(sight,fov);
        double range=Math.max(hull.halfLength(),hull.halfWidth());
        for(var unit:actors){
            if(!unit.isAlive())continue;
            var p=VehicleGeometry.profile(unit);
            var delta=FlightDirector.Show.at(unit,t).subtract(base);
            double limit=flight?Math.max(66,range*6.0):Math.max(28,range*6.2);
            double fade=1-Mth.smoothstep(Mth.clamp((delta.length()-limit)/(.50*limit),0,1));
            if(fade<=0)continue;
            Vec3 axis=Vec3.directionFromRotation(flight?Vehicles.pitch(unit,t):0,Mth.rotLerp(t,unit.yRotO,unit.getYRot()));
            Vec3 cross=new Vec3(axis.z,0,-axis.x).normalize();
            Vec3 up=axis.cross(cross);
            for(int i=-1;i<=1;i+=2)for(int k=-1;k<=1;k+=2){
                var corner=delta.add(axis.scale(i*p.halfLength()*.88)).add(cross.scale(k*p.halfWidth()*.88));
                fit.add(corner.add(up.scale(-.45*p.height())).scale(fade));
                fit.add(corner.add(up.scale(.50*p.height())).scale(fade));
            }
        }
        double minD=range*(flight?2.45:2.10);
        double maxD=range*(flight?(badge?3.85:5.40):(badge?4.40:5.50));
        return fit.compose(minD,maxD,zoom,badge,roll,fov,cut);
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
        for(int i=0;i<5;i++){
            Vec3 pad=switch(i){
                case 1 -> new Vec3(.18,.18,0);
                case 2 -> new Vec3(-.18,-.18,0);
                case 3 -> new Vec3(0,.18,-.18);
                case 4 -> new Vec3(0,-.18,.18);
                default -> Vec3.ZERO;
            };
            var origin=base.add(pad);
            var hit=level.clip(new ClipContext(origin,end.add(pad),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,leader));
            if(hit.getType()!=HitResult.Type.MISS)
                limit=Math.min(limit,Math.max(0,(hit.getLocation().distanceTo(origin)-.40)/distance));
        }
        return limit;
    }

    private Vec3 safeEye(Vec3 base,Vec3 nose,Vec3 right){
        double length=Math.max(hull.halfLength(),hull.height());
        Vec3 best=Vec3.ZERO;
        double score=-1;
        for(int step=0;step<6;step++){
            int choice=(safety+step)%6;
            Vec3 offset=switch(choice){
                case 0 -> arm;
                // Keep a front-facing cinematic angle when nudging above street furniture
                case 1 -> arm.add(0,Math.max(length*.65,arm.length()*.28),0);
                case 2 -> nose.scale(Math.max(length*2.5,arm.horizontalDistance()*.92)).add(0,Math.max(length*.85,arm.y+length*.6),0);
                case 3,4 -> right.scale((choice==3?side:-side)*(hull.halfWidth()+length*1.85)).add(nose.scale(length*1.1)).add(0,length*.72,0);
                default -> nose.scale(length*1.9).add(0,length*2.4,0);
            };
            if(!flight&&base.y+offset.y<leader.getY()+.52)offset=new Vec3(offset.x,leader.getY()+.52-base.y,offset.z);
            double fraction=clearance(base,offset);
            if(fraction>=.96){safety=choice;return base.add(offset.scale(fraction));}
            if(offset.length()*fraction>score){score=offset.length()*fraction;best=offset.scale(fraction);}
        }
        return base.add(best);
    }
}
