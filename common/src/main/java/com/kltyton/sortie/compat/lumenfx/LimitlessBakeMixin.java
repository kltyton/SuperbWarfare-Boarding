package com.kltyton.sortie.compat.lumenfx;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakerOptions;
import java.util.HashSet;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.kltyton.sortie.client.AssemblyParts;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;

@Mixin(value=VehicleBedrockModel.class,remap=false)
abstract class LimitlessBakeMixin {
    @WrapOperation(method="<init>(Lcom/github/mcmodderanchor/simplebedrockmodel/v1/common/resource/pojo/BedrockModelPOJO;Ljava/util/List;Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/baked/BakerOptions;)V",require=1,at=@At(value="INVOKE",target="Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/baked/BakedBedrockModel;bake(Lcom/github/mcmodderanchor/simplebedrockmodel/v1/common/resource/pojo/BedrockModelPOJO;Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/baked/BakerOptions;)Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/baked/BakedBedrockModel;"),remap=false)
    private BakedBedrockModel boarding$workcell(BedrockModelPOJO source,BakerOptions options,Operation<BakedBedrockModel> original){
        var kept=boarding$preserve(source,options);
        return AssemblyParts.source(original.call(source,kept),source,kept);
    }
    @org.spongepowered.asm.mixin.Unique
    private BakerOptions boarding$preserve(BedrockModelPOJO source,BakerOptions options){
        if(options==null||source==null||source.getGeometryModelNew()==null)return options;
        var bones=source.getGeometryModelNew().getBones();
        if(bones==null||java.util.Arrays.stream(bones).noneMatch(b->"boarding_hood".equals(b.getName())))return options;
        var names=new HashSet<>(options.preservedBones());
        names.addAll(Set.of("boarding_hood","boarding_nose","boarding_port","boarding_starboard"));
        var animated=new HashSet<>(options.animatedBones());
        animated.addAll(Set.of("boarding_hood","boarding_nose","boarding_port","boarding_starboard"));
        return new BakerOptions(animated,names,options.preservedBonePatterns(),
                options.bakeStaticGeometry(),options.debugFoldedTree(),options.retainCubeGeometry());
    }
}
