package com.kltyton.sortie.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import static com.kltyton.sortie.client.FlightOverlay.*;

abstract class CockpitPanel extends Screen {
    private final FlightOverlay overlay=new FlightOverlay();
    private final RadioDial dial;
    private static final int PAGE=10;
    private int row,first,bay,lastX=-1,lastY=-1;
    private boolean dirty=true;
    private int tick;
    CockpitPanel(boolean orders){
        super(Component.translatable(orders?"key.sortie.flight":"key.sortie.radio"));
        dial=orders?null:new RadioDial(VehicleRadio.player);
        row=1;
    }
    private static String tr(String id,Object... args){return Component.translatable("sortie."+id,args).getString();}
    private int size(){return 7;}
    private String label(int i){
        return i==0?tr("wing.unit",bay==0?tr("wing.all"):"0"+(bay+1)):tr("wing.order"+(i-1));
    }
    private void paint(){
        if(dial!=null){dial.paint(overlay,width,height);dirty=false;return;}
        overlay.begin();overlay.vignette();
        overlay.rect(80,62,2,21,BLUE);
        overlay.text(getTitle().getString(),93,80,19,WHITE);
        int last=Math.min(first+PAGE,size());
        overlay.rect(80,99,381,30*(last-first)+3,0x88223240);
        for(int i=first;i<last;i++){
            int y=100+30*(i-first);
            if(i==row)overlay.rect(80,y,381,28,0xe9edf3f4);
            overlay.text(overlay.trim(label(i),16,355),95,y+20,16,i==row?INK:WHITE);
        }
        if(size()>PAGE)overlay.rect(72,100+first*300/size(),3,PAGE*300/size(),WHITE);
        overlay.briefing(tr("wing.help"+row));
        overlay.text(tr("nav")+"       Enter  "+tr("ok")+"       Esc  "+tr("return"),80,680,15,WHITE);
        overlay.commit();dirty=false;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        if(dial!=null&&dial.tick(++tick))dirty=true;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        if((lastX>=0||lastY>=0)&&(mx!=lastX||my!=lastY)){
            if(dial!=null)dirty|=dial.hover(mx,my,width,height);
            else if(hit(mx,my)>=0&&row!=hit(mx,my)){row=hit(mx,my);dirty=true;}
        }
        lastX=mx;lastY=my;
        if(dirty)paint();
        overlay.show(g,width,height,1);
    }
    private int hit(double x,double y){
        double px=x*1280./width,py=y*720./height;
        int i=first+(int)((py-100)/30);
        return px>=80&&px<=461&&py>=100&&i<Math.min(size(),first+PAGE)?i:-1;
    }
    protected boolean scroll(int delta){
        if(dial!=null){dial.scroll(delta);dirty=true;return true;}
        row=Math.floorMod(row+delta,size());
        first=Math.max(0,Math.min(first,row));
        if(row>=first+PAGE)first=row-PAGE+1;
        dirty=true;return true;
    }
    private void select(int direction){
        dirty=true;
        if(row==0)bay=Math.floorMod(bay+direction,4);
        else {VehicleRadio.order(row-1,bay);onClose();}
    }
    @Override public boolean keyPressed(int key,int scan,int mod){
        if(dial!=null){
            if(dial.key(key)){dirty=true;return true;}
            return super.keyPressed(key,scan,mod);
        }
        if(key==GLFW.GLFW_KEY_UP||key==GLFW.GLFW_KEY_DOWN)return scroll(key==GLFW.GLFW_KEY_UP?-1:1);
        if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT){
            if(row==0)select(key==GLFW.GLFW_KEY_LEFT?-1:1);
            return true;
        }
        if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){select(1);return true;}
        return super.keyPressed(key,scan,mod);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(dial!=null){dirty=true;return dial.click(x,y,width,height,button);}
        int i=hit(x,y);
        if(i<0)return false;
        row=i;select(button==1?-1:1);return true;
    }
}
