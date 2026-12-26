package com.kltyton.sortie.client;

import com.kltyton.sortie.*;
import com.kltyton.sortie.hangar.*;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.*;

final class Blueprint {
    private static final Minecraft MC=Minecraft.getInstance();
    private record Key(Direction forward,boolean pier){}
    private static final Map<Key,SitePlan> meshes=new HashMap<>();
    private static final int[] FILL={0x284994db,0x494787e1,0x7760bdfe,0x9a93d9ff};
    private static BlockPos pinned;
    private static Key view;
    private static long until;
    private static int cooldown;
    static void reset(){pinned=null;until=0;cooldown=0;}
    static void receive(CompoundTag n){
        boolean confirm=n.getBoolean("confirmed");
        pinned=confirm?null:BlockPos.of(n.getLong("blueprint"));
        view=new Key(Direction.from2DDataValue(n.getInt("facing")),n.getBoolean("dock"));
        until=MC.level.getGameTime()+300;
        cooldown=confirm?1:0;
    }
    private static void edge(PoseStack stack,MultiBufferSource source,AABB bounds,float r,float g,float b){
        LevelRenderer.renderLineBox(stack,source.getBuffer(RenderType.lines()),bounds,r,g,b,.94f);
    }
    static void draw(PoseStack pose,MultiBufferSource.BufferSource source,Vec3 camera){
        if(MC.screen instanceof HangarScreen||MC.options.hideGui)return;
        var player=MC.player;
        boolean holding=player.getMainHandItem().is(Sortie.KIT.get())||player.getOffhandItem().is(Sortie.KIT.get());
        if(!holding)reset();
        if(pinned!=null&&MC.level.getGameTime()>until)pinned=null;
        if(holding&&cooldown==0){
            BlockPos origin=pinned;
            Key key=view;
            if(origin==null&&MC.hitResult instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK){
                origin=hit.getBlockPos().above();
                key=new Key(player.getDirection(),player.isShiftKeyDown());
            }
            if(origin!=null&&origin.distSqr(player.blockPosition())<16384){
                SitePlan plan=meshes.computeIfAbsent(key,k->new SitePlan(k.forward,k.pier));
                pose.pushPose();
                pose.translate(origin.getX()-camera.x,origin.getY()-camera.y,origin.getZ()-camera.z);
                var batch=source.getBuffer(RenderType.debugQuads());
                var matrix=pose.last().pose();
                for(var face:plan.faces){
                    var q=face.xyz();
                    int argb=FILL[face.shade()];
                    for(int i=0;i<12;i+=3)ClientHooks.hologramVertex(batch,matrix,q[i],q[i+1],q[i+2],argb);
                }
                source.endBatch(RenderType.debugQuads());
                for(var a:plan.guides)edge(pose,source,a,.27f,.76f,1);
                source.endBatch(RenderType.lines());
                pose.popPose();
            }
        }
        if(cooldown!=0&&MC.level.getGameTime()>until-275)cooldown=0;
        for(var h:Hangar.VISIBLE){
            if(!h.outline||h.workStage>=0||h.bays[0]==null||h.getBlockPos().distSqr(player.blockPosition())>9216)continue;
            pose.pushPose();pose.translate(-camera.x,-camera.y,-camera.z);
            AABB shell=h.area();
            edge(pose,source,shell,.54f,.80f,1);
            edge(pose,source,new AABB(shell.minX,shell.minY+.04,shell.minZ,shell.maxX,shell.minY+.045,shell.maxZ),.92f,.95f,1);
            for(var bay:h.bays)if(bay!=null){
                Vec3 prev=bay.at(h.getBlockPos());
                edge(pose,source,AABB.ofSize(prev.add(0,.08,0),3,.13,3),.3f,.95f,.82f);
                var marker=BlockPos.containing(prev).relative(bay.facing,4);
                edge(pose,source,new AABB(BlockPos.containing(prev)).minmax(new AABB(marker)).contract(0,.90,0),1,.79f,.39f);
            }
            source.endBatch(RenderType.lines());
            pose.popPose();
        }
    }
}
