package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Network;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/** A short, server-owned tow. Only the first vehicle has a driver.
 * Each route is self-contained so an empty vehicle can finish after the lead leaves. */
public final class Departure {
    private static final String TOW="SortieTow";
    private static final Map<UUID,Entity> ACTIVE=new LinkedHashMap<>();
    // Only assist the initial climb after leaving a hangar. Once clear of the
    // runway, hand the switch back to the pilot for the rest of this flight.
    private static final Map<Entity,UUID> CLIMB=new WeakHashMap<>();
    private Departure(){}

    static boolean using(Hangar h){
        for(Entity v:ACTIVE.values())if(!v.isRemoved()&&v.level()==h.getLevel()
                &&v.getPersistentData().getCompound(TOW).getLong("home")==h.getBlockPos().asLong())return true;
        return false;
    }
    static boolean towing(Entity v){return v.getPersistentData().contains(TOW);}
    public static boolean protectedSeat(Entity v,Entity rider,boolean mounting){
        if(!mounting||!Vehicles.isVehicle(v))return false;
        var data=v.getPersistentData();
        if(data.contains("SortiePending"))return !data.hasUUID("SortieBoarder")
                ||!data.getUUID("SortieBoarder").equals(rider.getUUID());
        return towing(v)||Squadron.reserved(v,rider);
    }
    public static void track(Entity v){
        if(v.level().isClientSide)return;
        Squadron.track(v);
        if(towing(v))ACTIVE.put(v.getUUID(),v);
    }
    static void start(Entity v,BlockPos home,Berth bay,int order,UUID driver){
        CompoundTag n=bay.write();
        n.putLong("home",home.asLong());
        n.putLong("start",v.level().getGameTime()+20L+35L*order);
        if(driver!=null)n.putUUID("driver",driver);
        v.getPersistentData().put(TOW,n);
        track(v);
    }
    static boolean driving(Entity v,Entity player){
        return player!=null&&player.getVehicle()==v&&(Vehicles.superb(v)
                ?Superb.driver(v,player):v.getFirstPassenger()==player);
    }
    static void skip(ServerPlayer p){
        var v=p.getVehicle();
        if(v==null||!towing(v)||!driving(v,p))return;
        var n=v.getPersistentData().getCompound(TOW);
        if(n.hasUUID("driver")&&p.getUUID().equals(n.getUUID("driver")))release(v,p);
    }
    private static void hold(Entity v){
        Vehicles.drive(v,false,false,false,false,false);
        v.setDeltaMovement(0,v.getDeltaMovement().y,0);
    }
    static void motion(Entity v,boolean active){
        if(!(v.level() instanceof net.minecraft.server.level.ServerLevel level))return;
        var packet=new CompoundTag();
        packet.putUUID("rolling",v.getUUID());
        packet.putInt("id",v.getId());
        packet.putBoolean("tow",active);
        packet.putBoolean("taxi",active&&towing(v));
        for(var player:level.players())if(player.distanceToSqr(v)<128*128)Network.reply(player,packet);
    }
    private static void release(Entity v,ServerPlayer p){
        motion(v,false);
        hold(v);
        v.getPersistentData().remove(TOW);
        ACTIVE.remove(v.getUUID(),v);
        if(p!=null){
            if(driving(v,p)&&"AIRPLANE".equals(Vehicles.kind(v)))CLIMB.put(v,p.getUUID());
            var reply=new CompoundTag();
            reply.putBoolean("depart",false);
            Network.reply(p,reply);
        }
    }
    public static void levelTow(Entity car){
        if(!"AIRPLANE".equals(Vehicles.kind(car)))return;
        car.setXRot(0);car.xRotO=0;
        if(Vehicles.superb(car))Superb.level(car);
        else Limitless.level(car);
    }
    static void gear(Entity v,boolean up){
        if(Vehicles.superb(v))Superb.gear(v,up);
        else Limitless.gear(v,up);
    }
    static boolean clearance(Entity v,double depth){
        return !v.onGround()&&!v.isInWater()&&v.getY()-depth>v.level().getMinBuildHeight()
                &&v.level().noCollision(v,v.getBoundingBox().deflate(.02).expandTowards(0,-depth,0));
    }
    private static boolean climb(MinecraftServer server,Entity jet,UUID pilot){
        if(jet.isRemoved()||jet.level().getServer()!=server||towing(jet)
                ||!driving(jet,server.getPlayerList().getPlayer(pilot)))return true;
        if(jet.getDeltaMovement().horizontalDistanceSqr()<.0625||!clearance(jet,6))return false;
        gear(jet,true);
        return true;
    }

    private static boolean advance(Entity v,CompoundTag n,long now){
        long[] route=n.getLongArray("route");
        int node=n.getInt("node");
        if(node<0||node>=route.length)return true;
        Vec3 goal=Vec3.atBottomCenterOf(BlockPos.of(n.getLong("home")).offset(BlockPos.of(route[node])));
        Vec3 delta=goal.subtract(v.position()).multiply(1,0,1);
        double distance=delta.length();
        if(distance<.045){
            n.putInt("node",node+1);
            n.remove("blocked");
            return node+1==route.length;
        }
        float desired=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        float turn=Mth.wrapDegrees(desired-v.getYRot());
        float yaw=v.getYRot();
        v.setYRot(yaw+Mth.clamp(turn,-2.5f,2.5f));
        double target=Math.min(.205,Math.sqrt(.018*distance))*Mth.clamp(1-Math.abs(turn)/18,0,1);
        double speed=Math.min(target,n.getDouble("speed")+.005);
        Vec3 step=delta.scale(Math.min(speed,distance)/distance);
        var area=VehicleGeometry.runningBounds(v,v.position().add(step));
        var world=v.level();
        if(!world.hasChunksAt(BlockPos.containing(area.minX,area.minY,area.minZ),
                BlockPos.containing(area.maxX,area.maxY,area.maxZ))||!world.noCollision(v,area)
                ||!world.getEntities(v,area,Vehicles::isVehicle).isEmpty()){
            v.setYRot(yaw);
            n.putDouble("speed",0);
            if(!n.contains("blocked"))n.putLong("blocked",now);
            // Release an abandoned or obstructed tow at rest, never warp through a blockage.
            return now-n.getLong("blocked")>=200;
        }
        n.remove("blocked");
        n.putDouble("speed",speed);
        if(speed>0){
            v.move(MoverType.SELF,step);
        }
        return false;
    }
    public static void tick(MinecraftServer server){
        Squadron.tick(server);
        if(!CLIMB.isEmpty())CLIMB.entrySet().removeIf(e->climb(server,e.getKey(),e.getValue()));
        if(ACTIVE.isEmpty())return;
        for(var v:List.copyOf(ACTIVE.values())){
            if(v.isRemoved()||v.level().getServer()!=server||!towing(v)){
                ACTIVE.remove(v.getUUID(),v);continue;
            }
            var n=v.getPersistentData().getCompound(TOW);
            boolean occupied=n.hasUUID("driver");
            var p=occupied?server.getPlayerList().getPlayer(n.getUUID("driver")):null;
            if(Vehicles.wreck(v)||Vehicles.hp(v)<=0||(occupied?(!driving(v,p)||!p.isAlive()):v.isVehicle())){
                release(v,p);continue;
            }
            hold(v);levelTow(v);
            long now=v.level().getGameTime();
            // Include waiting aircraft and every observer, not only the lead pilot.
            if(!n.contains("wheelSync")||now-n.getLong("wheelSync")>=15||now<n.getLong("wheelSync")){
                motion(v,true);
                n.putLong("wheelSync",now);
            }
            if(now<n.getLong("start"))continue;
            var base=BlockPos.of(n.getLong("home"));
            if(v.level().hasChunkAt(base)&&v.level().getBlockEntity(base) instanceof Hangar h
                    &&h.doors.installed()&&h.doors.opening(true,0)<.999)continue;
            if(advance(v,n,now)){
                // An obstructed tow ends here. Assigned pilots can still join via their own route.
                release(v,p);
            }
        }
    }
}
