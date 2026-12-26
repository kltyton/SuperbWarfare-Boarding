package com.kltyton.superbwarfareboarding.platform;

import com.kltyton.superbwarfareboarding.boarding.BoardingScenes;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("superbwarfare_boarding")
public final class BoardingMod {
    public BoardingMod(net.neoforged.bus.api.IEventBus bus) {
        new com.kltyton.sortie.Sortie(bus);
        com.kltyton.superbwarfareboarding.boarding.BoardingClips.register();
        if (com.kltyton.sortie.Platform.present("ywzj_vehicle")) {
            NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) ->
                    com.kltyton.sortie.hangar.LimitlessBoarding.shutdown(event.getServer()));
        }
        if (!com.kltyton.sortie.Platform.present("superbwarfare")) return;
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> BoardingScenes.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> BoardingScenes.shutdown(event.getServer()));
    }
}
