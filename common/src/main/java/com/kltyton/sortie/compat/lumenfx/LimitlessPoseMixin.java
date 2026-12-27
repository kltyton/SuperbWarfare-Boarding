package com.kltyton.sortie.compat.lumenfx;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.kltyton.sortie.client.LimitlessModel;
import com.kltyton.sortie.client.AssemblyParts;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.ywzj.vehicle.vehicle.part.PartUnit;
import org.ywzj.vehicle.vehicle.part.DecorationUnit;
import org.ywzj.vehicle.vehicle.part.SuspensionUnit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.ywzj.vehicle.client.render.entity.vehicle.VehicleRender;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

@Mixin(value=VehicleRender.class,remap=false)
abstract class LimitlessPoseMixin {
    @Inject(method="applyAnimationPose",at=@At("RETURN"),remap=false)
    private static void boarding$pose(AbstractVehicle vehicle,float partial,BakedModelInstance model,
                                      boolean cabin,CallbackInfo ci){
        if(!cabin){
            LimitlessModel.pose(vehicle,partial,model);
            AssemblyParts.pose(vehicle,model);
            if(AssemblyParts.collecting(vehicle)){
                for(var part:vehicle.getPartUnits()){
                    if(!part.isDetached()&&part.rendersBone())
                        AssemblyParts.carrier(part.getRenderBoneName(),part instanceof SuspensionUnit);
                }
            }
        }
    }

    @ModifyArg(method="render(Lorg/ywzj/vehicle/entity/vehicle/AbstractVehicle;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lorg/ywzj/vehicle/client/resource/vehicle/VehicleBedrockModel;renderToBuffer(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BakedModelInstance;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/resources/ResourceLocation;I)V"),index=0,remap=false)
    private BakedModelInstance boarding$workModel(BakedModelInstance model,@Local(argsOnly=true) PoseStack stack){
        return AssemblyParts.model(model,stack);
    }
    @WrapOperation(method="render(Lorg/ywzj/vehicle/entity/vehicle/AbstractVehicle;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lorg/ywzj/vehicle/vehicle/part/PartUnit;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V"),remap=false)
    private void boarding$installed(PartUnit unit,PoseStack stack,MultiBufferSource buffer,int light,float partial,Operation<Void> original){
        AssemblyParts.accessory(stack,unit.getRenderBoneName(),()->original.call(unit,stack,buffer,light,partial));
    }
    @WrapOperation(method="render(Lorg/ywzj/vehicle/entity/vehicle/AbstractVehicle;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lorg/ywzj/vehicle/vehicle/part/DecorationUnit;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V"),remap=false)
    private void boarding$trim(DecorationUnit unit,PoseStack stack,MultiBufferSource buffer,int light,float partial,Operation<Void> original){
        AssemblyParts.accessory(stack,"",()->original.call(unit,stack,buffer,light,partial));
    }
}
