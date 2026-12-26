package com.kltyton.sortie.client;

import net.minecraft.world.entity.Entity;


import com.kltyton.sortie.*;
import com.kltyton.sortie.hangar.*;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

public final class FlightClient {
    private static final Minecraft MC=Minecraft.getInstance();
    private static KeyMapping key(String name,int code){return new KeyMapping("key.sortie."+name,code,"key.categories.sortie");}
    public static final KeyMapping[] KEYS={key("skip",GLFW.GLFW_KEY_K)};
    private record Models(long rev,Entity[] vehicles){}
    private static final Map<Hangar,Models> view=new WeakHashMap<>();
    private static CompoundTag lastMenu;
    private static BlockPos pickCenter;
    private static long pickExpiry, pickRevision;
    private static ClientLevel pickLevel;
    private static void clearPick(){pickCenter=null;pickLevel=null;}

    private static boolean taxi;
    private static int timeout,boarding;
    private static DeckMusic inTransit;
    private static boolean savedGui;
    static DeckMusic music(){return inTransit==null?new DeckMusic():inTransit;}
    static boolean retained(DeckMusic music){return music==inTransit;}
    private static void reveal(){
        if(boarding>0){MC.options.hideGui=savedGui;boarding=0;}
    }
    private static void finish(){
        reveal();taxi=false;lastMenu=null;
        if(inTransit!=null){inTransit.stop();inTransit=null;}
        GroundCrew.end();
    }
    public static void receive(CompoundTag n){
        if(MC.level==null||n==null)return;
        if(n.contains("pickVehicle")){
            pickCenter=BlockPos.of(n.getLong("pickVehicle"));
            pickRevision=n.getLong("rev");
            pickExpiry=n.getLong("expiry");
            pickLevel=MC.level;
            return;
        }
        if(n.hasUUID("service")){ServiceCrew.receive(n);return;}
        if(n.contains("blueprint")){Blueprint.receive(n);return;}
        if(n.contains("boarding")){
            if(MC.screen instanceof HangarScreen h&&h.base.asLong()==n.getLong("boarding")){
                inTransit=h.music;
                MC.setScreen(null);
                savedGui=MC.options.hideGui;MC.options.hideGui=true;boarding=430;
                GroundCrew.say(5);
            }
            return;
        }
        if(n.contains("notice")){
            if(MC.screen instanceof HangarScreen s)s.notice(n.getString("notice"));
        }else if(n.contains("depart")){
            ServiceCrew.restore();
            reveal();taxi=n.getBoolean("depart");timeout=0;
            if(taxi)GroundCrew.launch();
            if(MC.screen instanceof HangarScreen s){
                if(taxi)s.depart();else MC.setScreen(null);
            }
            if(!taxi){
                boolean handedOver=inTransit!=null&&MC.player!=null&&MC.player.isPassenger();
                finish();
                if(handedOver)GroundCrew.say(7);
            }
        }else if(n.getBoolean("view")){
            clearPick();
            lastMenu=new CompoundTag();
            lastMenu.putLong("pos",n.getLong("pos"));
            lastMenu.putBoolean("taxiView",true);
            if(MC.screen instanceof HangarScreen s&&s.base.equals(BlockPos.of(n.getLong("pos"))))s.update(n);
            else MC.setScreen(new DeckScreen(n));
        }
    }
    public static void tick(){
        if(pickCenter!=null && (MC.level!=pickLevel||MC.player==null||!MC.player.isAlive()
                ||MC.level.getGameTime()>pickExpiry))clearPick();
        GlassTexture.view();
        ServiceCrew.tick();
        GroundCrew.pump();
        if(MC.level==null||MC.player==null){view.clear();Hangar.VISIBLE.clear();Scene.clear();Blueprint.reset();finish();return;}
        if(boarding>0){
            if(boarding==1||!MC.player.isAlive())finish();
            else{boarding--;MC.options.hideGui=true;}
        }
        if(inTransit!=null)inTransit.tick();
        if(taxi&&Vehicles.isVehicle(MC.player.getVehicle()))Departure.levelTow(MC.player.getVehicle());
        // Some vehicle seat implementations close the client container when boarding.
        if(taxi&&lastMenu!=null){
            timeout++;
            if(timeout>610||timeout>45&&!MC.player.isPassenger())finish();
            else if(MC.screen==null&&Vehicles.isVehicle(MC.player.getVehicle())){
                var s=new DeckScreen(lastMenu);
                MC.setScreen(s);
            }
        }
        Hangar.VISIBLE.removeIf(h->h.getLevel()!=MC.level||h.isRemoved());
        for(var h:Hangar.VISIBLE){
            if(h.getBlockPos().distSqr(MC.player.blockPosition())>16384)continue;
            if(view.containsKey(h)&&view.get(h).rev==h.revision)continue;
            Entity[] models=new Entity[4];
            for(int i=0;i<4;i++)if(h.publicBoxes[i]!=null)
                models[i]=Vehicles.create(MC.level,h.publicBoxes[i],h.getBlockPos(),h.bays[i]);
            view.put(h,new Models(h.revision,models));
        }
        while(KEYS[0].consumeClick())if(taxi)skip();
    }
    static void skip(){finish();Network.send(new Action(BlockPos.ZERO,0,Action.SKIP,0,0,0));}
    public static boolean board(){
        if(MC.player==null||MC.screen!=null||MC.player.isPassenger())return false;
        if(pickCenter!=null&&MC.player.getMainHandItem().is(Items.STICK)
                && MC.hitResult instanceof EntityHitResult hit && Vehicles.isVehicle(hit.getEntity())){
            Network.send(new Action(pickCenter,pickRevision,Action.CAPTURE,0,0,hit.getEntity().getId()));
            clearPick();return true;
        }
        if(!MC.player.getMainHandItem().isEmpty())return false;
        Vec3 start=MC.player.getEyePosition(),end=MC.player.pick(5,1,false).getLocation();
        Action nearest=null;double dist=26;
        for(Hangar h:Hangar.VISIBLE){
            var cache=view.get(h);if(cache==null)continue;
            for(int i=0;i<4;i++){
                var v=cache.vehicles[i];if(v==null)continue;
                var box=Hangar.bounds(v);var point=box.contains(start)?start:box.clip(start,end).orElse(null);
                if(point!=null&&point.distanceToSqr(start)<dist){
                    dist=point.distanceToSqr(start);nearest=new Action(h.getBlockPos(),cache.rev,Action.BOARD,i,0,0);
                }
            }
        }
        if(nearest==null)return false;
        Network.send(nearest);return true;
    }
    // Blend the hologram over the completed level. Deferred shaders otherwise
    // write the preview into the opaque geometry pass, losing its opacity.
    public static void guides(PoseStack pose,Camera camera){
        if(MC.level==null||MC.player==null)return;
        Canopy.finish(pose,MC.renderBuffers().bufferSource(),camera.getPosition());
        Blueprint.draw(pose,MC.renderBuffers().bufferSource(),camera.getPosition());
    }
    public static void draw(PoseStack pose,Camera camera,float partial){
        if(MC.level==null||MC.player==null)return;
        var source=MC.renderBuffers().bufferSource();
        PreviewSurfaces.begin();
        Canopy.begin();
        if(Canopy.enabled())for(var v:MC.level.entitiesForRendering())
            if(v.distanceToSqr(camera.getPosition())<120*120)Canopy.submit(v,partial,false);
        Scene scene=new Scene(pose,source,camera.getPosition(),partial);
        var menu=MC.screen instanceof HangarScreen h?h:null;
        for(var h:Hangar.VISIBLE){
            scene.builders(h);
            scene.doors(h.doors);
            if(h.workStage>=0)continue;
            if(menu!=null&&menu.base.equals(h.getBlockPos()))continue;
            var cache=view.get(h);if(cache==null)continue;
            for(var v:cache.vehicles)if(v!=null&&v.distanceToSqr(camera.getPosition())<16384)scene.parked(v,0,0,false);
        }
        if(menu!=null)menu.drawScene(scene);
        ServiceCrew.draw(scene);
    }
}
