package com.kltyton.sortie.hangar;

import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.superbwarfareboarding.boarding.BoardingClips;
import com.kltyton.interactiveanimation.api.InteractiveScenes;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.scene.playback.SceneCollision;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import org.ywzj.vehicle.util.VectorUtil;
import org.ywzj.vehicle.vehicle.part.DoorUnit;

/** Delay the accepted upstream interaction, never fabricate a passenger.
 * The part unit supplies the seat and exit point for each installed content pack. */
public final class LimitlessBoarding {
    private static final String FILE="superbwarfare_boarding:animations/";
    private static final Map<UUID,Run> runs=new HashMap<>();
    private LimitlessBoarding(){}
    public static boolean pending(Entity v,Entity rider){
        var run=runs.get(v.getUUID());
        return run!=null&&run.rider==rider&&!run.exit&&run.live();
    }
    public static boolean board(ServerPlayer rider,Entity vehicle,BooleanSupplier mount){
        var v=(AbstractVehicle)vehicle;
        if(Departure.protectedSeat(v,rider,true))return false;
        Run previous=runs.get(v.getUUID());
        if(previous!=null){
            if(previous.rider!=rider||previous.exit)return false;
            if(previous.elapsed()>=8)previous.skip();
            return true;
        }
        if(!stable(v,rider)||rider.isPassenger()||v.uav)return mount.getAsBoolean();
        if(runs.values().stream().anyMatch(run->run.rider==rider))return false;
        Run run=plan(v,rider,mount);
        if(run==null)return mount.getAsBoolean();
        return start(run)||run.commit();
    }
    public static boolean intercept(Entity vehicle,Entity entity,boolean mounting){
        if(!(vehicle instanceof AbstractVehicle v)||!(entity instanceof ServerPlayer p))return false;
        Run previous=runs.get(v.getUUID());
        if(previous!=null){
            if(previous.nativeCall&&previous.rider==p)return false;
            if(mounting)return true;
            if(previous.rider!=p||!previous.exit||!stable(v,p))return false;
            return !previous.released;
        }
        if(mounting||!stable(v,p)||p.getVehicle()!=v||Departure.towing(v)||!p.isShiftKeyDown())return false;
        Run run=plan(v,p,null);
        return run!=null&&start(run);
    }
    private static boolean stable(AbstractVehicle v,ServerPlayer p){
        return p.isAlive()&&!p.isSpectator()&&!p.isRemoved()&&v.isAlive()&&!v.isDestroyed()
                &&p.level()==v.level()&&p.serverLevel().getServer().isSameThread()
                &&v.getDeltaMovement().lengthSqr()<.045*.045;
    }
    private static boolean start(Run run){
        runs.put(run.v.getUUID(),run);
        run.play(run.strides>0);
        if(!run.live()){
            runs.remove(run.v.getUUID(),run);run.closeDoor();return false;
        }
        RampService.begin(run.rider,run.v,run.entry,run.course==null?run.seat.y-run.entry.y:run.course.height(run.origin,run.entry),run.approachTicks,run.length,run.exit);
        return true;
    }
    public static void tick(MinecraftServer server){
        runs.values().removeIf(run->{
            if(run.v.getServer()!=server)return false;
            if(run.live()&&run.elapsed()<260&&run.v.isAlive()&&run.rider.isAlive())return false;
            if(run.live())run.scene.cancel();
            run.closeDoor();
            return true;
        });
    }
    public static void shutdown(MinecraftServer server){
        runs.values().removeIf(run->{
            if(run.v.getServer()!=server)return false;
            if(run.live())run.scene.cancel();
            run.closeDoor();return true;
        });
    }
    private static Run plan(AbstractVehicle v,ServerPlayer rider,BooleanSupplier mount){
        boolean exit=mount==null;
        var unit=exit?v.getOwnOperatorUnit(rider):v.seats.stream().filter(s->s.passengerId==-1)
                .findFirst().map(s->s.partUnit).orElse(null);
        if(unit==null)return null;
        if(!exit){
            Vec3 eye=rider.getEyePosition();
            if(VectorUtil.hitPartUnit(v,eye,eye.add(rider.getLookAngle().scale(4))) instanceof DoorUnit hit
                    &&hit.getSeatUnitOfDoor()!=null){
                if(v.seats.stream().anyMatch(s->s.partUnit==hit.getSeatUnitOfDoor()&&s.passengerId!=-1))return null;
                unit=hit.getSeatUnitOfDoor();
            }
        }
        Vec3 seat=unit.worldSeatPosition();
        if("ywzj_vehicle:j10c".equals(Vehicles.key(v))){
            seat=new Vec3(seat.x,v.getY()+1.73,seat.z);
        }
        DoorUnit door=null;
        for(var part:v.getPartUnits())if(part instanceof DoorUnit d&&d.getSeatUnitOfDoor()==unit){door=d;break;}
        if(door==null)door=v.getNearestDoorUnit(rider);
        Vec3 origin=v.position();
        if(!Double.isFinite(seat.lengthSqr())||seat.distanceToSqr(origin)>64*64)return null;
        Vec3 right=new Vec3(1,0,0).yRot(-v.getYRot()*Mth.DEG_TO_RAD);
        Vec3 forward=new Vec3(-right.z,0,right.x);
        String kind=Vehicles.kind(v);
        boolean plane=kind.equals("AIRPLANE"),air=plane||kind.equals("HELICOPTER");
        double side=rider.position().subtract(origin).dot(right)>=0?1:-1;
        double width=VehicleGeometry.profile(v).halfWidth();
        Vec3 candidate=unit.worldDismountPosition();
        if(candidate==null&&door!=null)candidate=door.worldPosition(door.getPivotOffset());
        if(candidate==null||candidate.distanceToSqr(origin)>36*36||candidate.subtract(origin).horizontalDistance()<.7)
            candidate=origin.add(forward.scale(seat.subtract(origin).dot(forward)))
                    .add(right.scale(side*(air?Math.min(width+.4,1.72):width+.56)));
        var course=AccessCourse.find(Vehicles.key(v));
        if(course!=null){
            seat=course.seatAnchor(origin,seat);
            candidate=course.foot(origin,seat,right,forward,side);
        }
        Vec3 entry=null;
        for(int i=0;i<=8;i++){
            Vec3 pt=new Vec3(candidate.x,origin.y+1-i*.25,candidate.z);
            AABB box=new AABB(pt.x-.29,pt.y+.01,pt.z-.29,pt.x+.29,pt.y+1.8,pt.z+.29);
            if(!v.level().getBlockCollisions(rider,box).iterator().hasNext()
                    &&v.level().getBlockCollisions(rider,box.move(0,-.18,0)).iterator().hasNext()){
                entry=pt;break;
            }
        }
        if(entry==null||!exit&&rider.position().distanceToSqr(entry)>32*32)return null;
        String clip=plane?"cockpit":air||kind.equals("TANK")?"hatch":kind.equals("BOAT")?"deck":"cab";
        if(course!=null)clip=course.clip();
        int length=switch(clip){case "mi28_door"->64;case "t90_hatch"->76;case "step"->24;case "cockpit"->72;case "hatch"->exit?56:48;case "deck"->28;default->30;};
        Vec3 start=rider.position();
        Vec3 corner=start;
        if(!exit&&!SceneCollision.canApproach(rider,start,entry)){
            double best=Double.POSITIVE_INFINITY;
            for(double dist:new double[]{1.8,3.2,5.2,9.6})for(Vec3 axis:new Vec3[]{right,forward})
                for(int sign:new int[]{1,-1}){
                    Vec3 via=start.add(axis.scale(dist*sign));
                    double cost=dist+via.distanceTo(entry);
                    if(cost>=best||!SceneCollision.canApproach(rider,start,via)||!SceneCollision.canApproach(rider,via,entry))continue;
                    best=cost;corner=via;
                }
            if(!Double.isFinite(best))return null;
        }
        return new Run(v,rider,mount,seat,entry,door,clip,length,corner);
    }

    private static final class Run {
        final AbstractVehicle v;
        final ServerPlayer rider;
        final BooleanSupplier nativeMount;
        final boolean exit;
        final DoorUnit door;
        final AccessCourse course;
        final boolean originallyOpen;
        final String clip;
        final Vec3 seat,entry,origin,initial,corner;
        final int length,strides,approachTicks;
        final boolean running;
        final long start;
        long segment;
        SceneHandle scene;
        boolean released,nativeCall,committed,success,walking;
        Run(AbstractVehicle v,ServerPlayer rider,BooleanSupplier mount,Vec3 seat,Vec3 entry,DoorUnit door,String clip,int length,Vec3 corner){
            this.v=v;this.rider=rider;nativeMount=mount;this.seat=seat;this.entry=entry;this.door=door;
            course=AccessCourse.find(Vehicles.key(v));
            this.clip=clip;this.length=length;exit=mount==null;
            originallyOpen=door!=null&&door.isOn();
            start=v.level().getGameTime();origin=v.position();initial=rider.position();
            this.corner=corner;
            double distance=initial.distanceTo(corner)+corner.distanceTo(entry);
            running=distance>3.2;
            strides=exit||distance<.38?0:Mth.clamp((int)Math.round(distance/(running?2.65:1.80)),running?2:1,12);
            approachTicks=strides*(running?10:12);
        }
        int elapsed(){return (int)(v.level().getGameTime()-start);}
        boolean live(){return scene!=null&&(scene.state()==SceneHandle.State.PLAYING||scene.state()==SceneHandle.State.APPROACHING);}
        void closeDoor(){if(door!=null&&v.isAlive()&&(!originallyOpen||committed||released))door.setOn(false);}
        boolean valid(){
            if(!stable(v,rider)||origin.distanceToSqr(v.position())>.09)return false;
            if(committed)return true;
            if(exit&&!released)return rider.getVehicle()==v;
            if(rider.isPassenger())return false;
            Vec3 d=frame().position().subtract(rider.position());
            return !v.level().getBlockCollisions(rider,rider.getBoundingBox().deflate(.04).move(d)).iterator().hasNext();
        }
        private static double ease(double u){u=Mth.clamp(u,0,1);return u*u*(3-2*u);}
        SceneSubject.Frame frame(){
            double ticks=v.level().getGameTime()-segment;
            double t=Mth.clamp(ticks/(walking?approachTicks:length),0,1);
            Vec3 pos,dir;
            if(walking){
                double ramp=Math.min(.17,3./approachTicks);
                double s=t<ramp?t*t/(2*ramp):t>1-ramp?1-ramp-(1-t)*(1-t)/(2*ramp):t-ramp/2;
                double a=initial.distanceTo(corner),b=corner.distanceTo(entry),dist=(a+b)*s/(1-ramp);
                pos=dist<a?initial.lerp(corner,dist/a):corner.lerp(entry,(dist-a)/Math.max(.0001,b));
                dir=corner.subtract(initial).normalize().lerp(entry.subtract(corner).normalize(),a<.01?1:ease((dist-a+.68)/1.36));
            }else{
                if(course!=null){
                    Vec3 right=new Vec3(1,0,0).yRot(-v.getYRot()*Mth.DEG_TO_RAD);
                    Vec3 foot=!exit&&strides==0?initial:entry;
                    pos=course.point(origin,seat,foot,right,exit,t);
                    float inward=v.getYRot()+(foot.subtract(origin).dot(right)>0?90:-90);
                    boolean high=clip.equals("cockpit")||clip.equals("t90_hatch");
                    double face=exit?1-ease((t-.16)/(high?.19:.26)):ease((t-(high?.64:.35))/(high?.16:.34));
                    float yaw=Mth.rotLerp((float)face,inward,v.getYRot());
                    if(exit&&!high)yaw=Mth.rotLerp((float)ease((t-.55)/.36),yaw,inward+150);
                    return new SceneSubject.Frame(pos,yaw);
                }
                double f=exit?1-ease((t-.16)/.79):ease(t/.89);
                Vec3 from=!exit&&strides==0?initial:entry;
                double up=clip.equals("cockpit")||clip.equals("hatch")?.74:.36;
                Vec3 ledge=from.lerp(seat,.23).add(0,Math.max(0,seat.y-from.y)*.77+.09,0);
                pos=f<up?from.lerp(ledge,f/up):ledge.lerp(seat,(f-up)/(1-up));
                dir=seat.subtract(entry);
                if(exit&&t>.85)dir=dir.scale(-1);
            }
            float yaw=(float)Math.toDegrees(Math.atan2(-dir.x,dir.z));
            if(!walking)yaw=Mth.rotLerp((float)ease(((exit?1-t:t)-.67)/.25),yaw,v.getYRot());
            return new SceneSubject.Frame(pos,yaw);
        }
        void play(boolean walk){
            segment=v.level().getGameTime();walking=walk;
            if(!walk&&door!=null)door.setOn(true);
            var subject=new SceneSubject(v.level(),this::frame,this::valid,v,0,false,()->{},()->{});
            var bindings=Bindings.named(Map.of(exit?"superbwarfare_boarding_exit_rider":"superbwarfare_boarding_rider",rider));
            String file=walk?"boarding_approach":exit?"dismount":"boarding";
            String name=walk?(running?"animation.boarding.run_":"animation.boarding.walk_")+strides:"animation."+file+"."+clip;
            var options=PlaybackOptions.DEFAULT.camera(PlaybackOptions.CameraMode.VANILLA).markers(marker->{
                switch(marker.instruction()){
                    case "enter" -> {marker.playback().cancel();play(false);}
                    case "mount" -> commit();
                    case "leave_seat" -> release();
                    case "board_step","footstep","hull_step" -> v.level().playSound(null,rider.blockPosition(),
                            walking?SoundEvents.STONE_STEP:SoundEvents.METAL_STEP,SoundSource.PLAYERS,.34f,1.03f);
                    case "access_close","hatch_close" -> {if(!exit)closeDoor();}
                    default -> {}
                }
            });
            String path=FILE+file+".animation.json";
            scene=InteractiveScenes.play(subject,walk?new SceneId(path,name):BoardingClips.select(v,path,name),bindings,options);
        }
        void skip(){if(live())scene.cancel();commit();closeDoor();}
        boolean commit(){
            if(committed)return success;
            committed=true;
            if(rider.isPassenger()||!v.isAlive()||!rider.isAlive()||rider.level()!=v.level())return false;
            nativeCall=true;
            try{success=nativeMount.getAsBoolean();return success;}
            finally{nativeCall=false;closeDoor();}
        }
        void release(){
            nativeCall=true;
            try{rider.stopRiding();released=rider.getVehicle()!=v;}
            finally{nativeCall=false;}
        }
    }
}
