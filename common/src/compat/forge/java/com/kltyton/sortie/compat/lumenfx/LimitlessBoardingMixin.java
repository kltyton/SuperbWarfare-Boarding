package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.hangar.LimitlessBoarding;
import com.kltyton.sortie.hangar.Vehicles;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Transforming AbstractVehicle on Forge recomputes frames across a client-only
 * LocalVehiclePlayer branch, even on a dedicated server. Wrap the one-argument
 * riding delegate used by the vehicle after its interaction checks instead.
 * Explicit forced mounts and all other entity types retain their original path.
 */
@Mixin(value=Entity.class,remap=false)
abstract class LimitlessBoardingMixin {
    @WrapOperation(method={
            "startRiding(Lnet/minecraft/world/entity/Entity;)Z",
            "m_20329_(Lnet/minecraft/world/entity/Entity;)Z"
    },at={
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;startRiding(Lnet/minecraft/world/entity/Entity;Z)Z",remap=false),
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;m_7998_(Lnet/minecraft/world/entity/Entity;Z)Z",remap=false)
    },remap=false,require=1,allow=1)
    private boolean boarding$ride(Entity entity,Entity mount,boolean force,Operation<Boolean> original){
        if(!force && entity instanceof ServerPlayer rider && Vehicles.limitless(mount))
            return LimitlessBoarding.board(rider,mount,()->original.call(entity,mount,false));
        return original.call(entity,mount,force);
    }
}
