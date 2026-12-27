package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.client.FlightDirector;
import com.kltyton.sortie.client.TowMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Apply the same sampled motion to the carrier and its passengers inside vanilla's push/pop.
 * No world coordinates, entity history or collision boxes are modified. */
@Mixin(EntityRenderDispatcher.class)
abstract class FormationRenderMixin {
    @Inject(method={"render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "m_114384_(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"},
            at={@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",ordinal=0,shift=At.Shift.AFTER,remap=false),
                @At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;m_85836_()V",ordinal=0,shift=At.Shift.AFTER,remap=false)},
            remap=false,require=1,allow=1)
    private void boarding$formation(Entity entity,double x,double y,double z,float yaw,float partial,
                                    PoseStack pose,MultiBufferSource buffers,int light,CallbackInfo ci){
        if(!FlightDirector.running()&&!TowMotion.tracking())return;
        var offset=FlightDirector.correction(entity,partial);
        if(offset.lengthSqr()>1e-10)pose.translate(offset.x,offset.y,offset.z);
    }
}
