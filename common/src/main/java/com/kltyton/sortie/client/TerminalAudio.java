package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.Hangar;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Tile playback survives menu replacement. The radio and flight theme own separate streams. */
final class TerminalAudio {
    private static final Minecraft MC=Minecraft.getInstance();
    private static final Map<BlockPos,Source> sources=new HashMap<>();
    private static ClientLevel world;
    private static final class Source {
        final DeckMusic deck=new DeckMusic();
        String request="";
        int grace;
        long lastRevision=-1;
        String key="";
    }
    private static void bind(){
        if(world==MC.level&&MC.player!=null)return;
        for(var s:sources.values())s.deck.stop();
        sources.clear();world=MC.level;
    }
    static DeckMusic get(BlockPos pos){
        bind();
        return sources.computeIfAbsent(pos.immutable(),k->new Source()).deck;
    }
    static void waitForSync(BlockPos pos,String id){
        var s=sources.get(pos);
        if(s!=null){s.request=id;s.grace=60;s.lastRevision=-1;}
    }
    static void tick(DeckMusic transit){
        bind();
        if(world==null||MC.player==null)return;
        Vec3 listener=MC.player.position();
        for(var h:Hangar.VISIBLE){
            if(h.isRemoved()||h.getLevel()!=world||h.track().isEmpty()||h.track().equals("off"))continue;
            if(listener.closerThan(Vec3.atCenterOf(h.getBlockPos()),64))get(h.getBlockPos());
        }
        sources.entrySet().removeIf(entry->{
            var pos=entry.getKey();
            var s=entry.getValue();
            boolean foreground=s.deck==transit||MC.screen instanceof HangarScreen screen&&screen.music==s.deck;
            double distance=foreground?0:listener.distanceTo(Vec3.atCenterOf(pos));
            if(distance>=64||!world.hasChunkAt(pos)||!(world.getBlockEntity(pos) instanceof Hangar h)||h.isRemoved()){
                s.deck.stop();return true;
            }
            if(s.grace>0&&(s.request.equals(h.track())||--s.grace==0))s.grace=0;
            if(s.grace==0&&(s.lastRevision!=h.revision||!s.key.equals(h.track()))){
                s.key=h.track();s.lastRevision=h.revision;
                s.deck.station(s.key,h.disc());
            }
            s.deck.distance(distance);
            s.deck.tick();
            return false;
        });
    }
}
