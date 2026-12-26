package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.Vehicles;
import com.kltyton.sortie.hangar.Departure;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Interpolation follows the rendered carrier. The server keeps its actual
 * engine stopped during a tow. Never feed animation velocity into physics. */
public final class TowMotion {
    private static final Map<UUID,Wheel> active=new HashMap<>();
    private static final Minecraft mc=Minecraft.getInstance();
    private static final class Wheel {
        final int id;
        long until;
        Vec3 previous;
        boolean taxi,rolling,hasGear;
        float speed;
        double travel;
        Wheel(int id){this.id=id;}
    }
    private TowMotion(){}
    private static final Map<Entity,Wheel> previews=new java.util.WeakHashMap<>();
    static void preview(Entity v,double distance,double speed){
        var wheel=previews.computeIfAbsent(v,key->new Wheel(key.getId()));
        wheel.rolling=true;wheel.travel=distance;wheel.speed=(float)speed;
        if(speed>0&&Vehicles.superb(v))SuperbRoll.advance(v,(float)speed);
    }
    private static Wheel wheel(Entity v){
        Wheel motion=active.get(v.getUUID());
        return motion==null?previews.get(v):motion;
    }
    static void receive(CompoundTag n){
        UUID key=n.getUUID("rolling");
        int id=n.getInt("id");
        if(!n.getBoolean("tow")){
            Wheel wheel=active.get(key);
            if(wheel!=null&&wheel.id==id){
                wheel.taxi=false;
                // Remote interpolation may still deliver the last few centimetres.
                wheel.until=mc.level.getGameTime()+3;
            }
            return;
        }
        var wheel=active.compute(key,(k,w)->w==null||w.id!=id?new Wheel(id):w);
        wheel.taxi=n.getBoolean("taxi");wheel.rolling=true;
        wheel.until=mc.level.getGameTime()+34;
    }
    public static float travel(Entity v,float partial){
        var wheel=wheel(v);
        return wheel==null||wheel.id!=v.getId()?0:(float)(wheel.travel-wheel.speed*(1-Math.max(0,Math.min(1,partial))));
    }
    public static float speed(Entity v){
        var w=wheel(v);
        return w==null||w.id!=v.getId()||!w.rolling?Float.NaN:w.speed;
    }
    static void tick(){
        if(mc.level==null||mc.player==null){active.clear();previews.clear();return;}
        active.entrySet().removeIf(entry->{
            Wheel w=entry.getValue();
            Entity v=mc.level.getEntity(w.id);
            if(v==null)return mc.level.getGameTime()>w.until;
            if(!entry.getKey().equals(v.getUUID())||!Vehicles.isVehicle(v))return true;
            if(w.previous==null){
                w.previous=v.position();
                w.hasGear=switch(Vehicles.key(v)){
                    case "superbwarfare:j_16","superbwarfare:a_10a","ywzj_vehicle:j10c" -> true;
                    default -> false;
                };
            }
            if(mc.level.getGameTime()>w.until){
                if(!w.hasGear)return true;
                w.taxi=false;w.rolling=false;
            }
            if(w.taxi)Departure.levelTow(v);
            Vec3 now=v.position();
            Vec3 delta=now.subtract(w.previous);
            w.previous=now;
            double a=Math.toRadians(v.getYRot());
            boolean contact=!w.hasGear||w.taxi||v.onGround()||!v.level().noCollision(v,v.getBoundingBox().move(0,-.32,0).deflate(.03));
            w.speed=!contact||delta.horizontalDistanceSqr()>(w.taxi?.81:6.25)?0:(float)(delta.z*Math.cos(a)-delta.x*Math.sin(a));
            w.travel+=w.speed;
            if(w.rolling&&!w.hasGear&&Vehicles.superb(v))SuperbRoll.advance(v,w.speed);
            return false;
        });
    }
}
