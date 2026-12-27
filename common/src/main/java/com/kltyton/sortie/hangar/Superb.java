package com.kltyton.sortie.hangar;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.item.container.ContainerBlockItem;
import com.google.gson.JsonObject;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.Mth;

/** Keep upstream types out of the shared verifier and the Limitless-only class path. */
final class Superb {
    private Superb() {}
    private static VehicleEntity vehicle(Entity v){return (VehicleEntity)v;}
    static boolean matches(Entity v){return v instanceof VehicleEntity;}
    static boolean isBox(ItemStack s){return s.getItem() instanceof ContainerBlockItem;}
    static ItemStack pack(Entity v){return ContainerBlockItem.createInstance(vehicle(v));}
    static boolean driver(Entity v, Entity p){return vehicle(v).getSeatIndex(p)==0;}
    static boolean safe(Entity v){
        var sb=vehicle(v);
        return !sb.getLocked()&&sb.getTowedByUUID().isEmpty()&&sb.getTowingUUIDs().isEmpty();
    }
    static boolean repair(net.minecraft.server.level.ServerPlayer p,Entity v){return Salvage.repair(p,vehicle(v));}
    static JsonObject engine(Entity v){return vehicle(v).computed().getEngineInfo();}
    static Vehicles.Armament armament(Entity v,int seat){
        var sb=vehicle(v);
        var gun=sb.getGunData(seat);
        return gun==null?null:new Vehicles.Armament(sb.getGunName(seat),sb.getAmmo(gun));
    }
    static float pitch(Entity v,float t){return Mth.lerp(t,vehicle(v).getFakePitchO(),vehicle(v).getFakePitch());}
    static float roll(Entity v,float t){return Mth.lerp(t,vehicle(v).getFakeRollO(),vehicle(v).getFakeRoll());}
    static double pivot(Entity v){return vehicle(v).getRotateOffsetHeight();}
    static void level(Entity car){
        var v=vehicle(car);
        v.setZRot(0);v.setPrevRoll(0);
        v.setFakePitch(0);v.setFakePitchO(0);v.setFakeRoll(0);v.setFakeRollO(0);
        v.setRollVelocity(0);v.setRollAngle(0);v.setPrevRollAngle(0);
        v.setPitchVelocity(0);v.setPitchAngle(0);v.setPrevPitchAngle(0);
        if(!v.level().isClientSide)v.setServerPitch(0);
    }
    static String key(Entity v){return EntityType.getKey(v.getType()).toString();}
    static String kind(Entity v){return vehicle(v).getVehicleType().name();}
    static float bank(Entity v,float t){return vehicle(v).getRoll(t);}
    static int seats(Entity v){return vehicle(v).getMaxPassengers();}
    static boolean wreck(Entity v){return vehicle(v).isWreck();}
    static float hp(Entity v){return vehicle(v).getHealth();}
    static float maxHp(Entity v){return vehicle(v).getMaxHealth();}
    static long energy(Entity v){return vehicle(v).hasEnergyStorage()?vehicle(v).getEnergy():0;}
    static long capacity(Entity v){return (vehicle(v).hasEnergyStorage()?vehicle(v).getMaxEnergy():0);}

    static int fire(Entity e,WingPilot pilot,LivingEntity target,Vec3 point){
        var v=vehicle(e);
        var gun=v.getGunData(v.getSeatIndex(pilot));
        if(gun==null)return 0;
        var origin=v.getShootPos(pilot,1f);
        var direction=point.subtract(origin).normalize();
        v.turretAutoAimFromVector(direction);
        if(!v.canShoot(pilot))return v.getAmmo(gun)<=0?-1:0;
        var barrel=v.getShootVec(pilot,1f).normalize();
        var bounds=target.getBoundingBox().move(point.subtract(target.getBoundingBox().getCenter()));
        if(barrel.dot(direction)<.9976||bounds.inflate(.12).clip(origin,origin.add(barrel.scale(origin.distanceTo(point)+2))).isEmpty())return 0;
        v.vehicleShoot(pilot,target.getUUID(),point);
        return (int)Math.ceil(1200.0/Math.max(1,v.vehicleWeaponRpm(pilot)));
    }
    static void gear(Entity e,boolean raised){
        var v=vehicle(e);
        if(v.getGearUp()!=raised)v.setGearUp(raised);
    }
    static void trim(Entity e){
        var v=vehicle(e);
        v.setZRot(Mth.approachDegrees(v.getRoll(1),0,1.65f));
        v.setRollVelocity(0);
        v.setPitchVelocity(0);
        v.setServerPitch(v.getXRot());
    }
    static void brake(Entity v){
        // SBW integrates its stored throttle even after the forward key is released.
        // POWER is the signed drive input, separate from the vehicle's energy store.
        var s=vehicle(v);
        if(s.getPower()!=0)s.setPower(0);
    }
    static void drive(Entity v,boolean forward,boolean left,boolean right,boolean up,boolean down){
        var s=vehicle(v);
        s.setForwardInputDown(forward);s.setBackInputDown(false);
        s.setLeftInputDown(left);s.setRightInputDown(right);s.setUpInputDown(up);s.setDownInputDown(down);
    }
}
