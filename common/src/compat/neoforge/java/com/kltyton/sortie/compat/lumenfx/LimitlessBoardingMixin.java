package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.hangar.LimitlessBoarding;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets="org.ywzj.vehicle.entity.vehicle.AbstractVehicle",remap=false)
abstract class LimitlessBoardingMixin {
    @WrapOperation(method={"interact","m_6096_"},at={
        @At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;startRiding(Lnet/minecraft/world/entity/Entity;)Z"),
        @At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;m_20329_(Lnet/minecraft/world/entity/Entity;)Z")
    },require=1,allow=1)
    private boolean boarding$ride(Player player,Entity mount,Operation<Boolean> original){
        if(player instanceof ServerPlayer rider)
            return LimitlessBoarding.board(rider,mount,()->original.call(player,mount));
        return original.call(player,mount);
    }
}
