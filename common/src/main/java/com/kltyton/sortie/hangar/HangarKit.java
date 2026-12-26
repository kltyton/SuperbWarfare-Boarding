package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Sortie;
import com.kltyton.sortie.Network;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.*;
import net.minecraft.core.particles.ParticleTypes;

public class HangarKit extends Item {
    public HangarKit(){super(new Properties().stacksTo(1));}
    private record Site(BlockPos origin,Direction facing,boolean dock,long time){}
    private final Map<UUID,Site> proposals=new HashMap<>();
    @Override public InteractionResult useOn(UseOnContext ctx){
        if(ctx.getLevel().isClientSide)return InteractionResult.SUCCESS;
        var p=ctx.getPlayer();
        if(p==null||p.isSpectator())return InteractionResult.FAIL;
        var w=(net.minecraft.server.level.ServerLevel)ctx.getLevel();
        var origin=ctx.getClickedPos().above();
        var forward=p.getDirection();

        boolean dock=p.isShiftKeyDown();
        var design=new Airfield(origin,forward,dock);
        var parts=design.plan;
        var center=design.desk;
        var prior=proposals.remove(p.getUUID());
        boolean confirm=prior!=null&&prior.origin.equals(origin)&&prior.facing==forward&&prior.dock==dock&&prior.time+300>=w.getGameTime();
        for(var entry:parts.entrySet()){
            BlockPos pos=entry.getKey();
            if(!w.hasChunkAt(pos)){Hangar.tell(p,"area");return InteractionResult.FAIL;}
            var current=w.getBlockState(pos);
            if(current.equals(entry.getValue())&&!current.hasBlockEntity())continue;
            boolean ground=pos.getY()==origin.getY()-1&&(current.is(Blocks.GRASS_BLOCK)||current.is(Blocks.DIRT)
                    ||current.is(Blocks.STONE)||current.is(Blocks.SAND)||current.is(Blocks.GRAVEL));
            if(!w.hasChunkAt(pos)||!w.getWorldBorder().isWithinBounds(pos)||w.isOutsideBuildHeight(pos)||!p.mayInteract(w,pos)||!p.mayBuild()
                    ||w.getBlockEntity(pos)!=null||(!ground&&!current.canBeReplaced())
                    ||!ground&&!w.getEntities(null,new net.minecraft.world.phys.AABB(pos)).isEmpty()){
                w.sendParticles(ParticleTypes.ANGRY_VILLAGER,pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,5,.15,.1,.15,0);
                p.displayClientMessage(net.minecraft.network.chat.Component.translatable("sortie.obstacle",pos.toShortString()),true);
                return InteractionResult.FAIL;
            }
        }
        if(p instanceof ServerPlayer sp){
            var msg=new CompoundTag();
            msg.putLong("blueprint",origin.asLong());msg.putInt("facing",forward.get2DDataValue());
            msg.putBoolean("dock",dock);msg.putBoolean("confirmed",confirm);Network.reply(sp,msg);
        }
        if(!confirm){proposals.put(p.getUUID(),new Site(origin,forward,dock,w.getGameTime()));Hangar.tell(p,dock?"confirmdock":"confirm");return InteractionResult.CONSUME;}
        if(!w.setBlock(center,parts.get(center),3)||!(w.getBlockEntity(center) instanceof Hangar h))return InteractionResult.FAIL;
        h.setup(p,forward);
        h.startWork(design);
        Hangar.tell(p,"breaking_ground");
        if(!p.isCreative())ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
