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
import org.ywzj.vehicle.vehicle.part.WeaponUnit;

// This class is resolved only when ywzj_vehicle is present. An entity type alone
// is insufficient: all custom models of one family can share a single type.
final class Limitless {
    static float bank(Entity v,float t){return ((AbstractVehicle)v).getViewZRot(t);}
    static void gear(Entity e,boolean up){
        if(e instanceof FixedWingVehicle plane&&plane.landingGear!=null&&plane.isLandingGearUp()!=up)
            plane.landingGear.setOn(up);
    }
    static void level(Entity e){
        var v=(AbstractVehicle)e;
        v.xRotO=0;
        v.setZRot(0);
        v.zRotO=0;
    }
    static void settle(Entity e){
        // AbstractVehicle shadows Entity's previous rotation fields. Parked
        // models never tick, so rotYXZ(partialTick) would rewind every frame.
        var v=(AbstractVehicle)e;
        v.setZRot(0);
        v.yRotO=v.getYRot();
        v.xRotO=v.getXRot();
        v.zRotO=0;
    }
    static boolean driver(Entity e,Entity p){return ((AbstractVehicle)e).getDriver()==p;}
    static void trim(Entity e){
        var v=(AbstractVehicle)e;
        v.setZRot(net.minecraft.util.Mth.approachDegrees(v.getZRot(),0,1.65f));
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
    static int fire(Entity e,WingPilot pilot,Vec3 point){
        var v=(AbstractVehicle)e;
        int status=0;
        for(var part:v.getPartUnits())if(part instanceof WeaponUnit gun&&!gun.indexedWeapons.isEmpty()){
            gun.aim(point);
            for(int i=0;i<gun.indexedWeapons.size();i++){
                var weapon=gun.indexedWeapons.get(i);
                String id=String.valueOf(weapon.getSerializeId()).toLowerCase(java.util.Locale.ROOT);
                if(id.contains("nuke")||id.contains("nuclear")||id.contains("bomb")||id.contains("flare"))continue;
                if(!weapon.hasAmmo()){status=-1;continue;}
                if(weapon.getReloadTime()>0)continue;
                var aim=gun.aimContexts();
                if(aim.isEmpty()||aim.get(0).from==null)continue;
                if(gun.worldVec().normalize().dot(point.subtract(aim.get(0).from).normalize())<.9976)continue;
                gun.shoot(i,aim,pilot);
                return (int)Math.min(1200,Math.max(2,(weapon.getShootInterval()+49)/50));
            }
        }
        return status;
    }
    static void drive(Entity e,boolean f,boolean l,boolean r,boolean u,boolean d){
        var v=(AbstractVehicle)e;
        var c=v.controlUnit;
        c.forward=f;c.backward=false;c.left=l;c.right=r;c.up=u;c.down=d;
        if(f&&!v.isEngineOn())v.toggleEngine(true);
    }
    static ItemStack printed(ItemStack recipe){
        if(recipe.getItem() instanceof VehicleSpawnItem item){
            String key=Platform.payload(recipe).getString(ICustomVehicle.TAG_VEHICLE_ID);
            if(known(key)){
                var spawn=item.createInstance(ResourceLocation.tryParse(key));
                AssemblyRecipes.applyRecipe(spawn,recipe);
                return spawn;
            }
        }
        return recipe.copy();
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
    static boolean known(String name){
        var id=ResourceLocation.tryParse(name);
        return id!=null&&YwzjVehicleAPI.getVehicleDataManager().getVehicleData(id).isPresent();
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
