package com.kltyton.superbwarfareboarding.platform;

import com.atsuishio.superbwarfare.network.NetworkRegistry;
import com.atsuishio.superbwarfare.network.message.send.PlayerStopRidingMessage;
import com.kltyton.superbwarfareboarding.boarding.BoardingScenes;
import com.kltyton.superbwarfareboarding.client.camera.BoardingView;
import com.kltyton.superbwarfareboarding.client.ui.BoardingHud;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "superbwarfare_boarding", value = Dist.CLIENT)
public final class BoardingClient {
    private static final boolean ACTIVE = com.kltyton.sortie.Platform.present("superbwarfare");

    private static final class Upstream {
        static void skip() { NetworkRegistry.PACKET_HANDLER.sendToServer(new PlayerStopRidingMessage(false)); }
    }

    static {
        if (ACTIVE) {
        BoardingScenes.registerClientContact(BoardingView::ownsVehicleContact);
        BoardingView.registerDismountSkip(Upstream::skip);
        }
    }

    private BoardingClient() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (!ACTIVE) return;
        if (event.phase == TickEvent.Phase.END) BoardingView.tick(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void renderHud(RenderGuiOverlayEvent.Post event) {
        if (!ACTIVE) return;
        if (event.getOverlay() == VanillaGuiOverlay.HOTBAR.type()) {
            BoardingHud.render(event.getGuiGraphics(), event.getPartialTick());
        }
    }

    @SubscribeEvent
    public static void suppressSingleTapInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if (!ACTIVE) return;
        if (event.isUseItem() && BoardingView.isPlaying()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (!ACTIVE) return;
        BoardingView.restore(Minecraft.getInstance());
    }
}
