package com.kltyton.sortie;

import com.kltyton.sortie.client.TerminalScreen;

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
        mod.addListener((net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event)->{
            event.register(Sortie.STORE.get(),TerminalScreen::new);
            event.register(Sortie.DECK.get(),TerminalScreen::new);
        });
        mod.addListener(ClientHooks::keys);
        mod.addListener(ClientHooks::pilotRenderer);
        bus.addListener(ClientHooks::hideCrewName);
        mod.addListener(ClientHooks::livery);
        mod.addListener(ClientHooks::glass);
        bus.addListener(ClientHooks::render);
        bus.addListener(ClientHooks::hideOperator);
        bus.addListener(ClientHooks::hud);
        bus.addListener(ClientHooks::filmHud);
        bus.addListener(ClientHooks::tick);
        bus.addListener(ClientHooks::click);
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST,ClientHooks::lens);
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST,ClientHooks::mountedView);
    }
    private static void pilotRenderer(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(Sortie.PILOT.get(),com.kltyton.sortie.client.PilotRenderer::new);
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
    private static void filmHud(RenderGuiEvent.Pre e){
        if(net.minecraft.client.Minecraft.getInstance().screen instanceof com.kltyton.sortie.client.CockpitScreen){
            e.setCanceled(true);
            return;
        }
        if(!FlightDirector.running())return;
        e.setCanceled(true);
        FlightDirector.render(e.getGuiGraphics());
    }
    private static void lens(ViewportEvent.ComputeFov e){
        // Some vehicle camera hooks cancel Camera.setup before the angles event
        // is applied. By the lens pass the vehicle has finished placing the eye.
        var frame=FlightDirector.frame(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        if(frame!=null){
            var pos=frame.eye();
            e.getCamera().setPosition(pos.x,pos.y,pos.z);
            e.getCamera().setRotation(frame.yaw(),frame.pitch(),frame.roll());
            e.setFOV(FlightDirector.lens());
            return;
        }
        if(Minecraft.getInstance().screen instanceof HangarScreen h)e.setFOV(h.lens());
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof HangarScreen h)||mc.player==null||!mc.player.isPassenger())return;
        var view=h.mountedView(mc.getCameraEntity());
        if(view==null)return;
        float t=(float)e.getPartialTick();
        var eye=view.getEyePosition(t);
        e.getCamera().setPosition(eye.x,eye.y,eye.z);
        e.getCamera().setRotation(view.getViewYRot(t),view.getViewXRot(t),0);
    }
    private static void mountedView(ViewportEvent.ComputeCameraAngles e){
        var frame=FlightDirector.frame(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        if(frame!=null){
            var pos=frame.eye();
            e.getCamera().setPosition(pos.x,pos.y,pos.z);
            e.setYaw(frame.yaw());e.setPitch(frame.pitch());e.setRoll(frame.roll());
            return;
        }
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
