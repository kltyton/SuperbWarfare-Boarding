package com.kltyton.sortie.hangar;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import net.minecraft.world.item.Items;

final class Salvage {
    static boolean repair(net.minecraft.server.level.ServerPlayer p,VehicleEntity v){
        if(v==null||!v.getTags().contains("sortie.damaged"))return false;
        var inv=p.getInventory();
        if(!p.isCreative()&&inv.countItem(Items.IRON_INGOT)<16)return false;
        if(!p.isCreative())inv.clearOrCountMatchingItems(stack->stack.is(Items.IRON_INGOT),16,p.inventoryMenu.getCraftSlots());
        v.removeTag("sortie.damaged");v.setWreck(false);v.setHealth(v.getMaxHealth()*.3f);return true;
    }
}
