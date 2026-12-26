package com.kltyton.sortie.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;

// Delegate at draw time so asynchronously loaded skins, slim geometry and local
// skin providers are identical to the actual player.
final class Pilot extends Actor {
    Pilot(ClientLevel level,GameProfile profile){super(level,profile);}
    void outfit(){
        var p=Minecraft.getInstance().player;
        getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION,p.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
        for(var slot:new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.CHEST,
                net.minecraft.world.entity.EquipmentSlot.LEGS,net.minecraft.world.entity.EquipmentSlot.FEET}){
            setItemSlot(slot,p.getItemBySlot(slot).copy());
        }
    }
    @Override public ResourceLocation getSkinTextureLocation(){return Minecraft.getInstance().player.getSkinTextureLocation();}
    @Override public String getModelName(){return Minecraft.getInstance().player.getModelName();}
}
