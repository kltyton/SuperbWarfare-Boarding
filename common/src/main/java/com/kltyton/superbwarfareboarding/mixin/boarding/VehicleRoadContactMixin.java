package com.kltyton.superbwarfareboarding.mixin.boarding;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.kltyton.sortie.hangar.RoadContact;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Both supported SBW builds calculate a step entirely inside vCollide.
 * Correct the resolved rise before vMove commits it. No tick event offers this result. */
@Mixin(value=VehicleEntity.class,remap=false)
abstract class VehicleRoadContactMixin {
    @ModifyReturnValue(method="vCollide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
            at=@At("RETURN"),remap=false)
    private Vec3 boarding$flatRoad(Vec3 result,Vec3 requested){
        return RoadContact.resolve((Entity)(Object)this,requested,result);
    }
}
