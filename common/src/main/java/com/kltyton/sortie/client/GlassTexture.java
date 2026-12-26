package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.Settings;
import com.kltyton.sortie.hangar.Vehicles;
import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;

/**
 * The source skin stays in its own mod. Load that skin through the vanilla
 * path and composite only missing glass texels, before the single upload.
 * Keeping the original texture key also keeps Iris and LumenFX map lookup.
 */
public final class GlassTexture extends SimpleTexture {
    private static final Map<String,ResourceLocation> skins=new HashMap<>();
    private static final Map<ResourceLocation,ResourceLocation> inside=new HashMap<>();
    private static Entity seated;
    private static GlassTexture interior;
    private final ResourceLocation mask;
    private GlassTexture(ResourceLocation skin,ResourceLocation mask){
        super(skin);
        this.mask=mask;
    }
    public static void reload(ResourceManager resources){
        Canopy.reload(resources);
        if(!Settings.vehiclePbr)return;
        seated=null;
        interior=null;
        skins.clear();
        inside.clear();
        var manager=Minecraft.getInstance().getTextureManager();
        // SBW 0.8.9.2 references vehicle/ in the PLZ-05 LOD descriptor
        // but ships the unmodified atlas under vehicle_lod/ on both loaders.
        var requested=Platform.id("superbwarfare","textures/bedrock/vehicle/plz_05.lod.png");
        var provided=Platform.id("superbwarfare","textures/bedrock/vehicle_lod/plz_05.lod.png");
        if(resources.getResource(requested).isEmpty()&&resources.getResource(provided).isPresent()){
            var current=manager.getTexture(requested,null);
            if(current==null||current.getClass()==SimpleTexture.class||current instanceof LodTexture)
                manager.register(requested,new LodTexture(provided));
        }else if(manager.getTexture(requested,null) instanceof LodTexture){
            manager.register(requested,new SimpleTexture(requested));
        }
        for(var mask:resources.listResources("glazing",k->k.getNamespace().equals("sortie")&&k.getPath().endsWith(".png")).keySet()){
            String name=mask.getPath().substring("glazing/".length());
            boolean extra=name.startsWith("ywzj_");
            var skin=extra?Platform.id("ywzj_vehicle","textures/entity/"+name.substring(5))
                    :Platform.id("superbwarfare","textures/bedrock/vehicle/"+name);
            if(resources.getResource(skin).isEmpty())continue;
            var old=manager.getTexture(skin,null);
            if(old!=null&&old.getClass()!=SimpleTexture.class&&!(old instanceof GlassTexture))continue;
            String id=extra?name.substring(5):name;
            String key=skin.getNamespace()+":"+id.substring(0,id.length()-4);
            // Round glazing replaces just the transparent fill. Keep all original paint.
            if(Canopy.covers(key)){
                if(old instanceof GlassTexture)manager.register(skin,new SimpleTexture(skin));
                continue;
            }
            skins.put(key,skin);
            if(!(old instanceof GlassTexture))manager.register(skin,new GlassTexture(skin,mask));
            if(Platform.present("lumenfx")){
                // LumenFX keeps its own immutable albedo per entity. Register
                // a second handle to the real source, not another model pass.
                var original=Platform.id("sortie","interior/"+name);
                manager.register(original,new SimpleTexture(skin));
                inside.put(skin,original);
            }
        }
    }
    private static final class LodTexture extends SimpleTexture {
        LodTexture(ResourceLocation source){super(source);}
    }
    /** Select only the pilot's unmodified skin. Wingmen of the same type
     * keep their own active LumenFX bindings, including during an F5 change. */
    public static ResourceLocation select(int entityId,ResourceLocation base,ResourceLocation resolved){
        if(!Settings.vehiclePbr||base==null||!inside.containsKey(base))return resolved;
        var mc=Minecraft.getInstance();
        var player=mc.player;
        return player!=null&&mc.getCameraEntity()==player&&mc.options.getCameraType().isFirstPerson()
                &&player.getVehicle()!=null&&player.getVehicle().getId()==entityId?inside.get(base):resolved;
    }
    // Plain LabPBR renderers have no per-entity slot cache. Restore the
    // source texels on a seat or camera transition only.
    static void view(){
        if(!Settings.vehiclePbr||!inside.isEmpty())return;
        var mc=Minecraft.getInstance();
        var rider=mc.player;
        var vehicle=rider!=null&&mc.getCameraEntity()==rider&&mc.options.getCameraType().isFirstPerson()
                ?rider.getVehicle():null;
        if(seated==vehicle)return;
        seated=vehicle;
        ResourceLocation key=vehicle!=null&&Vehicles.isVehicle(vehicle)?skins.get(Vehicles.key(vehicle)):null;
        var texture=key==null?null:mc.getTextureManager().getTexture(key,null);
        var next=texture instanceof GlassTexture glass?glass:null;
        if(interior==next)return;
        var former=interior;
        interior=next;
        if(former!=null&&mc.getTextureManager().getTexture(former.location,null)==former)former.refresh(mc);
        if(next!=null)next.refresh(mc);
    }
    private void refresh(Minecraft mc){
        try{load(mc.getResourceManager());}
        catch(IOException e){LogUtils.getLogger().warn("Cannot refresh glazing on {}",location,e);}
    }
    @Override protected TextureImage getTextureImage(ResourceManager resources){
        var image=super.getTextureImage(resources);
        if(interior==this)return image;
        var patch=resources.getResource(mask);
        if(patch.isEmpty()||!Settings.vehiclePbr)return image;
        try(var stream=patch.get().open();var lens=NativeImage.read(stream)){
            var skin=image.getImage();
            int w=skin.getWidth(),h=skin.getHeight();
            if(w!=lens.getWidth()||h!=lens.getHeight()||skin.format()!=NativeImage.Format.RGBA)return image;
            int changed=0;
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                int pixel=lens.getPixelRGBA(x,y);
                if((pixel>>>24)==0||(skin.getPixelRGBA(x,y)>>>24)!=0)continue;
                skin.setPixelRGBA(x,y,pixel);
                changed++;
            }
            LogUtils.getLogger().info("Sortie glass on {} | {} transparent texels",location,changed);
        }catch(IOException e){
            LogUtils.getLogger().warn("Cannot composite glass mask {}",mask,e);
        }
        return image;
    }
}
