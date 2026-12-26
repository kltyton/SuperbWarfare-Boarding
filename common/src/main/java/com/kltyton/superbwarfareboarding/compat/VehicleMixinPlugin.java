package com.kltyton.superbwarfareboarding.compat;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

public final class VehicleMixinPlugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        String dependency;
        if(mixin.startsWith("com.kltyton.sortie.compat.lumenfx.Limitless")){
            dependency="org.ywzj.vehicle.api.YwzjVehicleAPI";
        }else if(mixin.startsWith("com.kltyton.superbwarfareboarding.mixin.")){
            dependency="com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
        }else return true;
        try {
            MixinService.getService().getBytecodeProvider().getClassNode(dependency);
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (IOException error) {
            throw new IllegalStateException("Could not read vehicle runtime", error);
        }
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> targets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixinInfo) {}
}
