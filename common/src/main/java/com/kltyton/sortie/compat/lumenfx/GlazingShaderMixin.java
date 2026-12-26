package com.kltyton.sortie.compat.lumenfx;

import com.kltyton.sortie.Settings;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.logging.LogUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Paint, rubber and glass need different dry dielectric lobes. Augment the
 * shared Iris/Oculus function when the pack is compiled. Never replace pack
 * sampling or edits from other mods. Unknown library layouts keep LabPBR.
 */
@Pseudo
@Mixin(targets="com.kltyton.lumenfx.client.compat.iris.surface.EntitySurfaceShaderSource",remap=false)
abstract class GlazingShaderMixin {
    @ModifyReturnValue(method="loadGlslLibrary()Ljava/lang/String;",at=@At("RETURN"),remap=false,require=0)
    private static String sortie$addGlass(String source){
        if(source==null||!Settings.vehiclePbr||source.contains("sortieGlazing"))return source;
        String anchor="vec3 combinedBaseN = lfxSurf_rnm(baseN, microDetailN);";
        if(!source.contains(anchor)||!source.contains("vec3 keyLightDir =")||
                !source.contains("vec3 shadedN =")||!source.contains("float matId = zones.a")||
                !source.contains("float baseSmoothness =")||!source.contains("float NdotHSky =")||
                !source.contains("float NdotH =")||!source.contains("float NdotL =")){
            LogUtils.getLogger().warn("Sortie | Unknown LumenFX glass interface, using vehicle maps only");
            return source;
        }
        return source.replace(anchor,"""
            // Match the material byte, two response bytes and LabPBR F0 together.
            // Never apply vehicle lighting to another mod's generic material zones.
            if (hasZones && hasSpec && matId >= 239.5 && matId < 247.5) {
                vec4 signature = floor(vec4(matId, zones.rg*255.0, baseSpec.g*255.0)+0.5);
                bool finishPaint = all(equal(signature,vec4(240,11,213,15)));
                bool finishArmour = all(equal(signature,vec4(241,32,150,11)));
                bool finishMarine = all(equal(signature,vec4(242,5,227,13)));
                bool finishTyre = all(equal(signature,vec4(244,36,71,7)));
                bool finishIntake = all(equal(signature,vec4(245,41,80,9)));
                bool finishFlap = all(equal(signature,vec4(246,17,186,14)));
                bool finishLens = all(equal(signature,vec4(247,0,206,12)));
                if (finishPaint || finishArmour || finishMarine || finishFlap || finishLens) {
                    float surfGloss = clamp(baseSmoothness,0.08,0.94);
                    float highlightPower = 10.0+225.0*surfGloss*surfGloss*surfGloss;
                    float incident = max(0.0,NdotL)*clamp(lfxSurf_ViewSun.w,0.0,1.0);
                    float clearLobe = pow(max(0.0,NdotH),highlightPower)*incident;
                    float softLobe = pow(max(0.0,NdotHSky),highlightPower*0.31);
                    float edge = pow(1.0-clamp(dot(shadedN,viewDir),0.0,1.0),4.0);
                    float strength = finishArmour?0.37:(finishLens?1.15:(finishMarine?1.0:0.79));
                    waterSpecAdd += (vec3(1.0,0.96,0.91)*clearLobe*0.21
                        +vec3(0.78,0.88,1.0)*(softLobe*0.066+edge*0.052))
                        *strength*surfGloss*baseNormTex.b;
                    albedoMul *= mix(0.64,1.0,baseNormTex.b);
                } else if (finishTyre || finishIntake) {
                    albedoMul *= mix(0.40,1.0,baseNormTex.b);
                }
            }
            // Sortie owns only the exact, jointly authored glass zone + F0.
            bool sortieGlazing = hasZones && hasSpec && abs(matId-243.0)<0.4
                && abs(zones.g*255.0-245.0)<0.4 && zones.r+zones.b<0.002
                && abs(baseSpec.g*255.0-27.0)<0.4;
            if (sortieGlazing) {
                vec3 paneN = normalize(mix(geoN, shadedN, 0.42));
                vec3 reflectedRay = reflect(-viewDir, paneN);
                float elevation = dot(reflectedRay, lfxSurf_ViewUp.xyz);
                float grazing = 1.0-clamp(dot(paneN,viewDir),0.0,1.0);
                float edgeLight = grazing*grazing*grazing;
                float skyWindow = smoothstep(-0.16,0.28,elevation);
                float horizonLight = 1.0-smoothstep(0.03,0.34,abs(elevation-0.10));
                float sunAngle = max(dot(reflectedRay,keyLightDir),0.0);
                float skyLight = clamp(lfxSurf_ViewSun.w,0.0,1.0);
                vec3 skyDome = mix(vec3(0.58,0.73,0.84),vec3(0.21,0.36,0.53),
                    smoothstep(0.05,0.85,elevation));
                vec3 reflectedSky = skyDome*skyWindow*(0.25+0.68*edgeLight)
                    + vec3(0.52,0.64,0.74)*horizonLight*(0.17+0.41*edgeLight)
                    + vec3(1.0,0.93,0.83)*skyLight*(0.27*pow(sunAngle,16.0)+0.72*pow(sunAngle,126.0));
                waterSpecAdd += reflectedSky*(0.28+0.72*skyLight)*(1.0-0.40*clamp(rainExposure,0.0,1.0));
            }
            """+anchor);
    }
}
