package com.kltyton.superbwarfareboarding.mixin.client;

import com.kltyton.sortie.client.FlightDirector;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gently ducks loud engine/world ambience during squadron intro cutscenes so the intro theme,
 * emblem SFX and wingman radio callouts stay crystal clear like Ace Combat 8. */
@Mixin(SoundEngine.class)
public abstract class BoardingSoundEngineMixin {
    @Inject(method="calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F",at=@At("RETURN"),cancellable=true)
    private void boarding$duckIntroEngines(SoundInstance instance,CallbackInfoReturnable<Float> cir){
        float duck=FlightDirector.ambientDuck();
        if(duck>=.99f||instance==null)return;
        SoundSource src=instance.getSource();
        if("sortie".equals(instance.getLocation().getNamespace()))return;
        if(src==SoundSource.RECORDS||src==SoundSource.VOICE||src==SoundSource.MUSIC)return;
        cir.setReturnValue(cir.getReturnValueF()*duck);
    }
}
