package com.kltyton.sortie.hangar;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/** Cosmetic equipment. Only registry names cross the network, never client-provided stacks or components. */
public final class PilotHelmets {
    private PilotHelmets(){}
    public static boolean allowed(String key){
        if(key.isEmpty())return true;
        var id=ResourceLocation.tryParse(key);
        return id!=null&&key.length()<=160&&BuiltInRegistries.ITEM.get(id) instanceof ArmorItem armor
                &&armor.getType()==ArmorItem.Type.HELMET;
    }
    public static List<String> choices(){
        var ids=new ArrayList<String>();
        ids.add("");
        for(var item:BuiltInRegistries.ITEM)if(item instanceof ArmorItem armor&&armor.getType()==ArmorItem.Type.HELMET){
            var name=BuiltInRegistries.ITEM.getKey(item).toString();
            if(name.length()<=160)ids.add(name);
        }
        return List.copyOf(ids);
    }
    public static ItemStack model(String name){
        if(name.isEmpty()||!allowed(name))return ItemStack.EMPTY;
        return BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(name)).getDefaultInstance();
    }
}
