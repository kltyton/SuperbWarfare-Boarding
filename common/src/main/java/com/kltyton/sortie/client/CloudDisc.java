package com.kltyton.sortie.client;

import com.github.tartaricacid.netmusic.item.ItemMusicCD;
import com.github.tartaricacid.netmusic.client.audio.NetMusicSound;
import java.net.*;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

final class CloudDisc extends NetMusicSound {
    private int remaining;
    private CloudDisc(URL url,int seconds,float gain){
        super(BlockPos.ZERO,url,seconds,null);
        attenuation=Attenuation.NONE;relative=true;volume=gain;
        remaining=20*Math.max(1,Math.min(86400,seconds))+50;
    }
    static SoundInstance open(ItemStack item,float gain){
        var info=ItemMusicCD.getSongInfo(item);
        if(info==null||info.songUrl==null)return null;
        try{
            var uri=URI.create(info.songUrl);
            if(!"https".equalsIgnoreCase(uri.getScheme())||!"music.163.com".equalsIgnoreCase(uri.getHost())||uri.getUserInfo()!=null)return null;
            return new CloudDisc(uri.toURL(),info.songTime,gain);
        }catch(IllegalArgumentException|MalformedURLException bad){return null;}
    }
    static void level(SoundInstance sound,float volume){if(sound instanceof CloudDisc cloud)cloud.volume=volume;}
    @Override public void tick(){if(--remaining<=0)stop();}
}
