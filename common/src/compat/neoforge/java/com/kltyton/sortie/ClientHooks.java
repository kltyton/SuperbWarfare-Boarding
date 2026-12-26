package com.kltyton.sortie;

import com.kltyton.sortie.client.*;
import com.kltyton.sortie.voice.RadioHud;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.bus.api.IEventBus;
import net.minecraft.client.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.*;
import org.joml.Quaternionf;
import java.io.*;

public final class ClientHooks {
    public static void hologramVertex(com.mojang.blaze3d.vertex.VertexConsumer batch,org.joml.Matrix4f matrix,float x,float y,float z,int argb){
        batch.addVertex(matrix,x,y,z).setColor(argb);
    }
    public static void install(IEventBus mod,IEventBus bus){
        mod.addListener(ClientHooks::keys);
        mod.addListener(ClientHooks::retiredPilot);
        bus.addListener(ClientHooks::hideCrewName);
        mod.addListener(ClientHooks::livery);
        mod.addListener(ClientHooks::glass);
        bus.addListener(ClientHooks::render);
        bus.addListener(ClientHooks::hideOperator);
        bus.addListener(ClientHooks::hud);
        bus.addListener(ClientHooks::tick);
        bus.addListener(ClientHooks::click);
        bus.addListener(ClientHooks::lens);
    }
    private static void retiredPilot(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(Sortie.RETIRED_PILOT.get(),net.minecraft.client.renderer.entity.NoopRenderer::new);
    }
    private static void hideCrewName(net.neoforged.neoforge.client.event.RenderNameTagEvent e){
        if(e.getEntity() instanceof Actor)
            e.setCanRender(net.neoforged.neoforge.common.util.TriState.FALSE);
    }
    private static void glass(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)GlassTexture::reload);
    }
    private static void livery(net.neoforged.neoforge.event.AddPackFindersEvent event){
        if(event.getPackType()!=PackType.CLIENT_RESOURCES)return;
        var optional=PackSource.create(PackSource.BUILT_IN::decorate,false);
        addPack(event,"sortie_canopy","sortie:rounded_canopy",Component.translatable("sortie.pack.canopy"),false,optional);
        if(Settings.vehiclePbr)addPack(event,"sortie_pbr","sortie:vehicle_pbr",
                Component.literal("Sortie  /  Original skins   ·   LabPBR"),true,PackSource.BUILT_IN);
    }
    private static void addPack(net.neoforged.neoforge.event.AddPackFindersEvent event,
                                String directory,String id,Component title,boolean required,PackSource source){
        var folder=net.neoforged.fml.ModList.get().getModFileById("superbwarfare_boarding").getFile().findResource("resourcepacks",directory);
        event.addRepositorySource(accept->{
            Pack pack=Pack.readMetaAndCreate(new PackLocationInfo(id,title,source,java.util.Optional.empty()),
                    new PathPackResources.PathResourcesSupplier(folder),PackType.CLIENT_RESOURCES,
                    new PackSelectionConfig(required,Pack.Position.TOP,false));
            accept.accept(java.util.Objects.requireNonNull(pack,"Missing pack metadata for "+directory));
        });
    }
    private static void lens(ViewportEvent.ComputeFov e){
        if(Minecraft.getInstance().screen instanceof HangarScreen h)e.setFOV(h.lens());
        var mc=Minecraft.getInstance();
        var view=mc.getCameraEntity();
        if(!(mc.screen instanceof HangarScreen h)||!h.ownsCamera(view)||!mc.player.isPassenger())return;
        float t=(float)e.getPartialTick();
        var eye=view.getEyePosition(t);
        e.getCamera().setPosition(eye.x,eye.y,eye.z);
        e.getCamera().setRotation(view.getViewYRot(t),view.getViewXRot(t),0);
    }
    private static void keys(RegisterKeyMappingsEvent e){for(KeyMapping key:FlightClient.KEYS)e.register(key);}
    public static void receive(CompoundTag n){FlightClient.receive(n);}
    private static void tick(ClientTickEvent.Post e){

        FlightClient.tick(); RadioHud.tick();
    }
    private static void click(InputEvent.InteractionKeyMappingTriggered e){
        if(e.isUseItem()&&e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND&&FlightClient.board()){
            e.setSwingHand(false);e.setCanceled(true);
        }
    }
    private static void render(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL){
            var overlay=new com.mojang.blaze3d.vertex.PoseStack();
            overlay.mulPose(e.getModelViewMatrix());
            FlightClient.guides(overlay,e.getCamera());
            return;
        }
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        FlightClient.draw(e.getPoseStack(),e.getCamera(),e.getPartialTick().getGameTimeDeltaPartialTick(false));
    }
    private static void hud(RenderGuiEvent.Post e){RadioHud.render(e.getGuiGraphics());}
    public static void portrait(GuiGraphics g,int x,int y,int scale,Actor actor){
        InventoryScreen.renderEntityInInventory(g,x,y,scale,new org.joml.Vector3f(),new Quaternionf().rotateZ((float)Math.PI),null,actor);
    }
    private static void hideOperator(RenderPlayerEvent.Pre e){
        var mc=Minecraft.getInstance();
        if(e.getEntity()==mc.player&&mc.screen instanceof HangarScreen h&&h.ownsCamera(mc.getCameraEntity())&&!mc.player.isPassenger())e.setCanceled(true);
    }
    public static void advanceActor(Actor actor){
        com.zigythebird.playeranim.api.PlayerAnimationAccess.getPlayerAnimManager(actor)
                .tick(new com.zigythebird.playeranimcore.animation.AnimationData(0,0));
    }
    public static AudioStream stream(InputStream input)throws IOException{
        return new net.minecraft.client.sounds.JOrbisAudioStream(input);
    }
    public static SoundEvent song(ItemStack disc){
        return JukeboxSong.fromStack(Minecraft.getInstance().level.registryAccess(),disc).map(h->h.value().soundEvent().value()).orElse(null);
    }
}
