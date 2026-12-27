package com.kltyton.sortie.compat.lumenfx;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.kltyton.sortie.client.AssemblyParts;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;

/** Transparent doors and fixed glass are separate deliveries, even though the
 * host submits both inside one renderSpecialBones call. */
@Mixin(value=VehicleBedrockModel.class,remap=false)
abstract class LimitlessFittingsMixin {
    @WrapOperation(method="renderSpecialBones(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BakedModelInstance;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/resources/ResourceLocation;IILjava/util/List;ZI)V",
            at=@At(value="INVOKE",target="Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BakedModelInstance;renderSingleBone(Lcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/RenderType;IIFFFFZ)V"),remap=false)
    private void boarding$glass(BakedModelInstance mesh,PoseStack pose,int index,MultiBufferSource buffers,
            RenderType cube,RenderType poly,int light,int overlay,float r,float g,float b,float a,boolean children,
            Operation<Void> original){
        if(!AssemblyParts.inProgress()){
            original.call(mesh,pose,index,buffers,cube,poly,light,overlay,r,g,b,a,children);
            return;
        }
        var work=AssemblyParts.glazing(mesh,index);
        if(work!=null){
            var root=work.getBone("window");
            boolean wasVisible=root.visible;
            root.visible=true;
            try{original.call(work,pose,root.index(),buffers,cube,poly,light,overlay,r,g,b,a,true);}
            finally{root.visible=wasVisible;}
            return;
        }
        AssemblyParts.accessory(pose,mesh.getBone(index).name(),()->original.call(mesh,pose,index,buffers,
                cube,poly,light,overlay,r,g,b,a,children));
    }
}
