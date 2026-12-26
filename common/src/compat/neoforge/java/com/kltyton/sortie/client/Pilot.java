package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.CrewAssignment;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.resources.PlayerSkin;

/** A local radio portrait. Never joins the player list or opens a voice channel. */
public final class Pilot extends Actor {
    private final CrewAssignment crew;
    public Pilot(ClientLevel level,GameProfile profile,CrewAssignment spec){
        super(level,profile);
        crew=spec;
        orient(157,171,-3);
    }
    static ResourceLocation playerSkin(){return Minecraft.getInstance().player.getSkin().texture();}
    static boolean playerSlim(){return Minecraft.getInstance().player.getSkin().model()==PlayerSkin.Model.SLIM;}
    @Override public PlayerSkin getSkin(){
        return new PlayerSkin(PilotRenderer.texture(crew.skin(),crew.slim()),null,null,null,
                crew.slim()?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE,false);
    }
}
