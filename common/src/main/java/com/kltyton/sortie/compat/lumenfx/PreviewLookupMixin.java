package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.client.GlassTexture;
import com.kltyton.sortie.client.PreviewSurfaces;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * LumenFX 0.4.8.2 resolves each observed id again on the next frame. Its
 * surface API has no registration point for an unspawned render entity.
 * Augment just that lookup on a miss. Never insert previews into ClientLevel.
 * The two selectors are Mojang and Forge production SRG respectively.
 */
@Pseudo
@Mixin(targets="com.kltyton.lumenfx.client.surface.LegacyEntitySurfaceCoordinator",remap=false)
abstract class PreviewLookupMixin {
    // The surface coordinator can return last frame's opaque albedo even
    // after a texture refresh. Choose the inside view at its final lookup.
    @ModifyReturnValue(method="resolveForEntity",at=@At("RETURN"),remap=false,require=1)
    private static ResourceLocation sortie$inside(ResourceLocation resolved,int entityId,
            ResourceLocation type,UUID uuid,String name,ResourceLocation base,double distance,Entity vehicle){
        return GlassTexture.select(entityId,base,resolved);
    }
    @WrapOperation(method="onFrameStart()V",at={
        @At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/ClientLevel;getEntity(I)Lnet/minecraft/world/entity/Entity;",remap=false),
        @At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/ClientLevel;m_6815_(I)Lnet/minecraft/world/entity/Entity;",remap=false)
    },remap=false,require=1,allow=1)
    private static Entity sortie$resolveRenderedVehicle(ClientLevel level,int id,Operation<Entity> lookup){
        Entity world=lookup.call(level,id);
        return world!=null?world:PreviewSurfaces.find(level,id);
    }
}
