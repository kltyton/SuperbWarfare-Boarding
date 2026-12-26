package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Platform;
import com.github.tartaricacid.netmusic.item.ItemMusicCD;
import net.minecraft.world.item.ItemStack;

/** Both loaders, both inventories. Keep the optional API out of class loading on vanilla-only servers. */
public final class Discs {
    private Discs(){}
    private static final boolean CLOUD=Platform.present("netmusic");
    public static boolean cloud(ItemStack stack){return CLOUD && NetMusic.isRecord(stack);}
    public static boolean accepts(ItemStack stack){
        return !stack.isEmpty() && (Platform.disc(stack)||cloud(stack));
    }
    public static String title(ItemStack stack){
        if(cloud(stack)){
            String title=NetMusic.title(stack);
            if(title!=null&&!title.isBlank())return title;
        }
        String key=stack.getDescriptionId()+".desc";
        var label=net.minecraft.network.chat.Component.translatable(key).getString();
        return !label.equals(key)?label:stack.getHoverName().getString();
    }
    static ItemStack playback(ItemStack item){
        if(item.isEmpty())return ItemStack.EMPTY;
        var copy=new ItemStack(item.getItem());
        return cloud(item)?NetMusic.playback(item,copy):copy;
    }
    private static final class NetMusic {
        static ItemStack playback(ItemStack item,ItemStack copy){
            var info=ItemMusicCD.getSongInfo(item);
            if(info==null||info.songUrl==null||info.songUrl.length()>2048)return ItemStack.EMPTY;
            return ItemMusicCD.setSongInfo(new ItemMusicCD.SongInfo(info.songUrl,"",info.songTime,false),copy);
        }
        static boolean isRecord(ItemStack s){return s.getItem() instanceof ItemMusicCD;}
        static String title(ItemStack s){
            var info=ItemMusicCD.getSongInfo(s);
            return info==null?null:info.songName;
        }
    }
}
