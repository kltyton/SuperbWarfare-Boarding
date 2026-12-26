package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.Settings;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Last rendered models, retained only until the next world pass on the render thread. */
public final class PreviewSurfaces {
    private static final boolean ENABLED=Settings.vehiclePbr&&Platform.present("lumenfx");
    private static final Int2ObjectOpenHashMap<Entity> subjects=new Int2ObjectOpenHashMap<>();
    static void begin(){subjects.clear();}
    static void observe(Entity vehicle){
        if(ENABLED)subjects.put(vehicle.getId(),vehicle);
    }
    /** A single render snapshot, consumed only by Luoyu's environmental sampler. */
    public static Iterable<Entity> rainSubjects(ClientLevel level,Iterable<Entity> world){
        if(!ENABLED||subjects.isEmpty())return world;
        return com.google.common.collect.Iterables.concat(world,
                subjects.values().stream().filter(v->v.level()==level&&!v.isRemoved()).toList());
    }
    public static Entity find(ClientLevel level,int id){
        Entity v=subjects.get(id);
        return v!=null&&v.level()==level&&!v.isRemoved()?v:null;
    }
    private PreviewSurfaces(){}
}
