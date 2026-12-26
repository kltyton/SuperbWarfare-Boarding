package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.hangar.Discs;
import com.kltyton.sortie.hangar.TerminalMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/** The garage retains the six-row vanilla layout. Only the deck opens the separate one-slot player. */
public final class TerminalScreen extends AbstractContainerScreen<TerminalMenu> {
    private static final ResourceLocation CHEST=Platform.id("minecraft","textures/gui/container/generic_54.png");
    public TerminalScreen(TerminalMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        imageHeight=menu.disc?167:222;
        inventoryLabelY=imageHeight-94;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        if(menu.disc&&minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,TerminalMenu.RETURN);
        super.onClose();
    }
    @Override protected void renderBg(GuiGraphics g,float t,int mx,int my){
        int x=leftPos,y=topPos;
        if(!menu.disc){
            g.blit(CHEST,x,y,0,0,176,125);
            g.blit(CHEST,x,y+125,0,126,176,97);
            return;
        }
        g.blit(CHEST,x,y,0,0,176,17);
        g.fill(x,y+17,x+176,y+70,0xff171b1f);
        g.fill(x+1,y+17,x+175,y+70,0xffffffff);
        g.fill(x+3,y+17,x+175,y+70,0xff555555);
        g.fill(x+4,y+17,x+172,y+70,0xffc6c6c6);
        g.blit(CHEST,x,y+70,0,126,176,97);
        g.fill(x+7,y+18,x+169,y+68,0xff72767b);
        g.fill(x+8,y+19,x+168,y+67,0xff202b32);
        var item=menu.getSlot(0).getItem();
        for(int i=0;i<8;i++){
            int h=(item.isEmpty()?2:3+(i*7+3)%9);
            for(int sign:new int[]{-1,1}){
                int a=x+87+sign*(23+i*5);
                g.fill(a,y+40-h,a+2,y+40+h,item.isEmpty()?0xff546772:0xff86c5ca);
            }
        }
        g.blit(CHEST,x+79,y+31,7,17,18,18);
        String name=item.isEmpty()?Component.translatable("sortie.disc").getString():Discs.title(item);
        if(font.width(name)>151)name=font.plainSubstrByWidth(name,141)+"…";
        g.drawString(font,name,x+88-font.width(name)/2,y+54,0xffc1dce1,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float t){
        super.render(g,mx,my,t);
        renderTooltip(g,mx,my);
    }
}
