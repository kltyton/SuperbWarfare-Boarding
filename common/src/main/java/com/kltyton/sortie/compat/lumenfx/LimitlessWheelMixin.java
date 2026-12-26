package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.client.TowMotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.ywzj.vehicle.client.render.animation.context.WheeledVehicleContext;

/** Measure metres once per game tick. Shadow, reflection and colour passes must agree exactly. */
@Mixin(value=WheeledVehicleContext.class,remap=false)
abstract class LimitlessWheelMixin {
    @Shadow private float wheelRotation;
    @Shadow private float wheelRollingSpeed;
    @Unique private boolean boarding$controlled;
    @Unique private float boarding$origin;

    @Inject(method="advanceWheelRotation",at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void boarding$odometer(CallbackInfo callback){
        var context=(WheeledVehicleContext)(Object)this;
        var vehicle=context.getEntity();
        if(vehicle==null)return;
        if(vehicle.level().getEntity(vehicle.getId())!=vehicle){
            wheelRollingSpeed=0;boarding$controlled=false;
            callback.cancel();return;
        }
        float speed=TowMotion.speed(vehicle);
        if(!Float.isFinite(speed)){boarding$controlled=false;return;}
        // The upstream script converts this value to degrees using each tyre's actual circumference.
        if(!boarding$controlled)boarding$origin=wheelRotation-360*TowMotion.travel(vehicle,0);
        boarding$controlled=true;
        wheelRollingSpeed=speed;
        wheelRotation=boarding$origin+360*TowMotion.travel(vehicle,context.getPartialTick());
        callback.cancel();
    }
}
