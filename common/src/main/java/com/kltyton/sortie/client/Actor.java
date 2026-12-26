package com.kltyton.sortie.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;

public class Actor extends RemotePlayer {
    public Actor(ClientLevel w,GameProfile profile){
        super(w,profile);
        getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION,(byte)127);
    }
    private String clip="";
    void perform(String name){
        if(!clip.equals(name)){
            var id=com.kltyton.sortie.Platform.id("sortie",name);
            if(!com.kltyton.playeranimationlibrarymorerotation.client.PalMoreClientAnimations
                    .playLocal(this,id,clip.isEmpty()?0:4,0,false)){
                com.mojang.logging.LogUtils.getLogger().warn("Could not play actor animation {}",id);
            }
            clip=name;
        }
        com.kltyton.sortie.ClientHooks.advanceActor(this);
    }
    @Override public boolean isSpectator(){return false;}
    public void orient(float body,float head,float pitch){
        setYRot(body);yRotO=body;yBodyRot=yBodyRotO=body;
        yHeadRot=yHeadRotO=head;setXRot(pitch);xRotO=pitch;
    }
}
