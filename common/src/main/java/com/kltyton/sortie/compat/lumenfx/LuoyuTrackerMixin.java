package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.client.PreviewSurfaces;
import com.kltyton.sortie.client.RainFilm;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preview vehicles never enter the world. Extend only the water tracker's
 * traversal. A texture-bound livery cannot be identified by entity type alone. */
@Pseudo
@Mixin(targets="com.kltyton.luoyu.client.wetness.EntityWetnessTracker",remap=false)
abstract class LuoyuTrackerMixin {
    @Inject(method="tick(Lnet/minecraft/client/Minecraft;FZ)V",at=@At("HEAD"),require=0)
    private static void boarding$weather(Minecraft mc,float supply,boolean flight,CallbackInfo ci){
        RainFilm.weather(mc.level,supply);
    }
    @WrapOperation(method="tick",at={
        @At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/ClientLevel;entitiesForRendering()Ljava/lang/Iterable;"),
        @At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/ClientLevel;m_104735_()Ljava/lang/Iterable;")
    },require=0,allow=1)
    private static Iterable<Entity> boarding$previews(ClientLevel level,Operation<Iterable<Entity>> original){
        return PreviewSurfaces.rainSubjects(level,original.call(level));
    }
    @WrapOperation(method="tick",at=@At(value="INVOKE",
            target="Lcom/kltyton/lumenfx/api/client/surface/EntitySurfaceOverlays;mayMatchEntityType(Lnet/minecraft/resources/ResourceLocation;ZLjava/util/UUID;)Z"),require=0)
    private static boolean boarding$vehicles(ResourceLocation type,boolean player,UUID id,Operation<Boolean> original){
        return original.call(type,player,id)||(!player&&(type.getNamespace().equals("superbwarfare")
                ||type.getNamespace().equals("ywzj_vehicle")));
    }
}
