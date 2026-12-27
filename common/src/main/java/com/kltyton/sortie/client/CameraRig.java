package com.kltyton.sortie.client;

import net.minecraft.world.entity.Entity;
import com.kltyton.sortie.hangar.Vehicles;
import com.kltyton.sortie.hangar.Hangar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import com.kltyton.sortie.hangar.VehicleGeometry;
import net.minecraft.client.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

final class CameraRig {
    private final Minecraft mc=Minecraft.getInstance();
    private final ArmorStand dolly=new ArmorStand(mc.level,0,0,0);
    private final CameraType before=mc.options.getCameraType();
    private final Entity original=mc.getCameraEntity();
    private final boolean hidden=mc.options.hideGui;
    private int previous=-1;
    private Vec3 ramp;
    private boolean alternate;
    private ApronFormation lastGroup;
    private int lastCut=-1;
    private Vec3 clip(Vec3 center,Vec3 desired){
        double len=desired.distanceTo(center);
        for(double dx:new double[]{-.19,.19})for(double dy:new double[]{-.15,.15}){
            Vec3 from=center.add(dx,dy,0);
            var hit=mc.level.clip(new ClipContext(from,desired.add(dx,dy,0),ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,dolly));
            if(hit.getType()!=HitResult.Type.MISS)len=Math.min(len,Math.max(.2,hit.getLocation().distanceTo(from)-.35));
        }
        // Sliding leaves are drawn by the terminal, so a world ray alone misses them.
        // The union of the four nested leaves spans the rail from the gap to the jamb.
        for(var h:Hangar.VISIBLE){
            var doors=h.doors;
            if(h.isRemoved()||h.getLevel()!=mc.level||!doors.installed()||h.getBlockPos().distSqr(BlockPos.containing(center))>128*128)continue;
            boolean ns=doors.heading().getAxis()==Direction.Axis.Z;
            for(boolean exit:new boolean[]{false,true}){
                Vec3 rail=Vec3.atBottomCenterOf(doors.portal(exit)).add(0,4.5,0);
                double slide=doors.opening(exit,0);
                double gap=12.5*slide;
                double half=(15.63-gap)*.5;
                for(int side:new int[]{-1,1}){
                    double offset=side*(gap+half);
                    Vec3 mid=rail.add(ns?offset:0,0,ns?0:offset);
                    var wall=AABB.ofSize(mid,ns?half*2:2,9,ns?2:half*2);
                    var touch=wall.clip(center,desired);
                    if(touch.isPresent())len=Math.min(len,Math.max(.2,touch.get().distanceTo(center)-.28));
                }
            }
        }
        return center.add(desired.subtract(center).normalize().scale(len));
    }
    boolean owns(Entity view){return view==dolly;}
    Entity mountedView(Entity current,boolean taxi){
        // A mount can switch the Minecraft POV after ClientTick. Reuse the already
        // sampled shot, never resample vehicle movement in a per-frame event.
        if(taxi&&previous>=50&&previous<=52)return dolly;
        return owns(current)?dolly:null;
    }
    private Vec3 followEye,followTarget;
    private int followCut=-1;
    private Entity tracked,visible;
    private Vec3 fromEye,fromTarget;
    private int travel,length;
    private boolean fromWorkshop;
    private double fromLens;
    void leaveWorkshop(){
        fromWorkshop=previous==143&&followEye!=null;
        fromLens=workLens;
    }
    double selectionLens(){
        if(!fromWorkshop||length<=0)return 43;
        return Mth.lerp(Mth.smoothstep(Math.min(1,travel/(double)length)),fromLens,43);
    }
    // When the old lens is inside the next hull, keep the old model until
    // the *rendered* camera (including partial ticks) has cleared it.
    Entity display(Entity selected,Vec3 lens){
        if(selected==null||visible==null||visible==selected||!selected.position().equals(visible.position()))return selected;
        var bounds=VehicleGeometry.bounds(selected,selected.position());
        if(bounds.inflate(1.12).contains(lens)&&(selected!=tracked||travel<length))return visible;
        // On a large increase in scale, let the lens clear the nose by enough
        // to frame it. No hold for a lateral switch between similar subjects.
        if(selected==tracked&&travel<length*.74&&fromEye!=null&&bounds.inflate(1.12).contains(fromEye))
            return visible;
        visible=selected;
        return selected;
    }
    private double aspect(){
        var window=mc.getWindow();
        return Math.max(.3,(double)window.getWidth()/Math.max(1,window.getHeight()));
    }
    private double standbyLens=43;
    double standbyLens(){return standbyLens;}
    // The four moving shots share a fixed flight line. Distances are local to
    // the aircraft, and the horizon and apparent size are set by the lens.
    void startStandby(ApronFormation group){
        previous=lastCut=followCut=-1;
        lastGroup=null;followEye=followTarget=null;
        alternate=false;
        group.advance(0);
        standby(group,0);
    }
    void standby(ApronFormation group,int time){
        int cut=time/160%4;
        double t=time%160/160.0;
        double u=.85*t+.15*t*t*(3-2*t);
        Entity lead=group.lead;
        int n=group.flight.size();
        Entity last=group.flight.get(n-1);
        var p=VehicleGeometry.profile(lead);
        var rear=VehicleGeometry.profile(last);
        double side=group.flank;
        double d=p.halfLength(),w=p.halfWidth(),h=p.height();
        boolean air=Vehicles.kind(lead).equals("AIRPLANE");
        Vec3 eye,target;
        standbyLens=43;
        if(group!=lastGroup||lastCut!=cut){
            alternate=false;lastGroup=group;lastCut=cut;
        }
        if(group.distributed||aspect()<1.17){
            target=group.center.add(0,group.height*.37,0);
            double radius=Math.max(group.span/aspect(),group.depth+group.height)*1.8;
            eye=group.at(radius*.21*Math.sin(time*.008),radius,radius*.61);
        }else if(cut==0){
            // A stationary sight line down the noses. The final roll and the
            // independently timed canopies move against the distant hangar.
            if(n>1){
                double scale=Math.max(d,Math.max(1.9,w*1.22));
                double offset=Math.min(group.span*.32,scale*1.65);
                standbyLens=air?17.6:27;
                eye=group.mark(0,side*scale*(1.96+.06*u),Math.max(.57,h*(.207+.032*u)),scale*(1.84-.17*u));
                target=group.mark(0,-side*offset,h*.442,d*(.60+.054*u));
            }else{
                double scale=Math.max(1.8,Math.max(d,w));
                standbyLens=air?25:32;
                eye=group.mark(0,side*scale*(1.85+.29*u),h*(.26+.08*u),scale*(2.25-.32*u));
                target=group.mark(0,0,h*.45,d*(.18-.1*u));
            }
        }else if(cut==1){
            // Pass the nearest exhaust at the right edge, then settle on the
            // next tail, with the rest of the line receding beyond it.
            var second=group.flight.get(Math.max(0,n-2));
            var mid=VehicleGeometry.profile(second);
            double scale=Math.max(group.height,Math.max(rear.halfLength(),mid.halfLength())*.55);
            // A short outside aircraft can have its tail several metres ahead
            // of the inner aircraft. Set the track behind the rearmost nozzle.
            Vec3 forward=GroundCrew.at(last,0,0,1).subtract(last.position());
            double edge=rear.halfLength();
            for(var member:group.flight)
                edge=Math.max(edge,VehicleGeometry.profile(member).halfLength()+last.position().subtract(member.position()).dot(forward));
            standbyLens=air?27.8:34;
            eye=GroundCrew.at(last,-side*scale*(2.31-1.32*u),scale*(.50+.047*u),-edge-scale*(1.04+.22*u));
            target=GroundCrew.at(second,0,mid.height()*(.30+.045*u),mid.halfLength()*(-.51+.21*u));
        }else if(cut==2){
            // A boom up from the nose gear past the canopy reveals the next
            // parked aircraft over the sill. Do not add a second glass mesh.
            double cockpit=switch(Vehicles.key(lead)){
                case "superbwarfare:j_16"->5.42;
                case "ywzj_vehicle:j10c"->4.68;
                case "superbwarfare:a_10a"->3.32;
                default->air?d*.41:d*.13;
            };
            double level=Vehicles.key(lead).equals("superbwarfare:a_10a")?2.77:h*(air?.55:.67);
            double scale=Math.max(1,Math.max(level,d*.26));
            standbyLens=air?26:32;
            double travel=Math.max(scale*2.52,w*.88);
            eye=GroundCrew.at(lead,side*(travel+u*.44),level+scale*(-.36+.98*u),cockpit+scale*(.51+.39*u));
            target=GroundCrew.at(lead,0,level+scale*(-.227+.70*u),cockpit+scale*(.16+.13*u));
        }else if(air&&n>1){
            // Follow the shadow line diagonally across the wing root. End on
            // the neighbouring pair of fins without showing the world boundary.
            var neighbour=group.flight.get(1);
            double gap=group.mark(0,0,0,0).distanceTo(group.mark(1,0,0,0));
            double scale=Math.max(d,Math.max(w,VehicleGeometry.profile(neighbour).halfLength()));
            double along=gap*(.16+1.02*u);
            double crane=Math.max(group.height*2.04,scale*1.43);
            standbyLens=32;
            eye=group.mark(0,side*(scale*1.46-along),crane+scale*.20*u,-scale*(1.56-.19*u));
            target=group.mark(0,-side*along,h*(.29-.12*u),scale*(.05-.36*u));
        }else{
            // Lead with the whole moving flight. Approach from the apron side,
            // so the hangar itself never masks the outer two aircraft.
            double span=group.span,depth=group.depth,height=group.height;
            standbyLens=46;
            double distance=Math.max(depth*.76+height,span/(2*aspect()*Math.tan(Math.toRadians(23)))*1.19+depth*.45);
            double slide=side*(-.29+.21*u);
            eye=group.at(distance*slide,height*.61+distance*(.235-.11*u),distance*(1.03-.07*u));
            target=group.at(-side*.038*span,height*.38,-(1-u)*Math.min(4,depth*.17));
        }
        if(!group.distributed&&aspect()>=1.17)
            standbyLens=Math.toDegrees(2*Math.atan(Math.tan(Math.toRadians(standbyLens*.5))*Math.max(1,1.72/aspect())));
        Vec3 safe=clip(target,eye);
        if(alternate||safe.distanceToSqr(eye)>1.2){
            alternate=true;standbyLens=43;
            target=group.center.add(0,group.height*.4,0);
            double fit=Math.max(group.depth+group.height,group.span/aspect())*1.65;
            safe=clip(target,group.at(fit*(.22-.3*t),fit,fit*.72));
            cut+=4;
        }
        // A distant dolly can leave the loaded client grid on a four-ship pass.
        // Shorten the track first and compensate optically, without moving the aircraft.
        int radius=mc.options.getEffectiveRenderDistance()*16-8;
        Vec3 focus=mc.player.position();
        double fit=Math.min(radius/Math.max(1,Math.max(Math.abs(safe.x-focus.x),Math.abs(safe.z-focus.z))),1);
        if(fit<1||!mc.level.hasChunkAt(BlockPos.containing(safe))){
            Vec3 start=safe;
            for(int i=0;i<28;i++){
                if(Math.abs(safe.x-focus.x)<radius&&Math.abs(safe.z-focus.z)<radius
                        &&mc.level.hasChunkAt(BlockPos.containing(safe)))break;
                safe=safe.lerp(target, .08);
            }
            double old=start.distanceTo(target),recent=safe.distanceTo(target);
            if(recent<old*.62||!mc.level.hasChunkAt(BlockPos.containing(safe))){
                // Stay over the strip on short render distances. Keep the full
                // flight horizontal instead of skewing it toward the player.
                target=group.center.add(0,group.height*.38,0);
                Vec3 crane=group.at(group.span*(.025-.045*u),Math.max(group.depth,group.span*.57)+group.height,group.depth*.49);
                safe=clip(target,crane);
                if(!mc.level.hasChunkAt(BlockPos.containing(safe)))
                    safe=clip(target,target.lerp(focus,.22).add(0,Math.max(10,old*.76),0));
                recent=safe.distanceTo(target);
                if(cut==3&&!group.distributed){
                    standbyLens=Math.toDegrees(2*Math.atan(Math.max(group.span*1.18/aspect(),group.depth*1.19)/(recent*2)));
                    aim(target,safe,120+cut);
                    return;
                }
            }
            double tangent=Math.tan(Math.toRadians(standbyLens*.5))*old/Math.max(1,recent);
            standbyLens=Math.min(82,Math.toDegrees(2*Math.atan(tangent)));
        }
        aim(target,safe,120+cut);
    }
    public void tick(Entity v,int page,int time,Vec3 empty,float facing){
        boolean browsing=page==0;
        if(!browsing){fromWorkshop=false;followEye=followTarget=null;followCut=-1;tracked=visible=null;length=0;}
        if(v==null){
            if(empty==null){restore();return;}
            // A vacant stand is a live shot too. Ease away from the last subject
            // while the world and the browsing timeline continue to advance.
            double a=time*.009;
            Vec3 end=empty.add(0,1.75+.12*Math.sin(a),0);
            Vec3 eye=clip(end,empty.add(new Vec3(4.2*Math.sin(a),1.32+.18*Math.cos(a),12.2+Math.cos(a))
                    .yRot((float)Math.toRadians(-facing))));
            if(browsing&&followEye!=null){
                eye=followEye.lerp(eye,.11);
                end=followTarget.lerp(end,.11);
            }
            visible=tracked=null;
            followTarget=end;followEye=eye;followCut=-1;
            aim(end,eye,90);
            return;
        }
        var spec=VehicleGeometry.profile(v);
        double w=spec.halfWidth(),h=Math.min(6,spec.height()),d=spec.halfLength();
        int cut=(time/160)%(page==3?4:3);
        double t=(time%160)/160.0;
        double pan=2*t-1;
        Vec3 target=GroundCrew.at(v,0,h*.59,d*.30),eye;
        switch(cut){
            case 0 -> eye=GroundCrew.at(v,-w*.355+pan*Math.min(w*.32,2.9),.83+t*.15,Math.max(d*1.22+2.2,w*1.82));
            case 1 -> {
                double travel=.76*t+.24*t*t*(3-2*t);
                target=GroundCrew.at(v,0,h*.485,d*(.43-.32*travel));
                eye=GroundCrew.at(v,w+3.0,Math.max(2.14,h*.39)+.36*travel,d*(.97-.76*travel));
            }
            case 2 -> {target=GroundCrew.at(v,0,h*.43,-d*.62);eye=GroundCrew.at(v,w*.37+pan*2.6,1.25+t*.35,-d*1.24-2);}
            default -> eye=GroundCrew.at(v,-w-6,h+5+2*t,-d-5);
        }
        boolean armor=!Vehicles.kind(v).matches("AIRPLANE|AIRSHIP|HELICOPTER|BOAT");
        if(armor){
            if(cut==0){eye=GroundCrew.at(v,-w*1.55+pan*.65,.48,d*1.55+2);target=GroundCrew.at(v,0,h*.56,.1);}
            if(cut==1){
                double offset=Math.max(2.25,d*.52);
                eye=GroundCrew.at(v,w+offset,1.4+Math.min(h,4.3),d*(.81-1.44*t));
                target=GroundCrew.at(v,0,Math.min(2,h*.53),d*.12);
            }
            if(cut==2){eye=GroundCrew.at(v,w+2.4,.33,-d-1.5-1.8*t);target=GroundCrew.at(v,0,h*.43,-d*.45);}
        }
        if(browsing&&(w>=12||d>=15||spec.height()>=12)){
            double rise=spec.height();
            double scale=Math.max(w,Math.max(d,rise));
            target=GroundCrew.at(v,0,rise*.41,d*(cut==0?.25:cut==1?.07:-.21));
            eye=switch(cut){
                case 0 -> GroundCrew.at(v,scale*(-.64+.46*t),rise*.27,d+scale*1.32);
                case 1 -> GroundCrew.at(v,w+scale*.91,rise*.58,d*(.86-1.38*t));
                default -> GroundCrew.at(v,scale*(.48+.44*t),rise*.64,-d-scale*1.14);
            };
        }
        if(page==1){
            var cart=Scene.exhibit(v);
            // One uninterrupted slow truck along the cradle, including long
            // pauses on equipment. Keep both axles and the pylon in frame.
            double move=.5-.5*Math.cos(time*Math.PI/560);
            target=cart.add(new Vec3(0,.96+.21*move,.27-.46*move).yRot((float)Math.toRadians(-v.getYRot())));
            eye=cart.add(new Vec3(-4.12+.34*move,1.21+.32*move,1.38-move*2.32).yRot((float)Math.toRadians(-v.getYRot())));
            cut=0;
        }else if((page==7||page>=10&&page<=13)&&Vehicles.kind(v).equals("AIRPLANE")){
            if(cut==0){
                eye=GroundCrew.at(v,w*pan*.39,.83+.09*t,d+Math.max(4.8,w*.79));
                target=GroundCrew.at(v,0,h*.46,d*.34);
            }else{
                // Two reciprocal over-wing tracks for the dispatch menu.
                // Start close on the nearest stabiliser, then look down the wing.
                double sign=cut==1?1:-1;
                eye=GroundCrew.at(v,sign*w*(.92-.47*t),Math.max(3.3,Math.min(h*1.27,7.35))-.93*t,-d-.96-2.5*t);
                target=GroundCrew.at(v,sign*w*.1,h*(.49-.11*t),d*(.33-.53*t));
            }
        }else if(page==3){
            switch(cut){
                case 0 -> eye=GroundCrew.at(v,w+3+t*1.5,1.15,d*.95);
                case 1 -> eye=GroundCrew.at(v,-w-4,1.7,-d*1.35+t*2);
                case 2 -> {target=GroundCrew.at(v,0,h*.52,d*.54);eye=GroundCrew.at(v,Math.max(3.3,w*.47),h*.55,d*(.98-.26*t));}
                default -> eye=GroundCrew.at(v,w*.75,h+5,-d*.86+t*3);
            }
        }
        if(browsing){
            // The stage clock never restarts on a cursor change. Retarget the
            // existing rail from the last visible point, including rapid scroll.
            if(fromWorkshop&&previous==143){
                travel=0;length=32;fromEye=followEye;fromTarget=followTarget;visible=v;
            }else if(tracked==null&&followEye!=null&&previous==90){
                travel=0;length=16;fromEye=followEye;fromTarget=followTarget;visible=v;
            }else if(followCut!=cut||tracked==null||!tracked.position().equals(v.position())){
                if(tracked!=null&&!tracked.position().equals(v.position()))previous=-1;
                length=0;visible=v;
            }else if(tracked!=v){
                double gap=followEye.distanceTo(eye);
                length=gap<.28?0:Mth.clamp((int)Math.round(4+Math.sqrt(gap)*3.25),6,19);
                travel=0;fromEye=followEye;fromTarget=followTarget;
            }
            if(fromWorkshop&&previous!=143&&(travel>=length||tracked!=v||followCut!=cut))fromWorkshop=false;
            tracked=v;
            if(travel<length){
                double u=++travel/(double)length;
                double blend=u*u*u*(10+u*(6*u-15));
                eye=fromEye.lerp(eye,blend);
                target=fromTarget.lerp(target,blend);
            }
            followTarget=target;followCut=cut;
        }
        Vec3 pos=clip(target,eye);
        if(pos.distanceToSqr(target)<2)pos=clip(target,GroundCrew.at(v,-w-3,h*.88,2));
        if(browsing){
            var bounds=VehicleGeometry.bounds(v,v.position()).inflate(.38);
            if(travel>=length&&bounds.contains(pos)){
                // A wall may have shortened the side shot past the hull. Check
                // the opposite aisle and both doors before accepting a cut.
                for(Vec3 test:new Vec3[]{GroundCrew.at(v,-w-3,h*.57,0),
                        GroundCrew.at(v,0,h*.45,d+4),GroundCrew.at(v,0,h*.55,-d-4),
                        GroundCrew.at(v,w+3,h*.57,0),GroundCrew.at(v,0,spec.height()+3,0)}){
                    Vec3 safe=clip(target,test);
                    if(!bounds.contains(safe)){pos=safe;break;}
                }
            }
            followEye=pos;
        }
        aim(target,pos,page*10+cut);
    }
    /** Called after the carrier tick. Both ends of the dolly use the same clock
     * as the rendered vehicle, including when the upstream lerp target changes. */
    void taxi(Entity v,int time){
        var spec=VehicleGeometry.profile(v);
        double w=spec.halfWidth(),h=Math.min(6,spec.height()),d=spec.halfLength();
        Vec3 center=TowMotion.center(v);
        if(ramp==null)ramp=center;
        double advance=center.distanceTo(ramp);
        double flank=Math.min(w+3.7,12.2);
        boolean water=Vehicles.kind(v).equals("BOAT");
        Vec3 eye,target;
        int cut;
        if(advance<4.5){
            double u=Mth.clamp((double)time/63,0,1);
            eye=GroundCrew.at(v,-w*.77-1.7+u*.84,water?1.4:.84+u*.26,-d-3.4-.65*u);
            target=GroundCrew.at(v,0,h*.43,-d*.45);
            cut=50;
        }else if(advance<18){
            // Keep the sideline camera stationary as the vehicle passes.
            eye=GroundCrew.at(v,flank,water?1.35:.86,15.5-advance);
            target=GroundCrew.at(v,0,h*.43,d*.28-advance*.047);
            cut=51;
        }else{
            double u=Math.min(1,(advance-18)/13);
            eye=GroundCrew.at(v,-flank*.61+u*2.3,Math.max(2,h*.86)+2.1*u,-d-5-u*2);
            target=GroundCrew.at(v,0,h*.35,3+u*3.25);
            cut=52;
        }
        Vec3 offset=center.subtract(v.position());
        target=target.add(offset);
        Vec3 pos=clip(target,eye.add(offset));
        if(pos.distanceToSqr(target)<2)pos=clip(target,GroundCrew.at(v,-w-3,h*.88,2).add(offset));
        aim(target,pos,cut);
    }
    void boarding(Entity v,boolean exit,int age){
        var actor=mc.player;
        Vec3 focus=actor.position().add(0,.98,0);
        var profile=VehicleGeometry.profile(v);
        if(previous<0){
            Vec3 local=focus.subtract(v.position()).yRot(v.getYRot()*Mth.DEG_TO_RAD);
            alternate=local.x<-.02;
            if(exit)alternate=local.x<-.3;
        }
        double sign=alternate?-1:1;
        double span=Math.min(3.8,profile.halfWidth()*.48);
        Vec3 shoulder=new Vec3(sign*(3.42+span),1.56+Math.min(1,age*.008),2.74-age*.012)
                .yRot(-v.getYRot()*Mth.DEG_TO_RAD);
        Vec3 desired=focus.add(shoulder);
        if(followEye==null){followEye=desired;followTarget=focus;}
        followEye=followEye.lerp(desired,.23);
        followTarget=followTarget.lerp(focus,.32);
        Vec3 position=clip(followTarget,followEye);
        if(position.distanceToSqr(followTarget)<2.25)position=clip(followTarget,focus.add(0,3.1,-2.4));
        aim(followTarget,position,101);
    }
    void flightLinePortrait(Entity v,Vec3 feet,int frame){
        double t=Math.min(1,frame/124.);
        var shape=VehicleGeometry.profile(v);
        double sign=GroundCrew.at(v,1,0,0).subtract(v.position()).dot(feet.subtract(v.position()))<0?-1:1;
        double d=shape.halfLength(),w=shape.halfWidth();
        Vec3 eye=GroundCrew.at(v,sign*(Math.max(3.9,w*.73)+t*1.22),1.47+.54*t,d+Math.max(5.1,.72*d)+.36*t);
        Vec3 target=feet.add(0,1.25,0).lerp(GroundCrew.at(v,0,Math.min(shape.height()*.46,3.12),d*.41),.53+.15*t);
        aim(target,clip(target,eye),112);
    }
    double workLens=45;
    void assembly(Entity v,float progress,int completed,int duration,AssemblyTransport floor){
        var p=VehicleGeometry.profile(v);
        double d=Math.max(.8,p.halfLength()),w=Math.max(.6,p.halfWidth()),h=Math.max(1,p.height());
        double height=Math.min(h*.43,d*.33+.48);
        Vec3 target,eye;
        int shot;
        workLens=45;
        var delivery=floor==null?null:floor.active(progress);
        if(completed<0&&delivery!=null&&delivery.jack){
            double side=delivery.section==3?-1:1;
            double u=Mth.clamp(delivery.local(progress),0.,1.);
            boolean air=Vehicles.kind(v).equals("AIRPLANE")||Vehicles.kind(v).equals("HELICOPTER");
            double axle=air?Math.min(2.1,w*.24):w;
            double reach=Mth.smoothstep(Mth.clamp((u-.08)/.42,0.,1.));
            // Look back along the hub line. The operator and the service cart
            // stay behind the spindle, not between the wheel and the lens.
            target=GroundCrew.at(v,side*(axle+.52*(1-reach)),Math.max(.4,Math.min(.98,h*.23)),d*(air?-.12:.48));
            eye=GroundCrew.at(v,side*(axle+2.92-.97*u),1.58-.78*u,d*(air?.41:1.02)+2.47-.86*u);
            workLens=43;shot=166+delivery.section;
        }else if(completed<0&&progress<.832){
            // Share the dispatch clock with the floor. The opening take stays
            // on the same side of the lane from the push through the first fit.
            double t=Mth.clamp(progress/.226,0,1);
            if(progress<.226){
                double feed=Mth.smoothstep(Mth.clamp(progress/.103,0,1));
                double carry=Mth.smoothstep(Mth.clamp((progress-.138)/.045,0,1));
                double x=(-10.32+5.68*feed)*(1-carry);
                target=GroundCrew.at(v,x-.76*(1-carry),1.23+Math.min(h*.32,1.02)+.85*Math.sin(carry*Math.PI),0);
                eye=GroundCrew.at(v,-11.72+6.22*t,1.95+2.67*t,7.88+.52*t);
                shot=160;workLens=49;
            }else if(progress<.425){
                double u=(progress-.226)/.199;
                target=GroundCrew.at(v,0,Math.max(1.43,height),1.24-2.37*u);
                eye=GroundCrew.at(v,10.24-2.75*u,5.37+.26*u,7.52-3.22*u);
                shot=161;workLens=54;
            }else if(progress<.532){
                double u=(progress-.425)/.107;
                boolean end=new AssemblyRecipe(Vehicles.key(v),Vehicles.kind(v)).runningGear();
                double z=d*(d>3.5?.52:.24);
                double side=Vehicles.kind(v).equals("AIRPLANE")?Math.max(1.48,Math.min(w*.25,2.14)):w;
                target=GroundCrew.at(v,-side-.47,1.07,z);
                eye=GroundCrew.at(v,-side-.38+.85*u,1.51-.31*u,z+3.12+.24*u);
                if(end){
                    target=GroundCrew.at(v,-Math.max(.49,w*.42),1.04,d+.18);
                    eye=GroundCrew.at(v,-w-2.29+.43*u,1.57-.39*u,d+1.82+.33*u);
                }
                workLens=41;shot=162;
            }else{
                double u=(progress-.532)/.30;
                target=GroundCrew.at(v,-1.12+2.6*u,Math.max(1.25,height*.85),2.31);
                eye=GroundCrew.at(v,Math.min(8.1,w+4.2)-1.53*u,3.78+1.57*u,Math.min(9.45,d+4.35));
                workLens=55;shot=163;
            }
        }else if(completed<14){
            // Carry the crane rail through delivery, finishing dead astern.
            double t=completed<0?(progress-1)*duration:completed;
            double run=Math.min(86,duration*.168);
            double u=Mth.clamp((t+run)/(run+14),0,1);
            double drift=.64*u+.36*Mth.smoothstep(u);
            double side=Math.min(6.2,Math.max(2.28,w*.84));
            double pull=Math.min(11.72,d+Math.max(3.12,d*.49));
            double x=side*.96*(1-drift);
            double y=.34+Math.min(h*.76,3.12)*(1-drift)*(1-drift)+.32*(1-drift);
            target=GroundCrew.at(v,x*.18,Math.max(.47,h*(.52-.22*drift)),d*(.08-.28*drift));
            eye=GroundCrew.at(v,x,y,-pull-.72*drift);
            workLens=48-4*drift;shot=140;
        }else if(completed<65){
            // A separate floor dolly. The opening is framed between the
            // main wheels. Leave the nose wheel and engine intakes ahead.
            double u=(completed-14)/51.;
            boolean jet=Vehicles.kind(v).equals("AIRPLANE")&&d>=3.5;
            double glide=u*.7+Mth.smoothstep(u)*.3;
            if(jet){
                double x=Math.min(.53,w*.095);
                eye=GroundCrew.at(v,x*(.15+.85*glide),.244+.072*glide,-d*(1.17-.96*glide));
                target=GroundCrew.at(v,x*.55,.97+Math.min(.55,h*.12)*glide,d*.42);
                workLens=57+6*glide;
            }else{
                double side=Math.max(1.03,w*.94);
                eye=GroundCrew.at(v,-side-.65+.33*glide,.26+.12*glide,-d*(1.25-.65*glide)-.6);
                target=GroundCrew.at(v,-w*.48,Math.min(1.12,h*.45),d*.08);
                workLens=53;
            }
            shot=144;
        }else if(completed<105){
            // Low broadside. Let the sun travel along the leading edge.
            double u=(completed-65)/40.;
            double side=Math.min(13.47,Math.max(w+3.24,d*1.46+1.92));
            // The folded conveyor at lateral 10.32 must stay below the
            // sightline for the broadside, including the first dolly frame.
            double sill=Mth.smoothstep(Mth.clamp((side-8.6)/1.68,0,1));
            eye=GroundCrew.at(v,-side,.54+.76*sill+u*.23,d*(-.23+u*.58));
            target=GroundCrew.at(v,0,Math.max(.55,h*.43),d*(.04+u*.09));
            workLens=48;shot=145;
        }else if(completed<146){
            double u=(completed-105)/41.;
            // Look over the returning trolley as the two crews clear the wings.
            double elevation=Math.max(2.38,h*.64);
            target=GroundCrew.at(v,0,height*.91,d*(.16+.17*u));
            eye=GroundCrew.at(v,-w-Math.max(2.57,d*.60),elevation+.38*u,d*(.14+.67*u)+1.52);
            workLens=42;shot=141;
        }else if(completed<195){
            double u=(completed-146)/49.;
            // The wing used to fill this shot when viewed from below.
            target=GroundCrew.at(v,0,Math.min(h*.68,height+.42),d*(.36+u*.29));
            eye=GroundCrew.at(v,-Math.min(7.25,Math.max(w*.78+1.35,3.18)),
                    Math.max(2.26,h*.92+.45)-.54*u,d*(.45+u*.54)+1.41);
            workLens=36;shot=142;
        }else{
            double u=Mth.clamp((completed-195)/126.,0,1);
            double ease=1-Math.pow(1-u,1.72);
            double width=Math.max(1.45,w);
            target=GroundCrew.at(v,0,Math.max(.62,h*.448),d*(.62-.55*ease));
            double reach=Math.max(3.65,Math.max(d*.96,width*1.39));
            double side=Math.min(3.25,Math.max(1.35,w*.36));
            // No actor culling. Stay inside the clear aisle, then rise above
            // head height before passing the return stalls at z=12.
            double z=Math.min(16.24,d+reach*(.34+.84*ease));
            double rise=Mth.smoothstep(Mth.clamp((z-8.6)/4.8,0,1));
            eye=GroundCrew.at(v,-side-(4.32-side)*ease,.57+h*(.077+.124*ease)+1.87*rise,z);
            workLens=Math.max(39+5*ease,Math.toDegrees(2*Math.atan((width+.62)/(Math.max(2.8,z)*1.71))));
            shot=143;
        }
        workLens=Math.toDegrees(2*Math.atan(Math.tan(Math.toRadians(workLens*.5))*Math.max(1,1.72/aspect())));
        var placed=clip(target,eye);
        if(shot==143){followEye=placed;followTarget=target;}
        aim(target,placed,shot);
    }
    void portrait(Vec3 feet,float yaw,double t,boolean leader){
        followEye=followTarget=null;followCut=-1;tracked=visible=null;length=0;
        Vec3 target=feet.add(0,leader?1.18:1.39,0);
        Vec3 eye=target.add(new Vec3((leader?-1.44:-.54)+t*(leader?3.85:.84),.11+.05*t,
                (leader?4.68:2.61)-.23*t).yRot((float)Math.toRadians(-yaw)));
        aim(target,clip(target,eye),leader?110:111);
    }
    void plan(AABB bounds){
        Vec3 target=bounds.getCenter().add(0,-bounds.getYsize()*.19,0);
        double radius=Math.max(bounds.getXsize(),bounds.getZsize());
        Vec3 desired=target.add(radius*.80,bounds.getYsize()+radius*.57,radius*.92);
        aim(target,clip(target,desired),423);
    }
    private void aim(Vec3 target,Vec3 pos,int shot){
        Vec3 look=target.subtract(pos);
        float yaw=(float)Math.toDegrees(Math.atan2(-look.x,look.z));
        float pitch=-(float)Math.toDegrees(Math.atan2(look.y,look.horizontalDistance()));
        // A vehicle mod may restore its own camera during a tick. Reacquire the
        // dolly below, keeping its previous transform within the same shot.
        if(shot!=previous){
            dolly.moveTo(pos.x,pos.y-dolly.getEyeHeight(),pos.z,yaw,pitch);dolly.yRotO=yaw;dolly.xRotO=pitch;
        }else{
            dolly.setOldPosAndRot();dolly.setPos(pos.x,pos.y-dolly.getEyeHeight(),pos.z);
            dolly.setYRot(dolly.yRotO+Mth.wrapDegrees(yaw-dolly.yRotO));dolly.setXRot(pitch);
        }
        dolly.yHeadRotO=dolly.yBodyRotO=dolly.yRotO;
        dolly.yHeadRot=dolly.yBodyRot=dolly.getYRot();
        previous=shot;
        mc.options.hideGui=true;
        if(mc.getCameraEntity()!=dolly){
            mc.options.setCameraType(CameraType.FIRST_PERSON);mc.setCameraEntity(dolly);
        }
    }
    public void restore(){
        if(previous<0)return;
        if(mc.getCameraEntity()==dolly)mc.setCameraEntity(original!=null&&original.level()==mc.level?original:mc.player);
        mc.options.setCameraType(before);mc.options.hideGui=hidden;previous=-1;
    }
}
