package com.kltyton.sortie.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class CockpitPanel extends Screen {
    private final FlightOverlay overlay=new FlightOverlay();
    private final RadioDial dial=new RadioDial(VehicleRadio.player);
    private int lastX=-1,lastY=-1,tick;
    private boolean dirty=true;

    CockpitPanel(){super(Component.translatable("key.sortie.radio"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){dirty|=dial.tick(++tick);}
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        if((lastX>=0||lastY>=0)&&(mx!=lastX||my!=lastY))dirty|=dial.hover(mx,my,width,height);
        lastX=mx;lastY=my;
        if(dirty){dial.paint(overlay,width,height);dirty=false;}
        overlay.show(g,width,height,1);
    }
    protected boolean scroll(int delta){dial.scroll(delta);dirty=true;return true;}
    @Override public boolean keyPressed(int key,int scan,int mod){
        if(dial.key(key)){dirty=true;return true;}
        return super.keyPressed(key,scan,mod);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        dirty=true;
        return dial.click(x,y,width,height,button);
    }
}
