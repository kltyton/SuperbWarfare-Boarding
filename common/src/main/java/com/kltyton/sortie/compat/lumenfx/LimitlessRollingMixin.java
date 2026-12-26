package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.client.TowMotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.ywzj.vehicle.client.render.animation.context.EntityContext;
import org.ywzj.vehicle.client.render.animation.context.TrackedVehicleContext;
import org.ywzj.vehicle.client.render.animation.context.WheeledVehicleContext;

@Mixin(value={WheeledVehicleContext.class,TrackedVehicleContext.class},remap=false)
abstract class LimitlessRollingMixin {
    @Inject(method="getForwardSpeed",at=@At("HEAD"),cancellable=true,remap=false)
    private void boarding$towSpeed(CallbackInfoReturnable<Float> result){
        float speed=TowMotion.speed(((EntityContext<?>)(Object)this).getEntity());
        if(Float.isFinite(speed))result.setReturnValue(speed);
    }
}
