package com.kltyton.sortie.client;

import com.kltyton.sortie.Settings;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import org.slf4j.LoggerFactory;

/** The emblem and music belong to this player, never to a server-supplied file path. */
final class SquadronCard {
    private static final Path DIR=Settings.FOLDER.resolve("emblems");
    private final Path file;
    private final List<Mark> marks=new ArrayList<>();
    private final Properties options=new Properties();
    private record Mark(String key,String text,ItemStack item,Path file){}
    private int badge;
    private BufferedImage png;
    private boolean failed;
    String name,theme,signature,caption;
    static String clean(String input,int length){
        String value=input.replaceAll("[\\p{C}§]","");
        return value.codePointCount(0,value.length())>length?value.substring(0,value.offsetByCodePoints(0,length)):value;
    }
    SquadronCard(boolean editor){
        var player=Minecraft.getInstance().player;
        file=Settings.FOLDER.resolve("squadrons").resolve(player.getUUID()+".properties");
        try{
            Files.createDirectories(DIR);
            Files.createDirectories(file.getParent());
            SquadronProfile.load(file,options);
        }catch(IOException|IllegalArgumentException e){warn(e);}
        name=clean(options.getProperty("name","ECHO"),28);
        signature=clean(options.getProperty("signature","{pilot}"),32);
        caption=clean(options.getProperty("caption","{count}   {status}"),64);
        theme=options.getProperty("theme","Shadow22.ogg");
        String chosen=options.getProperty("badge","");
        addItem(Items.PHANTOM_MEMBRANE.getDefaultInstance());
        addItem(Items.FEATHER.getDefaultInstance());
        addItem(Items.COMPASS.getDefaultInstance());
        if(editor)for(int i=0;i<player.getInventory().getContainerSize();i++)addItem(player.getInventory().getItem(i));
        if(chosen.startsWith("item:")){
            var id=ResourceLocation.tryParse(chosen.substring(5));
            if(id!=null)BuiltInRegistries.ITEM.getOptional(id).ifPresent(i->addItem(i.getDefaultInstance()));
        }
        try(var files=Files.list(DIR)){
            files.filter(SquadronCard::isPng).sorted().forEach(this::addPng);
        }catch(IOException e){warn(e);}
        for(int i=0;i<marks.size();i++)if(marks.get(i).key.equals(chosen)){badge=i;break;}
        change(0);
    }
    private static void warn(Exception e){LoggerFactory.getLogger("sortie").warn("Squadron profile",e);}
    private static boolean isPng(Path p){
        return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png");
    }
    private void addItem(ItemStack item){
        if(item.isEmpty())return;
        String key="item:"+BuiltInRegistries.ITEM.getKey(item.getItem());
        if(marks.stream().noneMatch(m->m.key.equals(key)))
            marks.add(new Mark(key,item.getHoverName().getString(),item.copy(),null));
    }
    private void addPng(Path p){
        String fileName=p.getFileName().toString();
        marks.add(new Mark("png:"+fileName,fileName,ItemStack.EMPTY,p));
    }
    static BufferedImage read(Path p)throws IOException{
        if(!isPng(p)||Files.size(p)>8388608)throw new IOException("PNG exceeds 8 MiB or is not a file");
        try(var in=ImageIO.createImageInputStream(p.toFile())){
            if(in==null)throw new IOException("Unreadable PNG");
            var reader=ImageIO.getImageReadersByFormatName("PNG").next();
            try{
                reader.setInput(in,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<1||h<1||w>2048||h>2048)throw new IOException("PNG exceeds 2048px");
                return reader.read(0);
            }finally{reader.dispose();}
        }
    }
    void refresh(Path select){
        String key=select==null?marks.get(badge).key:"png:"+select.getFileName();
        marks.removeIf(m->m.file!=null);
        try(var files=Files.list(DIR)){
            files.filter(SquadronCard::isPng).sorted().forEach(this::addPng);
        }catch(IOException e){warn(e);}
        badge=0;
        for(int i=0;i<marks.size();i++)if(marks.get(i).key.equals(key)){badge=i;break;}
        change(0);
    }
    void change(int step){
        badge=Math.floorMod(badge+step,marks.size());
        png=null;failed=false;
        Path p=marks.get(badge).file;
        if(p!=null)try{png=read(p);}catch(IOException e){failed=true;warn(e);}
    }
    int badge(){return badge;}
    int size(){return marks.size();}
    String markName(int index){return marks.get(index).text;}
    void select(int index){if(index!=badge)change(index-badge);}
    String badgeName(){return marks.get(badge).text;}
    boolean failed(){return failed;}
    boolean save(){
        if(failed)return false;
        try{
            SquadronProfile.save(file,options,name,signature,caption,theme,marks.get(badge).key);
            return true;
        }catch(IOException e){warn(e);return false;}
    }
    void title(FlightOverlay hud,int x,int y,int count,String lead){
        title(hud,x,y,count,lead,false);
    }
    void entryTitle(FlightOverlay hud,int x,int y,int count,String lead){
        title(hud,x,y,count,lead,true);
    }
    private void title(FlightOverlay hud,int x,int y,int count,String lead,boolean cinematic){
        int emblemSize=cinematic?136:132;
        if(png!=null)hud.emblem(png,x,y,emblemSize);
        int left=x+(cinematic?154:148);
        int size=cinematic?72:74;
        int width=cinematic?930:900;
        while(size>22&&hud.width(name,size)>width)size-=2;
        String by=expand(signature,lead,count),line=expand(caption,lead,count);
        String sub=by.isBlank()?line:line.isBlank()?by:by+"    /    "+line;
        int ruleWidth=0;
        if(!name.isBlank()){
            String heading=hud.trim(name,size,width);
            ruleWidth=Math.max(ruleWidth,hud.width(heading,size));
            int baseline=y+(sub.isBlank()?92:78);
            if(cinematic){
                // Crisp Ace Combat 8 layered soft shadow, zero opaque backdrop rectangle
                hud.text(heading,left+3,baseline+4,size,0x78040d16);
                hud.text(heading,left+1,baseline+2,size,0xb0040d16);
                hud.text(heading,left,baseline,size,0xfff8fcff);
            }else{
                hud.text(heading,left+1,baseline+2,size,0x8c0c1a28);
                hud.text(heading,left,baseline,size,0xfff2f6fa);
            }
        }
        int small=cinematic?20:22;
        while(small>9&&hud.width(sub,small)>width)--small;
        if(!sub.isBlank()){
            String detail=hud.trim(sub,small,width);
            ruleWidth=Math.max(ruleWidth,hud.width(detail,small));
            int baseline=y+(name.isBlank()?74:(cinematic?115:112));
            if(cinematic){
                if(!name.isBlank()){
                    int bar=Math.max(180,Math.min(width,ruleWidth));
                    hud.rect(left+1,y+90,bar,2,0x66040d16);
                    hud.rect(left,y+89,bar,2,0xa0e4f4ff);
                    hud.rect(left,y+89,Math.min(72,bar),2,0xf08de2ff);
                }
                hud.text(detail,left+4,baseline+3,small,0x88040d16);
                hud.text(detail,left+2,baseline+1,small,0xc0040d16);
                hud.text(detail,left+1,baseline,small,0xffeff7fd);
            }else{
                hud.text(detail,left+4,baseline+2,small,0xbc0c1a28);
                hud.text(detail,left+3,baseline,small,0xffe3edf5);
            }
        }
    }
    private static String expand(String value,String lead,int count){
        return value.replace("{pilot}",lead.toUpperCase(Locale.ROOT)).replace("{count}","0"+count)
                .replace("{status}",count>1?"IN FORMATION":"SOLO");
    }
    void item(GuiGraphics g,int w,int h,int x,int y){
        var icon=marks.get(badge).item;
        if(icon.isEmpty())return;
        float scale=Math.min(w/1280f,h/720f)*7.5f;
        var pose=g.pose();
        pose.pushPose();pose.translate((x+66)*w/1280f-8*scale,(y+66)*h/720f-8*scale,0);
        pose.scale(scale,scale,1);g.renderItem(icon,0,0);g.flush();pose.popPose();
    }
}
