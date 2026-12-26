package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Platform;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.ywzj.vehicle.api.YwzjVehicleAPI;
import org.ywzj.vehicle.api.entity.ICustomVehicle;
import org.ywzj.vehicle.entity.vehicle.*;
import org.ywzj.vehicle.item.VehicleSpawnItem;

// This class is resolved only when ywzj_vehicle is present. An entity type alone
// is insufficient: all custom models of one family can share a single type.
final class Limitless {
    static float bank(Entity v,float t){return ((AbstractVehicle)v).getViewZRot(t);}
    static void settle(Entity e){
        // AbstractVehicle shadows Entity's previous rotation fields. Parked
        // models never tick, so rotYXZ(partialTick) would rewind every frame.
        var v=(AbstractVehicle)e;
        v.setZRot(0);
        v.yRotO=v.getYRot();
        v.xRotO=v.getXRot();
        v.zRotO=0;
    }
    static boolean matches(Entity e) { return e instanceof AbstractVehicle; }
    static String key(Entity e) { return ((AbstractVehicle)e).getVehicleId().toString(); }
    static boolean wreck(Entity e) { return ((AbstractVehicle)e).isDestroyed(); }
    static int seats(Entity e) { var v=(AbstractVehicle)e; return v.uav?0:v.passengerCapacity(); }
    static float hp(Entity e) { return ((AbstractVehicle)e).getHealth(); }
    static float maxHp(Entity e) { return ((AbstractVehicle)e).getMaxHealth(); }
    // Forge 0.6.3 persists fuel in a capability. Its synced gauge isn't populated
    // until the entity ticks, and parked previews never enter the level.
    static void recordFuel(Entity e,CompoundTag box){
        box.putFloat("StoredFuel",((AbstractVehicle)e).getEnergy());
    }
    static long energy(Entity e) { return Math.round(((AbstractVehicle)e).getEnergy()); }
    static long capacity(Entity e) { var info=((AbstractVehicle)e).energyInfo;return info==null?0:Math.round(info.energyCapacity); }
    static String kind(Entity e) {
        if(e instanceof FixedWingVehicle)return "AIRPLANE";
        if(e instanceof RotaryWingVehicle)return "HELICOPTER";
        if(e instanceof VesselVehicle)return "BOAT";
        if(e instanceof TrackedVehicle)return "TANK";
        return "WHEEL";
    }
    static void drive(Entity e,boolean f,boolean l,boolean r,boolean u,boolean d){
        var v=(AbstractVehicle)e;
        var c=v.controlUnit;
        c.forward=f;c.backward=false;c.left=l;c.right=r;c.up=u;c.down=d;
        if(f&&!v.isEngineOn())v.toggleEngine(true);
    }
    static CompoundTag fromSpawn(ItemStack item) {
        var box=new CompoundTag();
        if(item.getItem() instanceof VehicleSpawnItem){
            String name=Platform.payload(item).getString(ICustomVehicle.TAG_VEHICLE_ID);
            if(!name.isBlank()&&ResourceLocation.tryParse(name)!=null){
                box.putBoolean("Limitless",true);
                box.putString("EntityType",name);
            }
        }
        return box;
    }
    static Entity create(Level level,CompoundTag box,Vec3 spot,float yaw) {
        var id=ResourceLocation.tryParse(box.getString("EntityType"));
        if(id==null)return null;
        var data=YwzjVehicleAPI.getVehicleDataManager().getVehicleData(id).orElse(null);
        if(data==null)return null;
        var v=data.construct(level,spot,0,yaw);
        if(v==null)return null;
        if(box.contains("Entity")){
            var n=Vehicles.unpack(box);
            n.putString(ICustomVehicle.TAG_VEHICLE_ID,id.toString());
            ((Entity)v).load(n);
            if(box.contains("StoredFuel"))v.setEnergy(box.getFloat("StoredFuel"));
        }else v.initData();
        if(level.isClientSide)v.initDisplayData();
        return v;
    }
}
