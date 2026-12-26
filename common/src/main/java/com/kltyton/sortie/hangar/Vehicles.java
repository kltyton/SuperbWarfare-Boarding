package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.Sortie;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;

public final class Vehicles {
    private static final boolean LIMITLESS=Platform.present("ywzj_vehicle");
    private static boolean installed(){return LIMITLESS;}
    private static final boolean SUPERB=Platform.present("superbwarfare");
    public static boolean superb(Entity v){return v!=null&&SUPERB&&Superb.matches(v);}
    public static boolean limitless(Entity v){return v!=null&&LIMITLESS&&Limitless.matches(v);}
    public static boolean isVehicle(Entity v){
        return superb(v)||limitless(v);
    }
    public record Armament(String name,int ammo){}
    public static String key(Entity v){return superb(v)?Superb.key(v):Limitless.key(v);}
    public static String kind(Entity v){return superb(v)?Superb.kind(v):Limitless.kind(v);}
    public static float bank(Entity v,float t){return superb(v)?Superb.bank(v,t):Limitless.bank(v,t);}
    public static int seats(Entity v){return superb(v)?Superb.seats(v):Limitless.seats(v);}
    public static boolean wreck(Entity v){return superb(v)?Superb.wreck(v):Limitless.wreck(v);}
    public static float hp(Entity v){return superb(v)?Superb.hp(v):Limitless.hp(v);}
    public static float maxHp(Entity v){return superb(v)?Superb.maxHp(v):Limitless.maxHp(v);}
    public static long energy(Entity v){return superb(v)?Superb.energy(v):Limitless.energy(v);}
    public static long capacity(Entity v){return superb(v)?Superb.capacity(v):Limitless.capacity(v);}
    public static com.google.gson.JsonObject engine(Entity v){return Superb.engine(v);}
    public static Armament armament(Entity v,int seat){return Superb.armament(v,seat);}
    public static double pivot(Entity v){return superb(v)?Superb.pivot(v):0;}
    public static float pitch(Entity v,float t){return v.getViewXRot(t)+(superb(v)?Superb.pitch(v,t):0);}
    public static float roll(Entity v,float t){return bank(v,t)+(superb(v)?Superb.roll(v,t):0);}
    public static void drive(Entity v,boolean forward,boolean left,boolean right,boolean up,boolean down){
        if(superb(v))Superb.drive(v,forward,left,right,up,down);
        else if(LIMITLESS)Limitless.drive(v,forward,left,right,up,down);
    }
    public static CompoundTag box(ItemStack stack) {
        if(SUPERB&&Superb.isBox(stack))return Platform.data(stack);
        if(stack.getItem() instanceof VehicleCase)return Platform.payload(stack);
        return installed()?Limitless.fromSpawn(stack):new CompoundTag();
    }
    private static final java.util.Map<EntityType<?>,Boolean> VEHICLE_TYPES=new java.util.concurrent.ConcurrentHashMap<>();
    public static boolean accepts(ItemStack stack,Level level){
        if(stack.isEmpty()||level==null)return false;
        var tag=box(stack);
        String id=tag.getString("EntityType");
        if(id.isEmpty())return false;
        if(tag.getBoolean("Limitless"))return LIMITLESS&&Limitless.known(id);
        if(!SUPERB||!Superb.isBox(stack)||!id.startsWith("superbwarfare:"))return false;
        var type=EntityType.byString(id).orElse(null);
        // Inspect a registered type once, before ever loading item-supplied entity data.
        return type!=null&&VEHICLE_TYPES.computeIfAbsent(type,t->superb(t.create(level)));
    }
    public static ItemStack pack(Entity v){
        if(superb(v))return Superb.pack(v);
        var item=new ItemStack(Sortie.CASE.get());
        var box=new CompoundTag();
        var entity=v.saveWithoutId(new CompoundTag());
        entity.remove("Passengers");
        entity.putBoolean("Engine",false);
        box.put("Entity",entity);
        Limitless.recordFuel(v,box);
        box.putString("EntityType",key(v));
        box.putBoolean("Limitless",true);
        Platform.writePayload(item,box);
        return item;
    }
    // Creative copies can carry the same root UUID in two different inventory
    // slots. Spawn from a private copy and keep the UUID allocated by EntityType.
    // Owner, locks, inventory and other nested identities belong to the vehicle.
    static CompoundTag unpack(CompoundTag box){
        var n=box.getCompound("Entity").copy();
        n.remove("Passengers");
        n.remove("UUID");
        return n;
    }
    public static void park(Entity v,Vec3 spot,float yaw){
        v.moveTo(spot.x,spot.y,spot.z,yaw,0);
        v.setYRot(yaw);v.setXRot(0);
        v.setOldPosAndRot();
        if(installed()&&Limitless.matches(v))Limitless.settle(v);
    }
    public static Entity create(Level level, CompoundTag box, BlockPos center, Berth berth) {
        if (berth == null || !box.contains("EntityType")) return null;
        try {
            Vec3 spot=berth.at(center);
            Entity v;
            if(box.getBoolean("Limitless")){
                if(!installed())return null;
                v=Limitless.create(level,box,spot,berth.facing.toYRot());
                if(v==null)return null;
            }else{
                EntityType<?> type=EntityType.byString(box.getString("EntityType")).orElse(null);
                if(!SUPERB||type==null||!superb(v=type.create(level)))return null;
                if(box.contains("Entity"))v.load(unpack(box));
            }
            park(v,spot,berth.facing.toYRot());
            v.setDeltaMovement(Vec3.ZERO);
            return v;
        } catch (RuntimeException ex) {
            LoggerFactory.getLogger("sortie").warn("Invalid vehicle {}", box.getString("EntityType"), ex);
            return null;
        }
    }
    public static boolean safe(Entity v) {
        if(!isVehicle(v)||!v.isAlive()||Departure.towing(v)||Squadron.assigned(v)||v.getPersistentData().contains("SortiePending")||v.isPassenger()||v.isVehicle()||wreck(v)||hp(v)<=0)return false;
        if(superb(v))return Superb.safe(v);
        return seats(v)>0;
    }
    public static CompoundTag display(CompoundTag box) {
        CompoundTag n = box.copy();
        CompoundTag e = n.getCompound("Entity");
        for (String key : new String[]{"Items","Inventory","PartUnits","ForgeCaps","ForgeData","NeoForgeData","Passengers","Pos","Motion","UUID","Owner","LastDriver"}) e.remove(key);
        return n;
    }
}
