package com.kltyton.sortie.compat.lumenfx;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import com.kltyton.sortie.client.LimitlessModel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.ywzj.vehicle.client.resource.JsonDataManager;

@Mixin(value=JsonDataManager.class,remap=false)
abstract class LimitlessModelMixin {
    @Inject(method="prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/util/Map;",
            at=@At("RETURN"),cancellable=true,remap=false)
    private void boarding$readModel(ResourceManager resources,ProfilerFiller profiler,
            CallbackInfoReturnable<Map<ResourceLocation,Object>> result){
        var loader=(JsonDataManager<?>)(Object)this;
        if(!BedrockModelPOJO.class.equals(loader.getDataClass()))return;
        var key=com.kltyton.sortie.Platform.id("ywzj_vehicle","entity/j10c");
        if(!(result.getReturnValue().get(key) instanceof BedrockModelPOJO))return;
        var prepared=LimitlessModel.read(resources,loader.getGson());
        if(prepared==null)return;
        var map=new HashMap<>(result.getReturnValue());
        map.put(key,prepared);
        result.setReturnValue(map);
    }
}
