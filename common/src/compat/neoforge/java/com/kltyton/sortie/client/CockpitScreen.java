package com.kltyton.sortie.client;

import net.minecraft.client.gui.GuiGraphics;

public final class CockpitScreen extends CockpitPanel {
    public CockpitScreen(boolean orders){super(orders);}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float delta){}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double amount){return scroll(-(int)Math.signum(amount));}
}
