package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.hangar.VehicleGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;

// A single-use snapshot. The native spawn item only carries the vehicle id.
public final class VehicleCase extends Item {
    public VehicleCase(){super(new Properties().stacksTo(1));}
    @Override public Component getName(ItemStack stack){
        String key=Platform.payload(stack).getString("EntityType");
        if(key.isBlank())return super.getName(stack);
        return super.getName(stack).copy().append(" · ").append(Component.translatableWithFallback(key.replace(':','.'),key));
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        var p=ctx.getPlayer();var w=ctx.getLevel();var item=ctx.getItemInHand();
        var at=ctx.getClickedPos().relative(ctx.getClickedFace());
        if(p==null||p.isSpectator()||!p.mayInteract(w,at)||!p.mayUseItemAt(at,ctx.getClickedFace(),item))return InteractionResult.FAIL;
        if(w.isClientSide)return InteractionResult.SUCCESS;
        var bay=new Berth(BlockPos.ZERO,p.getDirection());
        var v=Vehicles.create(w,Vehicles.box(item),at,bay);
        if(v==null||!Vehicles.safe(v)||!VehicleGeometry.clear(v,bay,at,false)||!w.addFreshEntity(v)){
            Hangar.tell(p,"blocked");return InteractionResult.FAIL;
        }
        item.shrink(1);
        return InteractionResult.CONSUME;
    }
}
