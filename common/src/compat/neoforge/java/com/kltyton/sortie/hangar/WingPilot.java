package com.kltyton.sortie.hangar;

import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;

/** The vehicle owns the saved assignment. This transient passenger is never a dropped item. */
public final class WingPilot extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LOOK=SynchedEntityData.defineId(WingPilot.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> HELMET=SynchedEntityData.defineId(WingPilot.class,EntityDataSerializers.STRING);
    public String helmet(){return entityData.get(HELMET);}
    @Override public net.minecraft.world.item.ItemStack getItemBySlot(EquipmentSlot slot){
        // Cosmetic only. There is no armor inventory, defense bonus or drop on the server.
        if(slot==EquipmentSlot.HEAD&&level().isClientSide&&tickCount>0&&!helmet().isEmpty())return PilotHelmets.model(helmet());
        return super.getItemBySlot(slot);
    }
    public WingPilot(EntityType<? extends WingPilot> type,Level level){
        super(type,level);
        setNoAi(true);setPersistenceRequired();setCanPickUpLoot(false);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data){
        super.defineSynchedData(data);
        data.define(LOOK,0);
        data.define(HELMET,"");
    }
    void outfit(CrewAssignment crew,int bay){
        entityData.set(HELMET,crew.helmet());
        setCustomName(Component.literal(crew.call(bay)));
        entityData.set(LOOK,crew.skin()*2+(crew.slim()?1:0));
    }
    public int skin(){return entityData.get(LOOK)>>1;}
    public boolean slim(){return (entityData.get(LOOK)&1)!=0;}
    @Override public void tick(){
        super.tick();
        if(!level().isClientSide&&tickCount>4&&!isPassenger())discard();
    }
}
