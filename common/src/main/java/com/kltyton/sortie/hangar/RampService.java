package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Network;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Server time and actual entry point are shared with nearby observers. All
 * service equipment is cosmetic. A ramp must never obstruct the rider sweep. */
public final class RampService {
    private static final Set<Hangar> loaded=Collections.newSetFromMap(new WeakHashMap<>());
    private RampService(){}
    static void track(Hangar h){loaded.add(h);}
    public static boolean inBay(Entity v){
        if(v.getPersistentData().contains("SortiePending"))return true;
        for(Hangar h:loaded){
            if(h.getLevel()!=v.level()||h.isRemoved()||h.workStage>=0)continue;
            for(Berth b:h.bays)if(b!=null&&v.distanceToSqr(b.at(h.getBlockPos()))<49)return true;
        }
        return false;
    }
    public static void begin(ServerPlayer player,Entity vehicle,Vec3 entry,double rise,int approach,int duration,boolean exit){
        boolean crew=inBay(vehicle);
        if(!crew&&!"ywzj_vehicle:j10c".equals(Vehicles.key(vehicle)))return;
        var n=new CompoundTag();
        n.putBoolean("unattended",!crew);
        n.putUUID("service",vehicle.getUUID());
        n.putUUID("actor",player.getUUID());
        n.putInt("id",vehicle.getId());
        n.putLong("start",vehicle.level().getGameTime());
        n.putInt("approach",approach);
        n.putInt("duration",duration);
        n.putBoolean("exit",exit);
        n.putDouble("x",entry.x);
        n.putDouble("y",entry.y);
        n.putDouble("z",entry.z);
        n.putDouble("rise",Math.max(1.15,Math.min(4.75,rise)));
        n.putFloat("yaw",vehicle.getYRot());
        String kind=Vehicles.kind(vehicle);
        n.putBoolean("ladder",kind.equals("AIRPLANE")&&rise>1.0||kind.equals("HELICOPTER")&&rise>1.3);
        for(var p:player.serverLevel().players())if(p==player||p.distanceToSqr(vehicle)<96*96)Network.reply(p,n);
    }
}
