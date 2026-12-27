package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Network;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** A short-lived driver input, never a saved order. The client can request a
 * shot, but cannot supply a position, speed, direction or another driver's car. */
public final class EntryDrive {
    private static final Map<UUID,EntryDrive> active=new HashMap<>();
    private final ServerPlayer driver;
    private final Entity ride;
    private final long take;
    private final float heading;
    private final double altitude,pace;
    private final VehicleGeometry.Profile size;
    private final boolean flying,boat,rotor;
    private int ticks,quiet;
    private double speed,climb;
    private boolean rolling;

    private EntryDrive(ServerPlayer p,Entity v,long token){
        driver=p;ride=v;take=token;
        size=VehicleGeometry.profile(v);
        heading=v.getYRot();
        String kind=Vehicles.kind(v);
        boat="BOAT".equals(kind);
        rotor="HELICOPTER".equals(kind);
        flying=(rotor||"AIRPLANE".equals(kind))&&Departure.clearance(v,1.65);
        altitude=v.getY();
        Vec3 delta=v.getDeltaMovement();
        speed=Math.max(0,delta.dot(Vec3.directionFromRotation(0,heading)));
        climb=delta.y;
        pace=flying?Mth.clamp(speed,rotor?.32:1.15,rotor?1.2:4.5):
                Mth.clamp(speed,boat?.23:.265,boat?.52:.48);
    }
    static void request(ServerPlayer p,Action a){
        UUID id=p.getUUID();
        EntryDrive current=active.get(id);
        if(a.b()!=1){
            if(current==null||current.driver!=p||a.version()!=current.take||a.a()!=current.ride.getId())return;
            if(a.b()==0){active.remove(id);current.release();}
            else if(a.b()==2)current.quiet=0;
            return;
        }
        Entity v=p.getVehicle();
        if(!Vehicles.isVehicle(v)||v.getId()!=a.a()||!allowed(p,v))return;
        if(current!=null&&current.ride==v&&current.take==a.version())return;
        if(current!=null)current.release();
        active.put(id,new EntryDrive(p,v,a.version()));
        Squadron.refresh(p);
    }
    private static boolean owns(ServerPlayer p,Entity v){
        return p.getVehicle()==v&&(Vehicles.superb(v)?Superb.driver(v,p):Limitless.driver(v,p));
    }
    private static boolean allowed(ServerPlayer p,Entity v){
        return p.isAlive()&&!p.isSpectator()&&!p.isRemoved()&&v.isAlive()&&p.level()==v.level()
                &&owns(p,v)&&!v.isPassenger()&&!Departure.towing(v)&&!Squadron.assigned(v)
                &&!v.getPersistentData().contains("SortiePending")&&!Vehicles.wreck(v)&&Vehicles.hp(v)>0
                &&(Vehicles.capacity(v)<=0||Vehicles.energy(v)>0);
    }
    public static void beforeTick(MinecraftServer server){
        if(active.isEmpty())return;
        var it=active.values().iterator();
        while(it.hasNext()){
            var control=it.next();
            if(control.driver.getServer()!=server||server.getPlayerList().getPlayer(control.driver.getUUID())!=control.driver
                    ||++control.quiet>Action.ENTRY_PULSE*3||control.ticks>=Action.ENTRY_TICKS
                    ||!allowed(control.driver,control.ride)){
                it.remove();control.release();
            }else control.drive();
        }
    }
    public static void clear(MinecraftServer server){
        active.values().removeIf(a->a.driver.getServer()==server);
    }
    static boolean forming(Entity lead){
        if(active.isEmpty())return false;
        for(var control:active.values())if(control.ride==lead)return true;
        return false;
    }
    private void release(){
        if(ride.isRemoved())return;
        if(owns(driver,ride)||!ride.isVehicle()){
            Vehicles.drive(ride,false,false,false,false,false);
            if(!flying&&Vehicles.superb(ride))Superb.brake(ride);
        }
        if(rolling)Departure.motion(ride,false);
    }
    private void drive(){
        ticks++;
        float yaw=Mth.approachDegrees(ride.getYRot(),heading,flying?1.25f:.85f);
        ride.setYRot(yaw);
        Vec3 course=Vec3.directionFromRotation(0,yaw);
        // Send one consistent server sample for the whole formation to
        // the driver only. Client prediction varies with the vehicle mod.
        if(!boat&&(ticks&1)==1){
            var n=new CompoundTag();
            n.putLong("entryPose",take);
            n.putInt("age",ticks);
            Squadron.snapshot(driver,ride,n);
            Network.reply(driver,n);
        }
        if(flying)fly(course);else roll(course);
    }
    private void roll(Vec3 course){
        var delta=ride.getDeltaMovement();
        double measured=delta.horizontalDistance();
        double approach=Math.max(measured,speed);
        double look=Mth.clamp(1.6+approach*3+approach*approach/.08,3.5,18);
        double clear=clearRoad(course,look);
        double target=Math.min(pace,Math.sqrt(Math.max(0,clear-.75)*.074));
        speed=Mth.clamp(target,Math.max(0,speed-.048),speed+.009);
        speed=Math.min(speed,Math.max(0,clear-.34));
        boolean throttle=speed>.005&&measured<speed+.012;
        Vehicles.drive(ride,throttle,false,false,false,false);
        if((speed<.005||measured>speed+.075)&&Vehicles.superb(ride))Superb.brake(ride);
        // Keep gravity, suspension and native engine acceleration. Only limit
        // excess speed and lateral slip, never drag an unpowered car forward.
        double along=Math.min(Math.max(0,delta.dot(course)),speed);
        ride.setDeltaMovement(course.x*along,delta.y,course.z*along);
        if(!rolling||ticks%15==0){Departure.motion(ride,true);rolling=true;}
    }
    private double clearRoad(Vec3 course,double distance){
        var here=ride.position();
        var across=new Vec3(course.z,0,-course.x).scale(size.halfWidth()*.68);
        int n=(int)Math.ceil(distance/.58);
        for(int i=1;i<=n;i++){
            Vec3 at=here.add(course.scale(distance*i/n));
            var edge=at.add(course.scale(size.halfLength()*.85));
            if(!free(at)||!supported(edge)||!supported(edge.add(across))||!supported(edge.subtract(across)))
                return distance*(i-1)/n;
        }
        return distance;
    }
    private boolean supported(Vec3 at){
        var level=ride.level();
        var pos=BlockPos.containing(at.add(0,-.28,0));
        if(!level.hasChunkAt(pos))return false;
        if(boat)return level.getFluidState(pos).is(FluidTags.WATER)||level.getFluidState(pos.above()).is(FluidTags.WATER);
        return level.getFluidState(pos).isEmpty()&&!level.getBlockState(pos).getCollisionShape(level,pos).isEmpty();
    }
    private boolean free(Vec3 at){
        var level=ride.level();
        var box=VehicleGeometry.runningBounds(ride,at).deflate(.02);
        if(!level.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))
                ||!level.getWorldBorder().isWithinBounds(box)||level.getBlockCollisions(ride,box).iterator().hasNext())return false;
        for(var e:level.getEntities(ride,box.inflate(3),u->u.getRootVehicle()!=ride&&u.isAlive()&&!u.isSpectator()
                &&(u instanceof LivingEntity||Vehicles.isVehicle(u)))){
            var other=Vehicles.isVehicle(e)?VehicleGeometry.bounds(e,e.position()):e.getBoundingBox();
            if(other.inflate(.44).intersects(box))return false;
        }
        return true;
    }
    private void fly(Vec3 course){
        speed=Mth.clamp(pace,Math.max(0,speed-.05),speed+.035);
        double rise=Mth.clamp((altitude-ride.getY())*.115,-.36,.52);
        // Look well ahead (up to ~65 blocks) so fast jets clear tall skyscrapers smoothly instead of stalling into walls.
        double probeStep=Math.max(3.5,speed*3.2);
        for(int i=1;i<=12;i++){
            var look=ride.position().add(course.scale(probeStep*i)).add(0,rise*i*2.5-1.5,0);
            if(!free(look)){
                double urgency=i<=4?(rotor?.75:1.45):(rotor?.55:1.05);
                rise=Math.max(rise,urgency);
                break;
            }
        }
        climb=Mth.clamp(rise,climb-.065,climb+.165);
        if(!free(ride.position().add(course.scale(speed)).add(0,climb,0))){
            speed=Math.max(.25,speed*.45);climb=free(ride.position().add(0,.65,0))?.65:0;
        }
        if(!rotor&&Departure.clearance(ride,5))Departure.gear(ride,true);
        float pitch=(float)-Math.toDegrees(Math.atan2(climb,Math.max(.75,speed)));
        ride.setXRot(Mth.approachDegrees(ride.getXRot(),pitch,2.2f));
        if(Vehicles.superb(ride))Superb.trim(ride);else Limitless.trim(ride);
        Vehicles.drive(ride,speed>.01,false,false,rotor&&climb>.04,rotor&&climb<-.04);
        ride.setDeltaMovement(course.x*speed,climb,course.z*speed);
    }
}
