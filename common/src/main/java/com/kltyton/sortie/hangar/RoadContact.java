package com.kltyton.sortie.hangar;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** A tiny horizontal OBB correction sometimes wins the upstream step-up
 * comparison even on a continuous, full-block road. There is no load-bearing
 * step in that case. Preserve the resolved horizontal displacement. */
public final class RoadContact {
    private RoadContact(){}
    private static final Map<Entity,Long> rolling=new WeakHashMap<>();

    public static void clientRoll(Entity v,boolean active){
        if(active)rolling.put(v,v.level().getGameTime()+34);
        else rolling.remove(v);
    }
    public static Vec3 resolve(Entity v,Vec3 motion,Vec3 result){
        if(result.y<.35||motion.y>0||motion.horizontalDistanceSqr()<1e-7||!v.isVehicle())return result;
        var level=v.level();
        boolean assisted=level.isClientSide?rolling.getOrDefault(v,Long.MIN_VALUE)>=level.getGameTime()
                :EntryDrive.forming(v)||Squadron.assigned(v);
        // A manual handoff must not bring back the false step on the same
        // pavement. Ignore passengers in gunner seats and vehicles under tow.
        if(!assisted&&(!Superb.safe(v)||v.getPassengers().stream()
                .noneMatch(rider->rider instanceof Player&&Superb.driver(v,rider))))return result;
        if(!"CAR".equals(Vehicles.kind(v)))return result;
        int deck=(int)Math.round(v.getY());
        if(Math.abs(v.getY()-deck)>.09)return result;
        var step=new Vec3(result.x,0,result.z);
        var hull=VehicleGeometry.bounds(v,v.position()).expandTowards(step);
        var clear=hull.setMinY(deck+.001);
        if(!level.hasChunksAt(BlockPos.containing(clear.minX,deck-1,clear.minZ),BlockPos.containing(clear.maxX,clear.maxY,clear.maxZ))
                ||!level.noCollision(v,clear))return result;
        // Check the whole support plane, including the leading tyre path.
        // Slopes, curbs, holes and another body's deck keep native suspension.
        var pos=new BlockPos.MutableBlockPos();
        for(int x=(int)Math.floor(clear.minX);x<=Math.floor(clear.maxX);x++)
            for(int z=(int)Math.floor(clear.minZ);z<=Math.floor(clear.maxZ);z++){
                pos.set(x,deck-1,z);
                var block=level.getBlockState(pos);
                if(!block.isFaceSturdy(level,pos,Direction.UP))return result;
            }
        return step;
    }
}
