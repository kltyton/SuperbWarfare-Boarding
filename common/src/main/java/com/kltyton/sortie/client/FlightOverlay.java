package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.*;
import java.awt.image.*;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.text.AttributedString;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Vector UI in reference coordinates. Repaint only when text or selection changes. */
final class FlightOverlay {
    static final int WHITE=0xf1eef3fa,INK=0xff203643,MUTED=0xffcadce5,BLUE=0xff8de2ff;
    private static final Font MONO=loadMono(),CJK=selectCjk();
    private static Font loadMono(){
        try(var stream=FlightOverlay.class.getResourceAsStream("/assets/sortie/type/ibmplexmono-regular.ttf")){
            return Font.createFont(Font.TRUETYPE_FONT,Objects.requireNonNull(stream));
        }catch(IOException|FontFormatException ex){throw new IllegalStateException(ex);}
    }
    private static Font selectCjk(){
        for(String family:new String[]{"Microsoft YaHei UI","Noto Sans CJK SC","Source Han Sans SC","PingFang SC","Dialog"}){
            var f=new Font(family,Font.PLAIN,16);
            if(f.canDisplay('机'))return f;
        }
        return new Font("SansSerif",Font.PLAIN,16);
    }
    private final ResourceLocation id;
    private final BufferedImage pixels;
    private final DynamicTexture texture;
    private final int w,h;
    private Graphics2D g;
    private final int referenceHeight;
    FlightOverlay(){this(false);}
    FlightOverlay(boolean caption){this(caption,caption?"dynamic/workshop_title":"dynamic/deck");}
    FlightOverlay(boolean caption,String path){
        referenceHeight=caption?90:720;
        id=Platform.id("sortie",path);
        var window=Minecraft.getInstance().getWindow();
        w=Math.max(960,Math.min(2304,window.getWidth())); h=Math.max(540,Math.min(1440,window.getHeight()))*referenceHeight/720;
        pixels=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        // The deck closes during boarding and reopens for the tow. Keep one
        // manager-owned texture across the transition, including shader passes.
        var manager=Minecraft.getInstance().getTextureManager();
        if(manager.getTexture(id,null) instanceof DynamicTexture cached&&cached.getPixels()!=null
                &&cached.getPixels().getWidth()==w&&cached.getPixels().getHeight()==h)texture=cached;
        else{
            texture=new DynamicTexture(w,h,false);
            manager.register(id,texture);
        }
    }
    void begin(){
        g=pixels.createGraphics();
        g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,w,h);
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(w/1280.,(double)h/referenceHeight);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }
    void dialScale(double aspect){
        g.translate(640,360);
        g.scale(Math.min(1280./720/aspect,1280./800),Math.min(1,aspect*720./800));
        g.translate(-640,-360);
    }
    void arc(int cx,int cy,int inner,int outer,double angle,double extent,int argb){
        double mid=(outer+inner)/2.;
        g.setColor(new Color(argb,true));
        g.setStroke(new BasicStroke(outer-inner,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
        g.draw(new java.awt.geom.Arc2D.Double(cx-mid,cy-mid,mid*2,mid*2,90-angle,-extent,java.awt.geom.Arc2D.OPEN));
    }
    void centered(String title,int cx,int y,int size,int max,int color){
        String value=trim(title,size,max);
        text(value,cx-width(value,size)/2,y,size,color);
    }
    void emblem(BufferedImage png,int x,int y,int diameter){
        double scale=(double)diameter/Math.max(png.getWidth(),png.getHeight());
        int dx=(int)(png.getWidth()*scale),dy=(int)(png.getHeight()*scale);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(png,x+(diameter-dx)/2,y+(diameter-dy)/2,dx,dy,null);
    }
    static final int TITLE_TOP=476;
    void title(GuiGraphics gui,int width,int height,float alpha,int visible){
        gui.flush();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1,1,1,alpha);
        if(visible==2){
            gui.enableScissor(0,0,width*262/1280,height);
            gui.blit(id,0,0,width,height,0f,0f,w,h,w,h);
            gui.disableScissor();
            gui.enableScissor(width*262/1280,0,width,height*(TITLE_TOP+89)/720);
        }
        if(visible==1)gui.enableScissor(0,0,width*262/1280,height);
        gui.blit(id,0,0,width,height,0f,0f,w,h,w,h);
        if(visible<3)gui.disableScissor();
        RenderSystem.setShaderColor(1,1,1,1);RenderSystem.disableBlend();
    }
    private int[] shading;
    void vignette(){
        int[] raster=((DataBufferInt)pixels.getRaster().getDataBuffer()).getData();
        if(shading!=null){
            System.arraycopy(shading,0,raster,0,raster.length);
            return;
        }
        var clear=new Color(4,13,22,0);
        for(int x:new int[]{0,1280}){
            g.setPaint(new GradientPaint(x,0,new Color(3,13,20,121),x==0?440:840,0,clear));
            g.fillRect(0,0,1280,720);
        }
        g.setPaint(new GradientPaint(0,720,new Color(8,17,26,147),0,515,clear));g.fillRect(0,515,1280,205);
        shading=raster.clone();
    }
    void rect(int x,int y,int width,int height,int color){
        g.setColor(new Color(color,true));g.fillRect(x,y,width,height);
    }
    private Font font(String s,int size){return (MONO.canDisplayUpTo(s)<0?MONO:CJK).deriveFont((float)size);}
    int width(String s,int size){return FlightLettering.supports(s)?FlightLettering.width(s,size):g.getFontMetrics(font(s,size)).stringWidth(s);}
    String trim(String s,int size,int width){
        if(width(s,size)<=width)return s;
        while(!s.isEmpty()&&width(s+"…",size)>width)s=s.substring(0,s.length()-1);
        return s+"…";
    }
    void text(String s,int x,int y,int size,int color){
        g.setColor(new Color(color,true));
        if(FlightLettering.supports(s)){FlightLettering.draw(g,s,x,y,size);return;}
        g.setFont(font(s,size));g.drawString(s,x,y);
    }
    // The reference uses a three-line paragraph above the controls. Keep
    // aircraft names in the list and let the locale decide safe line breaks.
    void briefing(String copy){
        if(copy.isBlank())return;
        boolean latin=MONO.canDisplayUpTo(copy)<0;
        var face=latin?MONO:CJK;
        g.setColor(new Color(WHITE,true));
        for(int size=14;size>=12;size--){
            var text=new AttributedString(copy);
            text.addAttribute(TextAttribute.FONT,face.deriveFont(latin?Font.PLAIN:Font.BOLD,(float)size));
            var lines=new LineBreakMeasurer(text.getIterator(),g.getFontRenderContext());
            var layout=new ArrayList<TextLayout>(3);
            int lead=copy.indexOf('。')+1;
            if(!latin&&lead>0&&lead<=30&&copy.length()>42)
                layout.add(lines.nextLayout(502,lead,false));
            while(lines.getPosition()<copy.length()&&layout.size()<3){
                if(size==12&&layout.size()==2){
                    String tail=trim(copy.substring(lines.getPosition()),size,480);
                    layout.add(new TextLayout(tail,face.deriveFont((float)size),g.getFontRenderContext()));
                    break;
                }
                layout.add(lines.nextLayout(502));
            }
            if(lines.getPosition()<copy.length()&&size>12)continue;
            int y=585;
            for(var row:layout){row.draw(g,80,y);y+=18;}
            return;
        }
    }
    void badge(int x,int y,String kind){
        boolean air=kind.equals("AIRPLANE")||kind.equals("HELICOPTER")||kind.equals("AIRSHIP");
        boolean boat=kind.equals("BOAT");
        rect(x,y,16,16,air?0xe17bd9ec:boat?0xe188dda8:0xe6e6b657);
        g.setColor(new Color(INK,true));
        if(air){
            int[] a={8,9,10,14,14,9,9,11,11,8,5,5,7,7,2,2,6,7};
            int[] b={1,2,6,10,11,9,12,13,14,13,14,13,12,9,11,10,6,2};
            var path=new Polygon(a,b,a.length);path.translate(x,y);g.fillPolygon(path);
        }else if(boat){
            g.fillRect(x+6,y+3,4,5);g.fillRect(x+4,y+6,8,2);
            g.fillPolygon(new int[]{x+1,x+15,x+12,x+4},new int[]{y+9,y+9,y+13,y+13},4);
        }else{
            g.fillRoundRect(x+1,y+9,14,4,3,3);g.fillRect(x+4,y+5,6,3);g.fillRect(x+8,y+5,7,1);
        }
    }
    void commit(){
        g.dispose(); g=null;
        var image=Objects.requireNonNull(texture.getPixels());
        int[] source=((DataBufferInt)pixels.getRaster().getDataBuffer()).getData();
        for(int y=0,i=0;y<h;y++)for(int x=0;x<w;x++){
            int argb=source[i++];
            image.setPixelRGBA(x,y,argb&0xff00ff00|(argb&255)<<16|(argb>>16)&255);
        }
        texture.upload();texture.setFilter(true,false);
    }
    // One stable quad throughout the dissolve. The segmented radio wipe
    // belongs to the entry menus, never the end of an assembly shot.
    void dissolve(GuiGraphics gui,int width,int height,float progress){
        if(progress<=0)return;
        gui.flush();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        try{
            RenderSystem.setShaderColor(1,1,1,Math.min(1,progress));
            gui.blit(id,0,0,width,Math.round(height*referenceHeight/720f),0f,0f,w,h,w,h);
            gui.flush();
        }finally{
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.disableBlend();
        }
    }
    void show(GuiGraphics gui,int width,int height,float progress){
        if(progress<=0)return;
        gui.flush(); RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        if(progress>=1)gui.blit(id,0,0,width,height,0f,0f,w,h,w,h);
        else{
            RenderSystem.setShaderColor(1,1,1,Math.min(1,progress*1.65f));
            for(int i=0;i<32;i++){
                int y=i*height/32,sy=i*h/32;
                int dx=(int)((1-progress)*(i%4==0?25:i%5==0?-17:2));
                gui.blit(id,dx,y,width,(i+1)*height/32-y,0f,(float)sy,w,(i+1)*h/32-sy,w,h);
            }
            RenderSystem.setShaderColor(1,1,1,1);
        }
        RenderSystem.disableBlend();
    }
}
