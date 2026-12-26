package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.hangar.CrewAssignment;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.LoggerFactory;

/** Local skin catalog. IDs identify pixels, never a directory index or a server-provided filename. */
final class PilotSkins {
    private PilotSkins(){}
    private record Skin(Path file,long stamp,long length,int id){}
    private static final Map<Integer,Skin> SKINS=new LinkedHashMap<>();
    private static final Map<Integer,ResourceLocation> TEXTURES=new HashMap<>();
    private static boolean loaded;
    static BufferedImage read(Path file)throws IOException{
        if(Files.size(file)>2*1024*1024)throw new IOException("Skin exceeds 2 MiB");
        var image=SquadronCard.read(file);
        int size=image.getWidth();
        if(size<64||size>512||size%64!=0||image.getHeight()!=size)throw new IOException("Use a square 64x64 skin or an HD multiple");
        return image;
    }
    static void refresh(){
        var dir=TeamFiles.SKINS.folder;
        try{
            Files.createDirectories(dir);
            var old=new HashMap<Path,Skin>();
            for(var s:SKINS.values())old.put(s.file,s);
            try(var paths=Files.list(dir)){
                var files=paths.filter(TeamFiles.SKINS::accepts).sorted().toList();
                SKINS.clear();
                for(var f:files)try{
                    long stamp=Files.getLastModifiedTime(f).toMillis(),length=Files.size(f);
                    Skin skin=old.get(f);
                    if(skin==null||skin.stamp!=stamp||skin.length!=length){
                        read(f);
                        var crc=new CRC32();
                        crc.update(Files.readAllBytes(f));
                        int id=CrewAssignment.CUSTOM|((int)crc.getValue()&(CrewAssignment.CUSTOM-1));
                        skin=new Skin(f,stamp,length,id);
                    }
                    SKINS.putIfAbsent(skin.id,skin);
                }catch(IOException|RuntimeException e){LoggerFactory.getLogger("sortie").warn("Invalid pilot skin {}",f.getFileName(),e);}
                TEXTURES.entrySet().removeIf(entry->{
                    if(SKINS.containsKey(entry.getKey()))return false;
                    Minecraft.getInstance().getTextureManager().release(entry.getValue());
                    return true;
                });
                loaded=true;
            }
        }catch(IOException e){LoggerFactory.getLogger("sortie").warn("Pilot skins",e);}
    }
    static int id(Path file)throws IOException{
        for(var skin:SKINS.values())if(file.equals(skin.file)||Files.mismatch(file,skin.file)==-1)return skin.id;
        throw new IOException("Missing skin");
    }
    static String name(int id){
        var skin=SKINS.get(id);
        if(skin==null)return null;
        String name=skin.file.getFileName().toString();
        return name.substring(0,name.length()-4);
    }
    static List<Integer> choices(){
        var list=new ArrayList<Integer>();
        for(int i=0;i<CrewAssignment.SKINS;i++)list.add(i);
        list.addAll(SKINS.keySet());
        return List.copyOf(list);
    }
    static ResourceLocation texture(int id){
        if(!loaded)refresh();
        var skin=SKINS.get(id);
        if(skin==null)return null;
        if(TEXTURES.containsKey(id))return TEXTURES.get(id);
        try{
            var png=read(skin.file);
            int w=png.getWidth();
            var texture=new DynamicTexture(w,w,false);
            var image=Objects.requireNonNull(texture.getPixels());
            for(int y=0;y<w;y++)for(int x=0;x<w;x++){
                int c=png.getRGB(x,y);
                image.setPixelRGBA(x,y,(c&0xff00ff00)|((c&255)<<16)|((c>>16)&255));
            }
            var key=Platform.id("sortie","pilot/"+Integer.toHexString(id));
            Minecraft.getInstance().getTextureManager().register(key,texture);
            texture.upload();
            TEXTURES.put(id,key);
            return key;
        }catch(IOException ex){
            SKINS.remove(id);
            LoggerFactory.getLogger("sortie").warn("Could not load pilot skin",ex);
            return null;
        }
    }
}
