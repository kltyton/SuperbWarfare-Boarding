package com.kltyton.sortie.voice;

import com.kltyton.sortie.*;
import com.kltyton.sortie.client.Actor;
import com.kltyton.sortie.client.Pilot;
import com.kltyton.sortie.client.HangarScreen;
import com.kltyton.sortie.hangar.CrewAssignment;
import net.minecraft.client.resources.sounds.SoundInstance;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

public final class RadioHud {
    private static final Map<UUID,Actor> models=new HashMap<>();
    private static final List<UUID> speakers=new ArrayList<>();
    private record Transmission(Pilot actor,String name,SoundInstance sound,long start){}
    private static Transmission wing;
    public static void speak(CrewAssignment crew,int seat,SoundInstance sound){
        var mc=Minecraft.getInstance();
        if(mc.level==null||sound==null||!crew.enabled())return;
        var profile=new GameProfile(new UUID(0x416972626f726e65L,seat+1),"Wing0"+(seat+1));
        wing=new Transmission(new Pilot(mc.level,profile,crew),crew.call(seat),sound,System.nanoTime());
    }
    public static void stop(SoundInstance sound){
        if(wing!=null&&wing.sound==sound)wing=null;
    }
    public static void tick(){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.getConnection()==null){
            wing=null;models.clear();speakers.clear();Signals.players=Map.of();Signals.channels.clear();return;
        }
        if(wing!=null&&(wing.actor.level()!=mc.level||System.nanoTime()-wing.start>180_000_000L
                &&!mc.getSoundManager().isActive(wing.sound)))wing=null;
        var distances=new HashMap<UUID,Float>();
        for(var info:mc.getConnection().getOnlinePlayers()){
            UUID id=info.getProfile().getId();
            if(id.equals(mc.player.getUUID()))continue;
            var other=mc.level.getPlayerByUUID(id);
            distances.put(id,other==null?-1:mc.player.distanceTo(other));
        }
        Signals.players=Map.copyOf(distances);
        long now=System.nanoTime();
        Signals.channels.entrySet().removeIf(e->!distances.containsKey(e.getKey())||now-e.getValue().last>3_000_000_000L);
        speakers.removeIf(id->!Signals.channels.containsKey(id)||now-Signals.channels.get(id).last>560_000_000L);
        Signals.channels.forEach((id,c)->{if(now-c.last<300_000_000L&&!speakers.contains(id))speakers.add(id);});
        if(speakers.size()>1&&now-Signals.channels.get(speakers.get(0)).last>310_000_000L)
            speakers.sort(Comparator.comparingLong(id->-Signals.channels.get(id).last));
        models.keySet().retainAll(speakers);
    }
    public static void render(GuiGraphics g){
        if(!(Minecraft.getInstance().screen instanceof HangarScreen))overlay(g);
    }
    public static void overlay(GuiGraphics g){
        var mc=Minecraft.getInstance();
        if(!Settings.portrait||mc.level==null||mc.getConnection()==null)return;
        int offset=wing==null?0:1;
        for(int n=0;n<Math.min(4,speakers.size()+offset);n++){
            Actor actor;
            String name;
            UUID id;
            float strength=0;
            long last;
            if(n<offset){
                actor=wing.actor;name=wing.name;id=actor.getUUID();last=System.nanoTime();
                double phase=(last-wing.start)*1e-8;
                actor.orient(157,171+(float)Math.sin(phase*.72)*3,-3+(float)Math.sin(phase*1.9)*2);
                if(Settings.distortion)strength=.1f;
            }else{
                id=speakers.get(n-offset);
                var info=mc.getConnection().getPlayerInfo(id);
                var channel=Signals.channels.get(id);
                if(info==null||channel==null)continue;
                last=channel.last;
                name=info.getProfile().getName();
                actor=models.get(id);
                if(actor==null||actor.level()!=mc.level){
                    actor=new Actor(mc.level,info.getProfile());actor.orient(157,171,-3);models.put(id,actor);
                }
                if(Settings.distortion)strength=Signals.range(Signals.players.getOrDefault(id,-1f));
            }
            // Size in viewport proportions, independent of the GUI scale. Leave
            // room for the entire name and a row of secondary transmitters.
            int main=Math.max(22,Math.min(g.guiWidth()/10,Math.round(g.guiHeight()*.164f)));
            int thumb=Math.max(15,Math.round(main*.58f));
            int w=n==0?main:thumb,h=Math.round(w*1.23f);
            int x=g.guiWidth()-w-Math.max(5,g.guiWidth()/32);
            int y=Math.max(5,g.guiHeight()/16)+(n==0?0:Math.round(main*1.23f)+4+(n-1)*(Math.round(thumb*1.23f)+3));
            if(y+h>=g.guiHeight())break;
            long t=System.nanoTime()/50_000_000L;
            var rng=new Random(t^id.hashCode());
            int strip=Math.max(5,Math.min(11,h/6));
            int image=h-strip;
            g.fill(x-1,y-1,x+w+1,y+h+1,0xec6ee7a3);
            g.fill(x,y,x+w,y+h,0xfa031c17);
            g.flush();
            int cut=2+rng.nextInt(Math.max(1,image-7));
            int bands=strength>.05?3:1;
            for(int b=0;b<bands;b++){
                int top=b==0?0:b==1?cut:cut+3;
                int end=bands==1||b==2?image:b==0?cut:cut+3;
                int shift=b==1?Math.round((rng.nextFloat()-.5f)*strength*w*.28f):0;
                g.enableScissor(x,y+top,x+w,y+end);
                try{
                    ClientHooks.portrait(g,x+w/2+shift,y+Math.round(w*2.07f),Math.round(w*1.04f),actor);
                    g.flush();
                }finally{g.disableScissor();}
            }
            // InventoryScreen draws the player on a raised depth plane. Submit
            // phosphor, scan and lettering above it in a separate flushed batch.
            g.pose().pushPose();
            try{
                g.pose().translate(0,0,1800);
                g.fill(x,y,x+w,y+image,0x88046942);
                if(Settings.distortion){
                    for(int row=0;row<image;row+=3)g.fill(x,y+row,x+w,y+row+1,0x51021e18);
                    for(int i=0;i<w*(.32+strength*2.2);i++){
                        int xx=x+rng.nextInt(w),yy=y+rng.nextInt(image);
                        g.fill(xx,yy,Math.min(x+w,xx+1+(int)(strength*rng.nextInt(5))),yy+1,0x66abffcb);
                    }
                    int sweep=y+(int)(t%image);g.fill(x,sweep,x+w,sweep+1,0x5548ff98);
                }
                g.fill(x,y+image,x+w,y+h,0xff03251c);
                float scale=Math.min((strip-1)/9f,(w-3f)/Math.max(1,mc.font.width(name)));
                g.pose().pushPose();
                g.pose().translate(x+(w-mc.font.width(name)*scale)*.5f,y+image+(strip-8*scale)*.5f,2);
                g.pose().scale(scale,scale,1);
                g.drawString(mc.font,name,0,0,0xffb2ffcc,false);
                g.pose().popPose();
                int fade=(int)Mth.clamp((System.nanoTime()-last-310_000_000L)/1_000_000L,0L,240L);
                if(fade>0)g.fill(x,y,x+w,y+h,(fade<<24)|0x031c13);
                g.flush();
            }finally{g.pose().popPose();}
        }
    }
}
