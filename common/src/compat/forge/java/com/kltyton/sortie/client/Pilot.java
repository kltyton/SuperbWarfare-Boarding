package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.CrewAssignment;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;

/** A local radio portrait. Never joins the player list or opens a voice channel. */
public final class Pilot extends Actor {
    private final CrewAssignment crew;
    public Pilot(ClientLevel level,GameProfile profile,CrewAssignment spec){
        super(level,profile);
        crew=spec;
        orient(157,171,-3);
    }
    static ResourceLocation playerSkin(){return Minecraft.getInstance().player.getSkinTextureLocation();}
    static boolean playerSlim(){return "slim".equals(Minecraft.getInstance().player.getModelName());}
    @Override public ResourceLocation getSkinTextureLocation(){return PilotRenderer.texture(crew.skin(),crew.slim());}
    @Override public String getModelName(){return crew.slim()?"slim":"default";}
}
