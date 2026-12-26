package com.kltyton.sortie.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;

public final class DeckScreen extends HangarScreen {
    public DeckScreen(CompoundTag n){super(n);}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float delta){}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double amount){return wheel(amount);}
}
