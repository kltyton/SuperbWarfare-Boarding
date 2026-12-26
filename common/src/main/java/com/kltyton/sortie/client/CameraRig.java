package com.kltyton.sortie.client;

import net.minecraft.world.entity.Entity;
import com.kltyton.sortie.hangar.Vehicles;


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
        return center.add(desired.subtract(center).normalize().scale(len));
    }
    boolean owns(Entity view){return view==dolly;}
    private Vec3 followEye,followTarget;
    private int followCut=-1;
    private Entity tracked,visible;
    private Vec3 fromEye,fromTarget;
    private int travel,length;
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
            // Low on the pilot's side. Truck past the radome so the second
            // and third noses emerge from behind it in turn.
            standbyLens=air?25:32;
            double size=air?Math.max(h*.89,d*.54):Math.max(h,d*.7);
            double track=Math.max(size*1.75,w*.93);
            eye=GroundCrew.at(lead,side*(track+size*.17*u),size*(.247+.024*u),d*(1.016+.46*u));
            target=GroundCrew.at(lead,0,size*(.339+.022*u),d*(.613+.255*u));
        }else if(cut==1){
            // Pass the nearest exhaust at the right edge, then settle on the
            // next tail, with the rest of the line receding beyond it.
            var second=group.flight.get(n-2);
            var mid=VehicleGeometry.profile(second);
            double scale=Math.max(rear.height(),rear.halfLength()*.48);
            standbyLens=air?30:34;
            eye=GroundCrew.at(last,-side*scale*(2.42-1.48*u),scale*(.44+.082*u),
                    -rear.halfLength()-scale*(1.38+.40*u));
            target=GroundCrew.at(second,0,mid.height()*(.20+.09*u),mid.halfLength()*(-.56+.22*u));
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
            standbyLens=air?24:32;
            double travel=Math.max(scale*1.95,w*.69);
            eye=GroundCrew.at(lead,side*(travel+u*.44),level+scale*(-.30+1.01*u),cockpit+scale*(.22+.47*u));
            target=GroundCrew.at(lead,0,level+scale*(-.235+.78*u),cockpit+scale*(-.24+.29*u));
        }else{
            // Start close over the last wing. Track across the service aisle
            // and tilt up along the row, bringing the far pair into view.
            double span=group.span;
            double depth=group.depth;
            double height=Math.max(group.height,depth*.28);
            double track=Math.max(span*.44,rear.halfWidth()*1.65);
            standbyLens=35+4*u;
            double pull=u*u*(3-2*u);
            double distance=Math.max(depth*1.40,span*.61);
            eye=GroundCrew.at(last,-side*Mth.lerp(pull,rear.halfWidth()*.72,track),
                    Mth.lerp(pull,height*1.74,Math.max(height*3,span*.56)),
                    -Mth.lerp(pull,depth*.70,distance));
            Vec3 near=GroundCrew.at(last,side*rear.halfWidth()*.62,height*.26,-depth*.09);
            target=near.lerp(group.at(-span*.065,height*.35,-depth*.03),pull);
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
        aim(target,safe,120+cut);
    }
    public void tick(Entity v,int page,int time,Vec3 empty,float facing){
        boolean browsing=page==0||page==2&&time>=91;
        if(!browsing){followEye=followTarget=null;followCut=-1;tracked=visible=null;length=0;}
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
        if(page==2&&browsing){page=0;time-=91;}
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
            target=cart.add(0,.93,.23);
            eye=cart.add(new Vec3(-3.45-t*.84,1.08+t*.55,2.85-t*2).yRot((float)Math.toRadians(-v.getYRot())));
        }else if(page==7){
            eye=GroundCrew.at(v,-w*.38+t*w*.76,.74,d*1.38+2.8);
        }else if(page==2){
            target=GroundCrew.at(v,-1.55,1.34,d+1.65);
            if(time>=87)target=GroundCrew.at(v,0,h*.39,d*.58);
            eye=time<87?target.add(new Vec3(-.91+t*1.36,.05,3.12).yRot((float)Math.toRadians(-v.getYRot()))):GroundCrew.at(v,-1.4+t,1.35,d+6.0);
            if(time>=87)cut+=4;
        }else if(page==3){
            switch(cut){
                case 0 -> eye=GroundCrew.at(v,w+3+t*1.5,1.15,d*.95);
                case 1 -> eye=GroundCrew.at(v,-w-4,1.7,-d*1.35+t*2);
                case 2 -> {target=GroundCrew.at(v,0,h*.52,d*.54);eye=GroundCrew.at(v,Math.max(3.3,w*.47),h*.55,d*(.98-.26*t));}
                default -> eye=GroundCrew.at(v,w*.75,h+5,-d*.86+t*3);
            }
        }
        else if(page==5){
            if(ramp==null)ramp=v.position();
            double advance=v.position().distanceTo(ramp);
            double flank=Math.min(w+3.7,12.2);
            boolean water=Vehicles.kind(v).equals("BOAT");
            if(advance<4.5){
                double u=Mth.clamp((double)time/63,0,1);
                eye=GroundCrew.at(v,-w*.77-1.7+u*.84,water?1.4:.84+u*.26,-d-3.4-.65*u);
                target=GroundCrew.at(v,0,h*.43,-d*.45);
                cut=0;
            }else if(advance<18){
                // Static camera just inside the door. The vehicle passes the camera.
                eye=GroundCrew.at(v,flank,water?1.35:.86,15.5-advance);
                target=GroundCrew.at(v,0,h*.43,d*.28-advance*.047);
                cut=1;
            }else{
                double u=Math.min(1,(advance-18)/13);
                eye=GroundCrew.at(v,-flank*.61+u*2.3,Math.max(2,h*.86)+2.1*u,-d-5-u*2);
                target=GroundCrew.at(v,0,h*.35,3+u*3.25);
                cut=2;
            }
        }
        if(browsing){
            // The stage clock never restarts on a cursor change. Retarget the
            // existing rail from the last visible point, including rapid scroll.
            if(tracked==null&&followEye!=null&&previous==90){
                travel=0;length=16;fromEye=followEye;fromTarget=followTarget;visible=v;
            }else if(followCut!=cut||tracked==null||!tracked.position().equals(v.position())){
                if(tracked!=null&&!tracked.position().equals(v.position()))previous=-1;
                length=0;visible=v;
            }else if(tracked!=v){
                double gap=followEye.distanceTo(eye);
                length=gap<.28?0:Mth.clamp((int)Math.round(4+Math.sqrt(gap)*3.25),6,19);
                travel=0;fromEye=followEye;fromTarget=followTarget;
            }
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
    private void aim(Vec3 target,Vec3 pos,int shot){
        Vec3 look=target.subtract(pos);
        float yaw=(float)Math.toDegrees(Math.atan2(-look.x,look.z));
        float pitch=-(float)Math.toDegrees(Math.atan2(look.y,look.horizontalDistance()));
        if(shot!=previous||mc.getCameraEntity()!=dolly){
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
