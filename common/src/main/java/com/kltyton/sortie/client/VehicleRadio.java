package com.kltyton.sortie.client;

import com.kltyton.sortie.Network;
import com.kltyton.sortie.Platform;
import com.kltyton.sortie.hangar.Action;
import com.kltyton.sortie.hangar.Vehicles;
import com.kltyton.sortie.voice.RadioFeed;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.kltyton.sortie.hangar.Discs;
import java.util.ArrayList;
import java.util.List;

/** Playback belongs to the local player. A ride merely permits playback and scopes broadcast consent. */
public final class VehicleRadio {
    private VehicleRadio(){}
    private static Entity ride;
    private static Player listener;
    static DeckMusic player;
    private static final Minecraft MC=Minecraft.getInstance();
    static boolean owns(ItemStack item){
        if(listener==null||listener!=MC.player||item.isEmpty())return false;
        var bag=listener.getInventory();
        for(int i=0;i<bag.getContainerSize();i++){
            var stack=bag.getItem(i);
            if(!stack.isEmpty()&&Platform.same(stack,item))return true;
        }
        return false;
    }
    static List<ItemStack> records(){
        List<ItemStack> result=new ArrayList<>();
        if(listener!=null&&listener==MC.player){
            var inventory=listener.getInventory();
            for(int slot=0;slot<inventory.getContainerSize();slot++){
                var stack=inventory.getItem(slot);
                if(Discs.accepts(stack)&&result.stream().noneMatch(s->Platform.same(s,stack)))
                    result.add(stack.copyWithCount(1));
            }
        }
        return result;
    }
    static void tick(){
        var who=MC.level==null||MC.player==null||!MC.player.isAlive()?null:MC.player;
        var v=who==null?null:who.getVehicle();
        if(v!=null&&(v.isRemoved()||!Vehicles.isVehicle(v)))v=null;
        if(listener!=who||ride!=v){
            RadioFeed.share(false);
            if(listener!=who)FlightDirector.stopSong(false);
            if(listener!=who||v==null){
                if(player!=null)player.stop();
                player=null;
            }
            listener=who;ride=v;
            if(MC.screen instanceof CockpitPanel)MC.setScreen(null);
        }
        if(player!=null){
            player.validateDisc();
            player.tick();
        }
        DeckMusic station=FlightDirector.station();
        if(RadioFeed.sharing()&&(ride==null||station==null||!station.shareable()||!RadioFeed.ready()||MC.isPaused()))
            RadioFeed.share(false);
    }
    public static void open(boolean orders){
        if(MC.screen!=null||ride==null||!Vehicles.isVehicle(ride))return;
        if(player==null)player=new DeckMusic(true);
        else if(!orders)player.reload();
        MC.setScreen(new CockpitScreen(orders));
    }
    static void order(int mode,int bay){Network.send(new Action(BlockPos.ZERO,0,Action.ORDER,mode,bay,0));}
    static boolean installed(){return Platform.present("voicechat");}
}
