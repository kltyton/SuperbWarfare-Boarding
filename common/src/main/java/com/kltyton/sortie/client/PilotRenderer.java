package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.hangar.WingPilot;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

public final class PilotRenderer extends MobRenderer<WingPilot,PlayerModel<WingPilot>> {
    private final PlayerModel<WingPilot> wide,slim;
    public PilotRenderer(EntityRendererProvider.Context ctx){
        super(ctx,new CrewBody.Seated(ctx.bakeLayer(ModelLayers.PLAYER),false),0);
        addLayer(new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<>(this,
                new net.minecraft.client.model.HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new net.minecraft.client.model.HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),ctx.getModelManager()));
        wide=model;slim=new CrewBody.Seated(ctx.bakeLayer(ModelLayers.PLAYER_SLIM),true);
    }
    @Override public ResourceLocation getTextureLocation(WingPilot pilot){return texture(pilot.skin(),pilot.slim());}
    static ResourceLocation texture(int skin,boolean slim){
        if(skin>=com.kltyton.sortie.hangar.CrewAssignment.CUSTOM){
            var custom=PilotSkins.texture(skin);
            if(custom!=null)return custom;
        }
        String prefix=slim?"slim/":"wide/";
        return switch(skin){
            case 1 -> Platform.id("minecraft","textures/entity/player/"+prefix+"steve.png");
            case 2 -> Platform.id("minecraft","textures/entity/player/"+prefix+"alex.png");
            case 3 -> Platform.id("sortie","textures/entity/ground_crew.png");
            default -> Platform.id("sortie","textures/entity/wing_pilot.png");
        };
    }
    @Override public void render(WingPilot pilot,float yaw,float t,PoseStack pose,MultiBufferSource out,int light){
        model=pilot.slim()?slim:wide;
        super.render(pilot,yaw,t,pose,out,light);
    }
}
