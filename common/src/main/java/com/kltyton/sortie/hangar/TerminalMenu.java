package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Sortie;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Server and prediction use identical filters, including swap, drag and quick move. */
public final class TerminalMenu extends AbstractContainerMenu {
    public static final int RETURN=1;
    public final boolean disc;
    private final Container rack;
    private final Hangar center;
    public static TerminalMenu client(int id,Inventory inv,boolean disc){
        return new TerminalMenu(id,inv,new SimpleContainer(disc?1:54),disc,null);
    }
    TerminalMenu(int id,Inventory inv,Container rack,boolean disc,Hangar center){
        super((disc?Sortie.DECK:Sortie.STORE).get(),id);
        this.rack=rack;this.disc=disc;this.center=center;
        checkContainerSize(rack,disc?1:54);
        for(int i=0;i<rack.getContainerSize();i++){
            addSlot(new Slot(rack,i,disc?80:8+i%9*18,disc?32:18+i/9*18){
                @Override public int getMaxStackSize(){return 1;}
                @Override public boolean mayPlace(ItemStack s){
                    return center!=null?rack.canPlaceItem(getContainerSlot(),s):
                            disc?Discs.accepts(s):Vehicles.accepts(s,inv.player.level());
                }
            });
        }
        int y=disc?85:139;
        for(int i=0;i<27;i++)addSlot(new Slot(inv,i+9,8+i%9*18,y+i/9*18));
        for(int i=0;i<9;i++)addSlot(new Slot(inv,i,8+i*18,y+58));
    }
    @Override public boolean stillValid(Player p){return rack.stillValid(p);}
    @Override public boolean clickMenuButton(Player p,int action){
        if(action!=RETURN||!disc||center==null||!(p instanceof ServerPlayer sp)||!stillValid(sp))return false;
        sp.closeContainer();
        center.settings(sp);
        return true;
    }
    @Override public ItemStack quickMoveStack(Player p,int index){
        if(!stillValid(p)||index<0||index>=slots.size())return ItemStack.EMPTY;
        Slot src=slots.get(index);
        if(!src.hasItem()||!src.mayPickup(p))return ItemStack.EMPTY;
        int size=rack.getContainerSize();
        ItemStack stack=src.getItem(),before=stack.copy();
        if(index<size){
            if(!moveItemStackTo(stack,size,slots.size(),true))return ItemStack.EMPTY;
        }else{
            // Never merge stacks into a one-vehicle bay. Respect mayPlace even on loader-specific move paths.
            for(int i=0;i<size&&!stack.isEmpty();i++){
                var dest=slots.get(i);
                if(!dest.hasItem()&&dest.mayPlace(stack))dest.set(stack.split(1));
            }
            if(stack.getCount()==before.getCount())return ItemStack.EMPTY;
        }
        if(stack.isEmpty())src.set(ItemStack.EMPTY);else src.setChanged();
        src.onTake(p,stack);
        return before;
    }
}
