package com.kltyton.sortie.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import net.minecraft.world.entity.Entity;

/** Match the native engine coefficients. Old angles remain available for
 * partial tick interpolation, and normal driving inherits the last angle. */
final class SuperbRoll {
    private SuperbRoll(){}
    static void advance(Entity entity,float distance){
        var v=(VehicleEntity)entity;
        var info=v.computed().getEngineInfo();
        if(info==null)return;
        if(info.has("WheelRotSpeed")){
            float angle=info.get("WheelRotSpeed").getAsFloat()*distance;
            v.setLeftWheelRot(v.getLeftWheelRotO()-angle);
            v.setRightWheelRot(v.getRightWheelRotO()-angle);
        }
        if(info.has("TrackRotSpeed")){
            float travel=info.get("TrackRotSpeed").getAsFloat()*(float)Math.PI*distance;
            v.setLeftTrack(v.getLeftTrackO()-travel);
            v.setRightTrack(v.getRightTrackO()-travel);
        }
    }
}
