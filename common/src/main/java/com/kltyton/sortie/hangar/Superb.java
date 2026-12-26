package com.kltyton.sortie.hangar;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.item.container.ContainerBlockItem;
import com.google.gson.JsonObject;
import net.minecraft.world.entity.Entity;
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
        v.setZRot(0);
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
    static long energy(Entity v){return vehicle(v).getEnergy();}
    static long capacity(Entity v){return (vehicle(v).hasEnergyStorage()?vehicle(v).getMaxEnergy():0);}

    static void drive(Entity v,boolean forward,boolean left,boolean right,boolean up,boolean down){
        var s=vehicle(v);
        s.setForwardInputDown(forward);s.setBackInputDown(false);
        s.setLeftInputDown(left);s.setRightInputDown(right);s.setUpInputDown(up);s.setDownInputDown(down);
    }
}
