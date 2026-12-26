package com.kltyton.sortie.hangar;

import com.google.gson.Gson;
import com.kltyton.sortie.Platform;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Vehicle envelope used by the berth validator, tow path and camera. */
public final class VehicleGeometry {
    public record Profile(double halfWidth,double height,double halfLength) {}
    private static final Gson JSON=new Gson();
    private static final Map<String,Profile> BASE=read("vehicles");
    private static final Map<String,Profile> EXTRA=Platform.present("ywzj_vehicle")?read("limitless"):Map.of();
    public static Map<String,Profile> defaults(){return BASE;}
    private static Map<String,Profile> read(String file){
        try(var r=new InputStreamReader(Objects.requireNonNull(VehicleGeometry.class.getResourceAsStream(
                "/data/sortie/sortie/"+file+".json")),StandardCharsets.UTF_8)){
            Map<String,Profile> all=new HashMap<>();
            JSON.fromJson(r,com.google.gson.JsonObject.class).entrySet().forEach(entry->{
                Profile p=JSON.fromJson(entry.getValue(),Profile.class);
                if(p.halfWidth>0&&p.halfWidth<=64&&p.height>0&&p.height<=64&&p.halfLength>0&&p.halfLength<=64)
                    all.put(entry.getKey(),p);
                else throw new IllegalArgumentException("Invalid vehicle geometry "+entry.getKey());
            });
            return Map.copyOf(all);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    public static Profile profile(Entity v){
        var key=Vehicles.key(v);
        Profile p=key.startsWith("superbwarfare:")?BASE.get(key.substring(14)):EXTRA.get(key);
        if(p!=null)return p;
        double w=Math.max(.6,v.getBbWidth()/2),h=Math.max(1,v.getBbHeight());
        return new Profile(w,h,w);
    }
    public static AABB bounds(Entity v,Vec3 center){
        return bounds(v,center,v.getYRot());
    }
    private static AABB bounds(Entity v,Vec3 center,float yaw){
        Profile p=profile(v);
        double w=p.halfWidth,d=p.halfLength;
        double angle=Math.toRadians(yaw),cos=Math.abs(Math.cos(angle)),sin=Math.abs(Math.sin(angle));
        double x=w*cos+d*sin,z=d*cos+w*sin;
        return new AABB(center.x-x,center.y+.05,center.z-z,center.x+x,center.y+p.height,center.z+z);
    }
    /** Limitless suspension may put the entity origin inside its supporting slab.
     * Clip only the tyre contact patch against the current support, never the next wall. */
    static AABB runningBounds(Entity v,Vec3 at){
        var box=bounds(v,at);
        if(!Vehicles.limitless(v)||"BOAT".equals(Vehicles.kind(v)))return box;
        BlockPos base=BlockPos.containing(v.position().add(0,-.015,0));
        var shape=v.level().getBlockState(base).getCollisionShape(v.level(),base);
        if(shape.isEmpty())return box;
        double deck=base.getY()+shape.max(Direction.Axis.Y);
        if(deck<=v.getY()||deck-v.getY()>.46||deck+.03>=box.maxY)return box;
        return new AABB(box.minX,Math.max(box.minY,deck+.03),box.minZ,box.maxX,box.maxY,box.maxZ);
    }
    static AABB parkedBounds(Entity vehicle,Berth berth,BlockPos center){
        return bounds(vehicle,berth.at(center),berth.facing.toYRot());
    }
    static boolean canStoreAt(Entity vehicle,Berth berth,BlockPos center){
        Level level=vehicle.level();
        AABB box=parkedBounds(vehicle,berth,center);
        if(!level.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))
                || !level.getWorldBorder().isWithinBounds(box) || level.getBlockCollisions(vehicle,box).iterator().hasNext()
                || !level.getEntities(vehicle,box,Vehicles::isVehicle).isEmpty())return false;
        return supported(vehicle,berth.at(center),Vec3.atLowerCornerOf(berth.facing.getNormal()));
    }
    public static boolean displaySpace(Entity v,Vec3 center){
        Level w=v.level();var box=bounds(v,center);
        if(!w.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))
                ||!w.getWorldBorder().isWithinBounds(box)||!w.noCollision(v,box))return false;
        if(!w.getEntities(v,box,Vehicles::isVehicle).isEmpty())return false;
        return supported(v,center);
    }
    private static boolean supported(Entity v,Vec3 center){
        return supported(v,center,v.getForward());
    }
    private static boolean supported(Entity v,Vec3 center,Vec3 forward){
        Level w=v.level();
        boolean boat=Vehicles.kind(v).equals("BOAT");
        BlockPos floor=BlockPos.containing(center.add(0,-.1,0));
        if(boat) {
            for(double k:new double[]{-.6,0,.6}){
                var sample=BlockPos.containing(center.add(forward.scale(profile(v).halfLength*k)).add(0,-.25,0));
                if(!w.getFluidState(sample).is(FluidTags.WATER))return false;
            }
            return true;
        }
        return !w.getBlockState(floor).getCollisionShape(w,floor).isEmpty();
    }
    public static boolean clear(Entity v,Berth bay,BlockPos base,boolean route){
        Vec3 prev=bay.at(base);
        if(!displaySpace(v,prev))return false;
        if(!route)return true;
        if(bay.route.isEmpty())return false;
        for(var local:bay.route){
            Vec3 next=Vec3.atBottomCenterOf(base.offset(local));
            int n=(int)Math.ceil(next.distanceTo(prev));
            if(n>128)return false;
            // The union is the exact swept box on a straight, level apron.
            // Do the expensive block/entity query once, retaining all floor samples.
            boolean straight=prev.y==next.y&&(prev.x==next.x||prev.z==next.z);
            if(straight){
                var area=bounds(v,prev).minmax(bounds(v,next));
                var w=v.level();
                if(!w.hasChunksAt(BlockPos.containing(area.minX,area.minY,area.minZ),BlockPos.containing(area.maxX,area.maxY,area.maxZ))
                        ||!w.getWorldBorder().isWithinBounds(area)||!w.noCollision(v,area)
                        ||!w.getEntities(v,area,Vehicles::isVehicle).isEmpty())return false;
            }
            for(int i=1;i<=n;i++){
                var sample=prev.lerp(next,i/(double)n);
                if(!(straight?supported(v,sample):displaySpace(v,sample)))return false;
            }
            prev=next;
        }
        return true;
    }
}
